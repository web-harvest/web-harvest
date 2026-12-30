package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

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
}