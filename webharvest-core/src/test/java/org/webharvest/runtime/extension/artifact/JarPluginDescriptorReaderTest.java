package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.webharvest.plugin.spi.CoreBuiltinDescriptorCatalog;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class JarPluginDescriptorReaderTest {

    private String previousMarkerProperty;

    @AfterMethod
    public void tearDown() {
        if (previousMarkerProperty == null) {
            System.clearProperty("wh.sentinel.marker");
        } else {
            System.setProperty("wh.sentinel.marker", previousMarkerProperty);
        }
    }

    @Test
    public void descriptorScanDoesNotLoadProviderImplementationClass() throws Exception {
        Path root = Files.createTempDirectory("jar-scan");
        Path marker = Files.createTempFile(root, "sentinel", ".marker");
        Files.delete(marker);
        previousMarkerProperty = System.getProperty("wh.sentinel.marker");
        System.setProperty("wh.sentinel.marker", marker.toString());

        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("plugin.jar"),
                "plugin.jar");

        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);

        assertTrue(scan.accepted(), scan.diagnostics().toString());
        assertFalse(Files.exists(marker), "fixture sentinel must not initialize during descriptor scan");
    }

    @Test
    public void scanRejectsStoredPathOutsideStore() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-outside");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");
        PromotedArtifact promoted = directory.promoteIncoming(incoming, "plugin.jar");
        Path outside = Files.createTempFile(root, "outside", ".bin");
        Files.copy(promoted.storedPath(), outside, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        PromotedArtifact forged = new PromotedArtifact(
                promoted.logicalArtifactId(),
                promoted.contentDigest(),
                outside,
                promoted.byteLength());
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, forged);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.DIGEST_MISMATCH);
    }

    @Test
    public void scanRejectsTamperedStoredBytes() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-tamper");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");
        PromotedArtifact promoted = directory.promoteIncoming(incoming, "plugin.jar");
        Files.write(promoted.storedPath(), new byte[] {0});
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, promoted);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.DIGEST_MISMATCH);
    }

    @Test
    public void scanRejectsNonJarBytes() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-invalid");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Files.writeString(directory.incomingDir().resolve("plugin.jar"), "not-a-jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("plugin.jar"),
                "plugin.jar");

        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);

        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.ARCHIVE_INVALID);
    }

    @Test
    public void scanRejectsMissingProvidersJson() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-missing-json");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = root.resolve("incoming").resolve("plugin.jar");
        Files.createDirectories(incoming.getParent());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(incoming))) {
            jar.putNextEntry(new JarEntry("sentinel/only.class"));
            jar.write(new byte[] {1, 2});
            jar.closeEntry();
        }
        PromotedArtifact artifact = directory.promoteIncoming(incoming, "plugin.jar");
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR);
    }

    @Test
    public void scanRejectsArtifactLargerThanScanLimit() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-too-large");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");
        PromotedArtifact promoted = directory.promoteIncoming(incoming, "plugin.jar");
        PromotedArtifact oversized = new PromotedArtifact(
                promoted.logicalArtifactId(),
                promoted.contentDigest(),
                promoted.storedPath(),
                JarPluginDescriptorReader.MAX_JAR_BYTES + 1);
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, oversized);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.ARTIFACT_TOO_LARGE);
    }

    @Test
    public void scanRejectsMalformedProvidersJson() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-bad-json");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = TestExtensionJarBuilder.writeJar(
                directory.incomingDir(), "plugin.jar", "{not-json");
        PromotedArtifact artifact = directory.promoteIncoming(incoming, "plugin.jar");
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR);
    }

    @Test
    public void scanRejectsProvidersWithoutExternalEntries() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-builtin-only");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        String digest = CoreBuiltinDescriptorCatalog.descriptor().artifactDigest();
        String builtinOnly = ""
                + "{\"providers\":[{\"providerId\":\""
                + CoreBuiltinDescriptorCatalog.descriptor().providerId()
                + "\",\"providerVersion\":\""
                + CoreBuiltinDescriptorCatalog.descriptor().providerVersion()
                + "\",\"descriptorVersion\":\""
                + CoreBuiltinDescriptorCatalog.descriptor().descriptorVersion()
                + "\",\"spiVersion\":\""
                + CoreBuiltinDescriptorCatalog.descriptor().spiVersion()
                + "\",\"coreCompatibility\":{\"minimumInclusive\":\"2.3.1\",\"maximumExclusive\":\"\"},"
                + "\"artifactId\":\"core\",\"artifactDigest\":\""
                + digest
                + "\",\"sourceId\":\"core\",\"components\":[]}]}";
        Path incoming = TestExtensionJarBuilder.writeJar(directory.incomingDir(), "plugin.jar", builtinOnly);
        PromotedArtifact artifact = directory.promoteIncoming(incoming, "plugin.jar");
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR);
    }

    @Test
    public void scanRejectsProvidersJsonDirectoryEntry() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-dir-entry");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = root.resolve("incoming").resolve("plugin.jar");
        Files.createDirectories(incoming.getParent());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(incoming))) {
            JarEntry directoryEntry = new JarEntry(JarPluginDescriptorReader.PROVIDERS_JSON_ENTRY + "/");
            jar.putNextEntry(directoryEntry);
            jar.closeEntry();
        }
        PromotedArtifact artifact = directory.promoteIncoming(incoming, "plugin.jar");
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void descriptorScanResultAcceptedRequiresProviders() {
        new JarPluginDescriptorReader.DescriptorScanResult(true, List.of(), List.of());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void descriptorScanResultRejectedRequiresDiagnostics() {
        new JarPluginDescriptorReader.DescriptorScanResult(false, List.of(), List.of());
    }

    @Test
    public void scanRejectsDescriptorDocumentAboveSizeLimit() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-huge-json");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        char[] padding = new char[JarPluginDescriptorReader.MAX_DESCRIPTOR_BYTES + 1];
        Arrays.fill(padding, 'a');
        String providersJson = "{\"providers\":[]" + new String(padding) + "}";
        Path incoming = TestExtensionJarBuilder.writeJar(
                directory.incomingDir(), "plugin.jar", providersJson);
        PromotedArtifact artifact = directory.promoteIncoming(incoming, "plugin.jar");
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.ARCHIVE_INVALID);
    }

    @Test
    public void scanRejectsZipArchiveWithInvalidMagic() throws Exception {
        Path root = Files.createTempDirectory("jar-scan-bad-magic");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = directory.incomingDir().resolve("plugin.jar");
        Files.write(incoming, "not-a-zip-archive".getBytes(StandardCharsets.UTF_8));
        PromotedArtifact artifact = directory.promoteIncoming(incoming, "plugin.jar");
        JarPluginDescriptorReader.DescriptorScanResult scan =
                JarPluginDescriptorReader.scan(directory, artifact);
        assertFalse(scan.accepted());
        assertEquals(scan.diagnostics().get(0).category(), ReconcileDiagnostic.ARCHIVE_INVALID);
    }
}