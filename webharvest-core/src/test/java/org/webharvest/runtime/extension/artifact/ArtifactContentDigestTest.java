package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;

public class ArtifactContentDigestTest {

    @Test
    public void copyFileWithSha256_enforcesSizeLimit() throws Exception {
        Path root = Files.createTempDirectory("digest-limit");
        Path source = root.resolve("source.bin");
        Files.write(source, new byte[32]);
        Path target = root.resolve("target.bin");
        try {
            ArtifactContentDigest.copyFileWithSha256(source, target, 16);
            throw new AssertionError("expected size limit violation");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    @Test
    public void parseAcceptsCanonicalSha256Hex() {
        String value = "sha256:abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        assertEquals(ArtifactContentDigest.parse(value).value(), value);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void parseRejectsMalformedDigest() {
        ArtifactContentDigest.parse("sha256:short");
    }

    @Test
    public void fingerprintSegmentFormatsLogicalBinding() {
        ArtifactContentDigest digest = ArtifactContentDigest.sha256OfBytes(new byte[] {1, 2, 3});
        assertEquals(
                digest.fingerprintSegment("plugin.jar"),
                "plugin.jar=" + digest.value());
    }
}