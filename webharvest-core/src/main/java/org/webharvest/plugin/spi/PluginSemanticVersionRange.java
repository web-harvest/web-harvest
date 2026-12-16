package org.webharvest.plugin.spi;

import java.util.Objects;
import java.util.Optional;

/**
 * An immutable inclusive-minimum, exclusive-maximum SemVer compatibility range.
 *
 * <p>A null maximum string represents an unbounded upper limit. All comparisons
 * use SemVer precedence, so build metadata does not affect membership.</p>
 */
public final class PluginSemanticVersionRange {

    private final PluginSemanticVersion minimumInclusive;
    private final PluginSemanticVersion maximumExclusive;

    /**
     * Creates a non-empty version range from strict SemVer strings.
     *
     * @param minimumInclusiveValue required inclusive minimum version
     * @param maximumExclusiveValue optional exclusive maximum version, or null when unbounded
     * @throws NullPointerException if minimumInclusiveValue is null
     * @throws IllegalArgumentException if either supplied bound is malformed or the range is empty/reversed
     */
    public PluginSemanticVersionRange(
            final String minimumInclusiveValue,
            final String maximumExclusiveValue) {
        this.minimumInclusive = PluginSemanticVersion.parse(
                Objects.requireNonNull(minimumInclusiveValue, "minimumInclusive"));
        this.maximumExclusive = maximumExclusiveValue == null
                ? null
                : PluginSemanticVersion.parse(maximumExclusiveValue);

        if (this.maximumExclusive != null
                && this.maximumExclusive.compareTo(this.minimumInclusive) <= 0) {
            throw new IllegalArgumentException(
                    "maximumExclusive must have greater SemVer precedence than minimumInclusive");
        }
    }

    /**
     * Returns the inclusive minimum version.
     *
     * @return inclusive minimum
     */
    public PluginSemanticVersion minimumInclusive() {
        return minimumInclusive;
    }

    /**
     * Returns the exclusive maximum version when bounded.
     *
     * @return optional exclusive maximum
     */
    public Optional<PluginSemanticVersion> maximumExclusive() {
        return Optional.ofNullable(maximumExclusive);
    }

    /**
     * Tests whether a version belongs to this range.
     *
     * @param version version to test
     * @return true when version is greater than or equal to the minimum and below the maximum
     * @throws NullPointerException if version is null
     */
    public boolean contains(final PluginSemanticVersion version) {
        Objects.requireNonNull(version, "version");
        return version.compareTo(minimumInclusive) >= 0
                && (maximumExclusive == null || version.compareTo(maximumExclusive) < 0);
    }

    /**
     * Compares both declared bounds, including any build metadata in those bounds.
     *
     * @param other object to compare
     * @return true when both bounds are identical
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof PluginSemanticVersionRange)) {
            return false;
        }
        final PluginSemanticVersionRange that = (PluginSemanticVersionRange) other;
        return minimumInclusive.equals(that.minimumInclusive)
                && Objects.equals(maximumExclusive, that.maximumExclusive);
    }

    /**
     * Returns a hash code consistent with the declared bounds.
     *
     * @return hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(minimumInclusive, maximumExclusive);
    }

    /**
     * Returns a deterministic interval representation.
     *
     * @return interval string using inclusive/exclusive delimiters
     */
    @Override
    public String toString() {
        return "[" + minimumInclusive + ", "
                + (maximumExclusive == null ? "unbounded" : maximumExclusive) + ")";
    }
}
