package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.math.BigInteger;
import java.util.List;

import static org.testng.Assert.*;

public class PluginSemanticVersionTest {

    @Test
    public void parsesValidVersionsAndPreservesIdentifiers() {
        PluginSemanticVersion version = PluginSemanticVersion.parse("2.7.11-alpha.1+build.009");

        assertEquals(version.major(), BigInteger.valueOf(2));
        assertEquals(version.minor(), BigInteger.valueOf(7));
        assertEquals(version.patch(), BigInteger.valueOf(11));
        assertEquals(version.prereleaseIdentifiers(), List.of("alpha", "1"));
        assertEquals(version.buildMetadataIdentifiers(), List.of("build", "009"));
        assertTrue(version.isPrerelease());
        assertEquals(version.toString(), "2.7.11-alpha.1+build.009");

        PluginSemanticVersion release = PluginSemanticVersion.parse("0.0.0+001");
        assertFalse(release.isPrerelease());
        assertEquals(release.toString(), "0.0.0+001");
    }

    @Test
    public void rejectsMalformedVersionsAndForbiddenLeadingZeroes() {
        String[] invalidVersions = {
            "",
            " ",
            " 1.0.0",
            "1.0.0 ",
            "v1.0.0",
            "=1.0.0",
            "1.0",
            "1",
            "1.0.0.0",
            "01.0.0",
            "1.01.0",
            "1.0.03",
            "1.0.0-",
            "1.0.0+",
            "1.0.0-alpha..1",
            "1.0.0+build..metadata",
            "1.0.0-alpha_1",
            "1.0.0+build!",
            "1.0.0-01",
            "1.0.0-alpha.01"
        };

        for (String invalidVersion : invalidVersions) {
            expectThrows(IllegalArgumentException.class,
                    () -> PluginSemanticVersion.parse(invalidVersion));
        }
        expectThrows(NullPointerException.class, () -> PluginSemanticVersion.parse(null));
    }

    @Test
    public void comparesCoreAndPrereleasePrecedenceAccordingToSemVer() {
        List<PluginSemanticVersion> ordered = List.of(
                PluginSemanticVersion.parse("1.0.0-alpha"),
                PluginSemanticVersion.parse("1.0.0-alpha.1"),
                PluginSemanticVersion.parse("1.0.0-alpha.beta"),
                PluginSemanticVersion.parse("1.0.0-beta"),
                PluginSemanticVersion.parse("1.0.0-beta.2"),
                PluginSemanticVersion.parse("1.0.0-beta.11"),
                PluginSemanticVersion.parse("1.0.0-rc.1"),
                PluginSemanticVersion.parse("1.0.0"));

        for (int index = 1; index < ordered.size(); index++) {
            assertTrue(ordered.get(index - 1).compareTo(ordered.get(index)) < 0);
        }

        assertTrue(PluginSemanticVersion.parse("1.0.0-1")
                .compareTo(PluginSemanticVersion.parse("1.0.0-alpha")) < 0);
        assertTrue(PluginSemanticVersion.parse("1.0.0")
                .compareTo(PluginSemanticVersion.parse("1.0.1-alpha")) < 0);
        assertTrue(PluginSemanticVersion.parse("1.2.0")
                .compareTo(PluginSemanticVersion.parse("1.1.99")) > 0);
    }

    @Test
    public void comparesNumericPrereleaseIdentifiersWithoutOverflow() {
        PluginSemanticVersion smaller = PluginSemanticVersion.parse(
                "1.0.0-999999999999999999999999999999999999999999999999");
        PluginSemanticVersion larger = PluginSemanticVersion.parse(
                "1.0.0-1000000000000000000000000000000000000000000000000");

        assertTrue(smaller.compareTo(larger) < 0);
    }

    @Test
    public void supportsArbitrarilyLargeCoreNumericIdentifiers() {
        PluginSemanticVersion smaller = PluginSemanticVersion.parse(
                "999999999999999999999999999999999999999999999999.0.0");
        PluginSemanticVersion larger = PluginSemanticVersion.parse(
                "1000000000000000000000000000000000000000000000000.0.0");

        assertTrue(smaller.compareTo(larger) < 0);
    }

    @Test
    public void buildMetadataDoesNotAffectPrecedenceButDoesAffectIdentity() {
        PluginSemanticVersion first = PluginSemanticVersion.parse("1.2.3+build.1");
        PluginSemanticVersion second = PluginSemanticVersion.parse("1.2.3+build.2");

        assertEquals(first.compareTo(second), 0);
        assertFalse(first.equals(second));
        assertEquals(PluginSemanticVersion.parse("1.2.3+build.1"), first);
    }

    @Test
    public void returnedIdentifierListsAreImmutable() {
        PluginSemanticVersion version = PluginSemanticVersion.parse("1.0.0-alpha+build");

        expectThrows(UnsupportedOperationException.class,
                () -> version.prereleaseIdentifiers().add("beta"));
        expectThrows(UnsupportedOperationException.class,
                () -> version.buildMetadataIdentifiers().add("next"));
    }

    private static <T extends Throwable> void expectThrows(Class<T> expectedType, Runnable action) {
        try {
            action.run();
        } catch (Throwable actual) {
            assertTrue(expectedType.isInstance(actual),
                    "Expected " + expectedType.getName() + " but caught " + actual.getClass().getName());
            return;
        }
        fail("Expected " + expectedType.getName() + " to be thrown");
    }
}
