package org.webharvest.runtime.service;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.assertNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.Executors;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.WHConstants;
import org.webharvest.definition.Config;
import org.webharvest.definition.FileConfigSource;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;
import org.webharvest.runtime.extension.artifact.ManagedExtensionActivationSettings;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument;
import org.webharvest.runtime.registry.QualifiedDispatchRejectedException;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionStatus;

/**
 * Host managed-extension execution gate for the out-of-tree conformance fixture JAR.
 *
 * <p>Requires {@code -Dplugin.conformance.jar=/path/to/fixture.jar} (set by plugin-conformance CI).</p>
 */
public class OutOfTreeConformanceHostExecutionTest {

    private static final String CONFORMANCE_NS = "urn:example:webharvest:conformance";
    private static final String FOREIGN_NS = "urn:example:foreign";
    private static final String PROVIDER_ID = "com.example.webharvest.conformance";
    private static final String ECHO_INSTANCE_INITIALIZED_PROPERTY =
            "wh.conformance.fixture.echoInstanceInitialized";

    private Path managedRoot;
    private WebHarvestServiceImpl service;

    @org.testng.annotations.BeforeMethod
    public void resetFixtureMarker() {
        System.clearProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY);
    }

    @AfterMethod
    public void tearDown() throws Exception {
        System.clearProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY);
        System.clearProperty(ManagedExtensionActivationSettings.ENABLED_PROPERTY);
        System.clearProperty(ManagedExtensionActivationSettings.DIRECTORY_PROPERTY);
        if (service != null && !service.isShutdown()) {
            service.shutdown();
        }
        service = null;
        if (managedRoot != null) {
            deleteRecursively(managedRoot);
            managedRoot = null;
        }
    }

    @Test
    public void managedFixture_withGrant_executesQualifiedElement() throws Exception {
        Path conformanceJar = requireConformanceJar();
        String digest = ArtifactContentDigest.sha256OfFile(conformanceJar).value();
        prepareManagedTree(conformanceJar);
        writeGrants(managedRoot, PROVIDER_ID, digest, true);
        service = startService();

        Path configFile = Files.createTempFile("conformance-positive-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<def var=\"echoOut\">"
                    + "<conformance-echo xmlns=\"" + CONFORMANCE_NS + "\"/>"
                    + "</def>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(new FileConfigSource(configFile.toFile()), new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(30_000L));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(session.getContext().getVar("echoOut").toString(), "1");
            assertEquals(System.getProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY), "true");
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    @Test
    public void managedFixture_grantDisabled_notAdmittedForExecution() throws Exception {
        Path conformanceJar = requireConformanceJar();
        prepareManagedTree(conformanceJar);
        writeGrants(
                managedRoot,
                PROVIDER_ID,
                ArtifactContentDigest.sha256OfFile(conformanceJar).value(),
                false);
        service = startService();

        runExpectFailedWithEchoElement("conformance-grant-disabled-");
        assertNull(System.getProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY));
    }

    @Test
    public void managedFixture_noGrantEntry_refused() throws Exception {
        Path conformanceJar = requireConformanceJar();
        prepareManagedTree(conformanceJar);
        service = startService();

        runExpectFailedWithEchoElement("conformance-no-grant-");
        assertNull(System.getProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY));
    }

    @Test
    public void managedFixture_wrongDigestPin_refusedByPolicy() throws Exception {
        Path conformanceJar = requireConformanceJar();
        prepareManagedTree(conformanceJar);
        writeGrants(
                managedRoot,
                PROVIDER_ID,
                "sha256:0000000000000000000000000000000000000000000000000000000000000001",
                true);
        service = startService();

        runExpectFailedWithEchoElement("conformance-bad-digest-");
        assertNull(System.getProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY));
    }

    @Test
    public void managedFixture_foreignNamespaceSameLocalName_qualifiedDispatchRejected() throws Exception {
        Path conformanceJar = requireConformanceJar();
        String digest = ArtifactContentDigest.sha256OfFile(conformanceJar).value();
        prepareManagedTree(conformanceJar);
        writeGrants(managedRoot, PROVIDER_ID, digest, true);
        service = startService();

        Path configFile = Files.createTempFile("conformance-foreign-ns-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<conformance-echo xmlns=\"" + FOREIGN_NS + "\"/>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(new FileConfigSource(configFile.toFile()), new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(30_000L));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertTrue(
                    QualifiedDispatchRejectedException.isQualifiedDispatchRejection(session.getError()),
                    "Expected QUALIFIED_DISPATCH_REJECTED");
            assertNull(System.getProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY));
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    private void runExpectFailedWithEchoElement(String configPrefix) throws Exception {
        Path configFile = Files.createTempFile(configPrefix, ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<conformance-echo xmlns=\"" + CONFORMANCE_NS + "\"/>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(new FileConfigSource(configFile.toFile()), new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(30_000L));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    private WebHarvestServiceImpl startService() {
        System.setProperty(ManagedExtensionActivationSettings.ENABLED_PROPERTY, "true");
        System.setProperty(ManagedExtensionActivationSettings.DIRECTORY_PROPERTY, managedRoot.toString());
        return new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
    }

    private void prepareManagedTree(Path conformanceJar) throws Exception {
        managedRoot = Files.createTempDirectory("conformance-managed");
        secureTree(managedRoot);
        Path incoming = managedRoot.resolve("incoming");
        Files.createDirectories(incoming);
        secureTree(incoming);
        Files.copy(conformanceJar, incoming.resolve("conformance-fixture.jar"), StandardCopyOption.REPLACE_EXISTING);
    }

    private static Path requireConformanceJar() {
        String jarProperty = System.getProperty("plugin.conformance.jar");
        if (jarProperty == null || jarProperty.isBlank()) {
            throw new org.testng.SkipException("plugin.conformance.jar not set");
        }
        Path conformanceJar = Path.of(jarProperty);
        if (!Files.isRegularFile(conformanceJar)) {
            throw new org.testng.SkipException("Conformance JAR missing at " + conformanceJar);
        }
        return conformanceJar;
    }

    private static void writeGrants(Path root, String providerId, String digest, boolean enabled)
            throws Exception {
        String json = ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"" + providerId + "\","
                + "\"artifactDigest\":\"" + digest + "\","
                + "\"enabled\":" + enabled + ","
                + "\"grantedPermissions\":[]"
                + "}]"
                + "}";
        Path grants = root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME);
        Files.writeString(grants, json, StandardCharsets.UTF_8);
        secureTree(grants);
    }

    private static void secureTree(Path path) throws Exception {
        if (Files.getFileAttributeView(path, java.nio.file.attribute.PosixFileAttributeView.class) == null) {
            return;
        }
        if (Files.isDirectory(path)) {
            Files.setPosixFilePermissions(path, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
        } else {
            Files.setPosixFilePermissions(path, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE));
        }
    }

    private static void deleteRecursively(Path root) throws Exception {
        if (!Files.exists(root)) {
            return;
        }
        try (var walk = Files.walk(root)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // best-effort cleanup
                }
            });
        }
    }
}