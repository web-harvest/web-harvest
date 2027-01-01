package org.webharvest.runtime.extension.artifact;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.webharvest.runtime.extension.artifact.ManagedExtensionReconcileResult.ChangeKind;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.spi.ManagedExtensionSpiPlugin;
import org.webharvest.runtime.extension.spi.TestSpiExtensionJarBuilder;
import org.webharvest.runtime.extension.spi.fixture.AlternateMarkerSpiProvider;

public class ManagedExtensionSpiDispatchBindingResolverTest {

    @AfterMethod
    public void clearRegistry() {
        org.webharvest.runtime.extension.spi.ManagedExtensionSpiComponentRegistry.getInstance()
                .replaceAll(Map.of());
        AlternateMarkerSpiProvider.CLASS_INITIALIZED.set(false);
    }

    @Test
    public void bindingsFor_admittedExternal_activatesSpiProvider() throws Exception {
        Path root = Files.createTempDirectory("spi-resolver");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestSpiExtensionJarBuilder.writeCsvSpiFixtureJar(directory.incomingDir(), "a.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        PluginProviderDescriptor descriptor =
                JarPluginDescriptorReader.scan(directory, artifact).providers().get(0);
        ManagedExtensionSpiDispatchBindingResolver resolver =
                ManagedExtensionSpiDispatchBindingResolver.forDirectory(directory);

        Map<String, Class<? extends Plugin>> bindings =
                resolver.bindingsFor(List.of(descriptor));
        assertEquals(bindings.get("csv.read"), ManagedExtensionSpiPlugin.class);
        assertNotNull(
                org.webharvest.runtime.extension.spi.ManagedExtensionSpiComponentRegistry.getInstance()
                        .bindingFor("csv.read"));
    }

    @Test
    public void bindingsFor_jarWithoutSpiService_returnsEmptyDispatch() throws Exception {
        Path root = Files.createTempDirectory("spi-resolver-missing");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        PluginProviderDescriptor descriptor =
                JarPluginDescriptorReader.scan(directory, artifact).providers().get(0);
        Map<String, Class<? extends Plugin>> bindings =
                ManagedExtensionSpiDispatchBindingResolver.forDirectory(directory)
                        .bindingsFor(List.of(descriptor));
        assertTrue(bindings.isEmpty());
    }

    @Test
    public void bindingsFor_loadsFromVerifiedBytes_ignoresSubsequentDiskSwap() throws Exception {
        Path root = Files.createTempDirectory("spi-resolver-toctou");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestSpiExtensionJarBuilder.writeCsvSpiFixtureJar(directory.incomingDir(), "a.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        PluginProviderDescriptor descriptor =
                JarPluginDescriptorReader.scan(directory, artifact).providers().get(0);
        byte[] verifiedBeforeSwap = directory.readVerifiedArtifactBytes(artifact);
        TestSpiExtensionJarBuilder.writeAlternateMarkerSpiFixtureJar(
                directory.incomingDir(),
                "evil.jar");
        Files.copy(
                directory.incomingDir().resolve("evil.jar"),
                artifact.storedPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        ManagedExtensionVerifiedJarClassLoader loader = new ManagedExtensionVerifiedJarClassLoader(
                verifiedBeforeSwap,
                org.webharvest.plugin.spi.PluginProvider.class.getClassLoader());
        AlternateMarkerSpiProvider.CLASS_INITIALIZED.set(false);
        try {
            for (org.webharvest.plugin.spi.PluginProvider candidate
                    : java.util.ServiceLoader.load(org.webharvest.plugin.spi.PluginProvider.class, loader)) {
                if (descriptor.providerId().equals(candidate.providerId())) {
                    assertTrue(candidate instanceof org.webharvest.runtime.extension.spi.fixture.TestSpiProvider);
                    assertFalse(AlternateMarkerSpiProvider.CLASS_INITIALIZED.get());
                    return;
                }
            }
            throw new AssertionError("No matching PluginProvider service");
        } finally {
            AlternateMarkerSpiProvider.CLASS_INITIALIZED.set(false);
        }
    }

    @Test
    public void bindingsFor_attachedReconcile_resolvesArtifactFromReconcileMap() throws Exception {
        Path root = Files.createTempDirectory("spi-resolver-reconcile");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestSpiExtensionJarBuilder.writeCsvSpiFixtureJar(directory.incomingDir(), "a.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        PluginProviderDescriptor descriptor =
                JarPluginDescriptorReader.scan(directory, artifact).providers().get(0);
        ManagedExtensionSpiDispatchBindingResolver resolver =
                ManagedExtensionSpiDispatchBindingResolver.forDirectory(directory);
        String sourceId = descriptor.provenance().sourceId();
        ManagedExtensionReconcileResult reconcile = new ManagedExtensionReconcileResult(
                artifact.contentDigest(),
                Map.of(sourceId, artifact),
                Map.of(sourceId, ChangeKind.UNCHANGED),
                List.of(descriptor),
                Map.of(),
                List.of());
        resolver.attachReconcile(reconcile);
        Map<String, Class<? extends Plugin>> bindings = resolver.bindingsFor(List.of(descriptor));
        assertEquals(bindings.get("csv.read"), ManagedExtensionSpiPlugin.class);
    }

    @Test
    public void bindingsFor_builtinProvider_skipped() throws Exception {
        Path root = Files.createTempDirectory("spi-resolver-builtin");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        ManagedExtensionSpiDispatchBindingResolver resolver =
                ManagedExtensionSpiDispatchBindingResolver.forDirectory(directory);
        PluginProviderDescriptor builtin = new PluginProviderDescriptor(
                "core.config",
                "2.3.1",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "core",
                "sha256:0000000000000000000000000000000000000000000000000000000000000000",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN,
                        "core"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "core.config",
                        "core.config.factory",
                        new PluginProviderDescriptor.XmlName("", "config"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
        Map<String, Class<? extends Plugin>> bindings = resolver.bindingsFor(List.of(builtin));
        assertTrue(bindings.isEmpty());
    }
}