package org.webharvest.runtime.extension.artifact;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.extension.policy.ExtensionPermissionHooks;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument;
import org.webharvest.runtime.extension.spi.ManagedExtensionSpiPlugin;
import org.webharvest.runtime.extension.spi.TestSpiExtensionJarBuilder;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

public class ManagedExtensionServiceBootstrapTest {

    private final AtomicInteger fsReadHooks = new AtomicInteger();

    @AfterMethod
    public void clearProperties() {
        System.clearProperty(ManagedExtensionActivationSettings.ENABLED_PROPERTY);
        System.clearProperty(ManagedExtensionActivationSettings.DIRECTORY_PROPERTY);
    }

    @Test
    public void disabledByDefault_skipsPublication() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-disabled");
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-disabled");
        String before = publication.captureCurrent().getSnapshot().generationId();
        ManagedExtensionActivationSettings settings =
                ManagedExtensionActivationSettings.of(false, root);
        assertNull(new ManagedExtensionServiceBootstrap(settings,
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP));
        assertEquals(publication.captureCurrent().getSnapshot().generationId(), before);
    }

    @Test
    public void enabledWithGrant_defaultSpiResolver_publishesSpiDispatchBinding() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-spi");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestSpiExtensionJarBuilder.writeCsvSpiFixtureJar(directory.incomingDir(), "a.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        writeGrants(root, artifact.contentDigest().value());
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-spi");
        ManagedExtensionPublicationOutcome outcome = new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertEquals(
                publication.captureCurrent().getDispatchGeneration().getPluginClass("csv.read"),
                ManagedExtensionSpiPlugin.class);
    }

    @Test
    public void enabledWithGrant_publishesAdmittedExternal() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-enabled");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        writeGrants(root, artifact.contentDigest().value());
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-enabled");
        ManagedExtensionServiceBootstrap bootstrap = new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                admitted -> Map.of("csv.read", SetVarPlugin.class));
        ExtensionPermissionHooks hooks = new ExtensionPermissionHooks() {
            @Override
            public void beforeFilesystemRead(String providerId) {
                fsReadHooks.incrementAndGet();
            }
        };
        ManagedExtensionPublicationOutcome outcome = bootstrap.bootstrapIfEnabled(publication, hooks);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertTrue(publication.captureCurrent().getSnapshot().projection().components().stream()
                .anyMatch(c -> "csv.read".equals(c.pluginId())));
    }

    @Test
    public void insecureDirectory_rejectedWithoutPublication() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-insecure");
        if (Files.getFileAttributeView(root, java.nio.file.attribute.PosixFileAttributeView.class) == null) {
            return;
        }
        Files.setPosixFilePermissions(
                root,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_WRITE));
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-insecure");
        String before = publication.captureCurrent().getSnapshot().generationId();
        ManagedExtensionPublicationOutcome outcome = new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP);
        assertNull(outcome);
        assertEquals(publication.captureCurrent().getSnapshot().generationId(), before);
    }

    @Test
    public void missingRootCreatedWithSecurePermissions_passesSecurityRecheck() throws Exception {
        Path parent = Files.createTempDirectory("bootstrap-create-root");
        Path root = parent.resolve("managed-root");
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-create-root");
        new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP);
        assertTrue(Files.isDirectory(root));
        assertTrue(ManagedExtensionDirectorySecurity.isSecureForHost(root));
        if (Files.getFileAttributeView(root, java.nio.file.attribute.PosixFileAttributeView.class) != null) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(root);
            assertEquals(
                    permissions,
                    EnumSet.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE));
        }
    }

    @Test
    public void oversizedGrantsJson_skipsManagedExtensionsWithoutFailingBootstrap() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-oversize-grants");
        byte[] payload = new byte[ManagedExtensionGrantDocument.MAX_GRANTS_FILE_BYTES + 1];
        payload[0] = '{';
        payload[1] = '}';
        Files.write(root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME), payload);
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-oversize-grants");
        String before = publication.captureCurrent().getSnapshot().generationId();
        ManagedExtensionPublicationOutcome outcome = new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP);
        assertNull(outcome);
        assertEquals(publication.captureCurrent().getSnapshot().generationId(), before);
    }

    @Test
    public void malformedGrantsJson_skipsManagedExtensionsWithoutFailingBootstrap() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-malformed-grants");
        Files.writeString(
                root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME),
                "{broken",
                StandardCharsets.UTF_8);
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-malformed-grants");
        String before = publication.captureCurrent().getSnapshot().generationId();
        ManagedExtensionPublicationOutcome outcome = new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP);
        assertNull(outcome);
        assertEquals(publication.captureCurrent().getSnapshot().generationId(), before);
    }

    @Test
    public void missingGrantPin_deniesExternalProvider() throws Exception {
        Path root = Files.createTempDirectory("bootstrap-no-grant");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        var publication = RuntimePluginRegistryGeneration.Publication.forRuntime("bootstrap-no-grant");
        ManagedExtensionPublicationOutcome outcome = new ManagedExtensionServiceBootstrap(
                ManagedExtensionActivationSettings.of(true, root),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings())
                .bootstrapIfEnabled(publication, ExtensionPermissionHooks.NO_OP);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertTrue(outcome.policyDiagnostics().stream()
                .anyMatch(d -> "com.example.csv".equals(d.providerId())));
        assertTrue(publication.captureCurrent().getSnapshot().projection().components().stream()
                .noneMatch(c -> "csv.read".equals(c.pluginId())));
    }

    private static void writeGrants(Path root, String digest) throws Exception {
        String json = ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"com.example.csv\","
                + "\"artifactDigest\":\"" + digest + "\","
                + "\"enabled\":true,"
                + "\"grantedPermissions\":[\"fs.read\"]"
                + "}]"
                + "}";
        Files.writeString(
                root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME),
                json,
                StandardCharsets.UTF_8);
    }
}