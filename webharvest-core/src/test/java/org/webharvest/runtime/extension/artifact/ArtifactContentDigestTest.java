package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.expectThrows;

public class ArtifactContentDigestTest {

    @Test
    public void parseAcceptsCanonicalSha256Hex() {
        String value = "sha256:abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        assertEquals(ArtifactContentDigest.parse(value).value(), value);
    }

    @Test
    public void parseRejectsMalformedDigest() {
        expectThrows(IllegalArgumentException.class, () -> ArtifactContentDigest.parse("sha256:short"));
    }

    @Test
    public void fingerprintSegmentFormatsLogicalBinding() {
        ArtifactContentDigest digest = ArtifactContentDigest.sha256OfBytes(new byte[] {1, 2, 3});
        assertEquals(
                digest.fingerprintSegment("plugin.jar"),
                "plugin.jar=" + digest.value());
    }
}