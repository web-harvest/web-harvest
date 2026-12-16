package org.webharvest.plugin.spi;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An immutable Semantic Versioning 2.0.0 value.
 *
 * <p>Precedence follows the SemVer 2.0.0 specification. Build metadata is
 * retained and participates in {@link #equals(Object)}, but is ignored by
 * {@link #compareTo(PluginSemanticVersion)}. Consequently, two values that
 * differ only in build metadata are not equal even though their precedence
 * comparison returns zero.</p>
 */
public final class PluginSemanticVersion implements Comparable<PluginSemanticVersion> {

    private static final int MAJOR_GROUP = 1;
    private static final int MINOR_GROUP = 2;
    private static final int PATCH_GROUP = 3;
    private static final int PRERELEASE_GROUP = 4;
    private static final int BUILD_METADATA_GROUP = 5;

    private static final Pattern VERSION_PATTERN = Pattern.compile(
            "(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)"
                    + "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?"
                    + "(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?");

    private final BigInteger major;
    private final BigInteger minor;
    private final BigInteger patch;
    private final List<String> prereleaseIdentifiers;
    private final List<String> buildMetadataIdentifiers;

    private PluginSemanticVersion(
            final BigInteger majorValue,
            final BigInteger minorValue,
            final BigInteger patchValue,
            final List<String> prereleaseValues,
            final List<String> buildMetadataValues) {
        this.major = majorValue;
        this.minor = minorValue;
        this.patch = patchValue;
        this.prereleaseIdentifiers = List.copyOf(prereleaseValues);
        this.buildMetadataIdentifiers = List.copyOf(buildMetadataValues);
    }

    /**
     * Parses a strict SemVer 2.0.0 version string.
     *
     * @param value version string in MAJOR.MINOR.PATCH[-PRERELEASE][+BUILD] form
     * @return the parsed immutable version
     * @throws NullPointerException if value is null
     * @throws IllegalArgumentException if value is not a valid SemVer 2.0.0 version
     */
    public static PluginSemanticVersion parse(final String value) {
        Objects.requireNonNull(value, "value");
        final Matcher matcher = VERSION_PATTERN.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid Semantic Version: " + value);
        }

        final List<String> prerelease = identifiers(matcher.group(PRERELEASE_GROUP));
        for (final String identifier : prerelease) {
            if (isNumericIdentifier(identifier)
                    && identifier.length() > 1
                    && identifier.charAt(0) == '0') {
                throw new IllegalArgumentException(
                        "Numeric prerelease identifiers must not contain leading zeroes: " + value);
            }
        }

        return new PluginSemanticVersion(
                new BigInteger(matcher.group(MAJOR_GROUP)),
                new BigInteger(matcher.group(MINOR_GROUP)),
                new BigInteger(matcher.group(PATCH_GROUP)),
                prerelease,
                identifiers(matcher.group(BUILD_METADATA_GROUP)));
    }

    /**
     * Returns the major numeric component.
     *
     * @return major component
     */
    public BigInteger major() {
        return major;
    }

    /**
     * Returns the minor numeric component.
     *
     * @return minor component
     */
    public BigInteger minor() {
        return minor;
    }

    /**
     * Returns the patch numeric component.
     *
     * @return patch component
     */
    public BigInteger patch() {
        return patch;
    }

    /**
     * Returns the prerelease identifiers, or an empty list for a release.
     *
     * @return immutable prerelease identifiers
     */
    public List<String> prereleaseIdentifiers() {
        return prereleaseIdentifiers;
    }

    /**
     * Returns the build metadata identifiers, or an empty list when absent.
     *
     * @return immutable build metadata identifiers
     */
    public List<String> buildMetadataIdentifiers() {
        return buildMetadataIdentifiers;
    }

    /**
     * Indicates whether this version has prerelease identifiers.
     *
     * @return true when this is a prerelease version
     */
    public boolean isPrerelease() {
        return !prereleaseIdentifiers.isEmpty();
    }

    /**
     * Compares SemVer precedence, ignoring build metadata.
     *
     * @param other version to compare
     * @return a negative value, zero, or a positive value according to SemVer precedence
     */
    @Override
    public int compareTo(final PluginSemanticVersion other) {
        Objects.requireNonNull(other, "other");

        int result = major.compareTo(other.major);
        if (result != 0) {
            return result;
        }
        result = minor.compareTo(other.minor);
        if (result != 0) {
            return result;
        }
        result = patch.compareTo(other.patch);
        if (result != 0) {
            return result;
        }

        if (prereleaseIdentifiers.isEmpty() && other.prereleaseIdentifiers.isEmpty()) {
            return 0;
        }
        if (prereleaseIdentifiers.isEmpty()) {
            return 1;
        }
        if (other.prereleaseIdentifiers.isEmpty()) {
            return -1;
        }

        final int sharedLength = Math.min(
                prereleaseIdentifiers.size(), other.prereleaseIdentifiers.size());
        for (int index = 0; index < sharedLength; index++) {
            result = comparePrereleaseIdentifier(
                    prereleaseIdentifiers.get(index),
                    other.prereleaseIdentifiers.get(index));
            if (result != 0) {
                return result;
            }
        }
        return Integer.compare(prereleaseIdentifiers.size(), other.prereleaseIdentifiers.size());
    }

    /**
     * Compares the complete version identity, including build metadata.
     *
     * @param other object to compare
     * @return true when all version components and metadata identifiers match
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof PluginSemanticVersion)) {
            return false;
        }
        final PluginSemanticVersion that = (PluginSemanticVersion) other;
        return major.equals(that.major)
                && minor.equals(that.minor)
                && patch.equals(that.patch)
                && prereleaseIdentifiers.equals(that.prereleaseIdentifiers)
                && buildMetadataIdentifiers.equals(that.buildMetadataIdentifiers);
    }

    /**
     * Returns a hash code consistent with complete version identity.
     *
     * @return hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(
                major, minor, patch, prereleaseIdentifiers, buildMetadataIdentifiers);
    }

    /**
     * Returns the canonical SemVer string, preserving prerelease and build identifiers.
     *
     * @return version string
     */
    @Override
    public String toString() {
        final StringBuilder value = new StringBuilder()
                .append(major).append('.')
                .append(minor).append('.')
                .append(patch);
        if (!prereleaseIdentifiers.isEmpty()) {
            value.append('-').append(String.join(".", prereleaseIdentifiers));
        }
        if (!buildMetadataIdentifiers.isEmpty()) {
            value.append('+').append(String.join(".", buildMetadataIdentifiers));
        }
        return value.toString();
    }

    private static List<String> identifiers(final String value) {
        return value == null ? List.of() : List.of(value.split("\\.", -1));
    }

    private static int comparePrereleaseIdentifier(final String left, final String right) {
        final boolean leftNumeric = isNumericIdentifier(left);
        final boolean rightNumeric = isNumericIdentifier(right);

        if (leftNumeric && rightNumeric) {
            return new BigInteger(left).compareTo(new BigInteger(right));
        }
        if (leftNumeric) {
            return -1;
        }
        if (rightNumeric) {
            return 1;
        }
        // Identifiers are restricted to ASCII, so String ordering is ASCII lexical ordering.
        return left.compareTo(right);
    }

    private static boolean isNumericIdentifier(final String value) {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                return false;
            }
        }
        return true;
    }
}
