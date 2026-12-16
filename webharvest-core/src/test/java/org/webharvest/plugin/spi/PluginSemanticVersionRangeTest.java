package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class PluginSemanticVersionRangeTest {

    @Test
    public void includesMinimumAndExcludesMaximum() {
        PluginSemanticVersionRange range = new PluginSemanticVersionRange("1.2.3", "2.0.0");

        assertTrue(range.contains(PluginSemanticVersion.parse("1.2.3")));
        assertTrue(range.contains(PluginSemanticVersion.parse("1.2.3+build.5")));
        assertTrue(range.contains(PluginSemanticVersion.parse("1.9.9")));
        assertFalse(range.contains(PluginSemanticVersion.parse("1.2.2")));
        assertFalse(range.contains(PluginSemanticVersion.parse("2.0.0")));
        assertEquals(range.minimumInclusive(), PluginSemanticVersion.parse("1.2.3"));
        assertEquals(range.maximumExclusive().get(), PluginSemanticVersion.parse("2.0.0"));
        assertEquals(range.toString(), "[1.2.3, 2.0.0)");
    }

    @Test
    public void supportsAnUnboundedMaximum() {
        PluginSemanticVersionRange range = new PluginSemanticVersionRange("3.0.0", null);

        assertTrue(range.contains(PluginSemanticVersion.parse("3.0.0")));
        assertTrue(range.contains(PluginSemanticVersion.parse("999999999999999999999.0.0")));
        assertFalse(range.contains(PluginSemanticVersion.parse("2.999.999")));
        assertFalse(range.maximumExclusive().isPresent());
        assertEquals(range.toString(), "[3.0.0, unbounded)");
    }

    @Test
    public void appliesSemVerPrereleaseOrderingAtBothBoundaries() {
        PluginSemanticVersionRange range = new PluginSemanticVersionRange(
                "1.2.3-alpha.1", "1.2.3");

        assertTrue(range.contains(PluginSemanticVersion.parse("1.2.3-alpha.1")));
        assertTrue(range.contains(PluginSemanticVersion.parse("1.2.3-alpha.2")));
        assertTrue(range.contains(PluginSemanticVersion.parse("1.2.3-rc.1")));
        assertFalse(range.contains(PluginSemanticVersion.parse("1.2.3-alpha")));
        assertFalse(range.contains(PluginSemanticVersion.parse("1.2.3")));
    }

    @Test
    public void prereleaseImmediatelyBelowAnExclusiveReleaseBoundaryIsIncluded() {
        PluginSemanticVersionRange range = new PluginSemanticVersionRange("1.0.0", "2.0.0");

        assertTrue(range.contains(PluginSemanticVersion.parse("2.0.0-alpha")));
        assertFalse(range.contains(PluginSemanticVersion.parse("2.0.0")));
    }

    @Test
    public void rejectsMalformedBoundsAndEmptyOrReversedRanges() {
        expectThrows(IllegalArgumentException.class,
                () -> new PluginSemanticVersionRange("1.0", "2.0.0"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginSemanticVersionRange("1.0.0", "2.0.0-01"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginSemanticVersionRange("1.0.0", ""));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginSemanticVersionRange("2.0.0", "1.0.0"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginSemanticVersionRange("1.0.0", "1.0.0"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginSemanticVersionRange("1.0.0+first", "1.0.0+second"));
        expectThrows(NullPointerException.class,
                () -> new PluginSemanticVersionRange(null, "2.0.0"));
    }

    @Test
    public void rejectsNullMembershipCandidate() {
        PluginSemanticVersionRange range = new PluginSemanticVersionRange("1.0.0", null);
        expectThrows(NullPointerException.class, () -> range.contains(null));
    }

    @Test
    public void rangesHaveValueEquality() {
        PluginSemanticVersionRange first = new PluginSemanticVersionRange("1.0.0", "2.0.0");
        PluginSemanticVersionRange same = new PluginSemanticVersionRange("1.0.0", "2.0.0");
        PluginSemanticVersionRange different = new PluginSemanticVersionRange("1.0.0", null);

        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
        assertFalse(first.equals(different));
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
