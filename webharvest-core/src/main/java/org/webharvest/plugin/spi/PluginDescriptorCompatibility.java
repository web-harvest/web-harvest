package org.webharvest.plugin.spi;

import java.util.Objects;

/**
 * Evaluates a data-only provider descriptor against explicit host compatibility policy.
 *
 * <p>The evaluator only reads descriptor values and compares semantic versions. It does not
 * resolve or load provider classes, inspect artifacts, or invoke provider lifecycle methods.</p>
 */
public final class PluginDescriptorCompatibility {

    private PluginDescriptorCompatibility() {
        // Utility class.
    }

    /**
     * Stable outcomes produced by the compatibility evaluator.
     */
    public enum FailureCode {
        /** The descriptor argument was not supplied. */
        NULL_DESCRIPTOR,
        /** The host descriptor-format range was not supplied. */
        NULL_DESCRIPTOR_RANGE,
        /** The host SPI range was not supplied. */
        NULL_SPI_RANGE,
        /** The running Core version was not supplied. */
        NULL_CORE_VERSION,
        /** The descriptor format version is not a valid SemVer value. */
        INVALID_DESCRIPTOR_VERSION,
        /** The descriptor format version is outside the host-supported range. */
        UNSUPPORTED_DESCRIPTOR_VERSION,
        /** The provider SPI version is not a valid SemVer value. */
        INVALID_SPI_VERSION,
        /** The provider SPI version is outside the host-supported range. */
        UNSUPPORTED_SPI_VERSION,
        /** The descriptor Core compatibility declaration is malformed. */
        INVALID_CORE_COMPATIBILITY_RANGE,
        /** The running Core version is outside the descriptor's declared range. */
        CORE_VERSION_INCOMPATIBLE,
        /** All declared compatibility constraints are satisfied. */
        NONE
    }

    /**
     * Immutable, deterministic result of one compatibility evaluation.
     *
     * @param compatible whether all compatibility constraints are satisfied
     * @param failureCode stable result code; {@link FailureCode#NONE} indicates success
     * @param diagnostic deterministic explanation suitable for logs and diagnostics
     */
    public record Result(boolean compatible, FailureCode failureCode, String diagnostic) {
        /**
         * Creates a result while enforcing the success/failure invariant.
         *
         * @throws IllegalArgumentException if the compatibility flag and failure code disagree
         */
        public Result {
            Objects.requireNonNull(failureCode, "failureCode");
            Objects.requireNonNull(diagnostic, "diagnostic");
            if (compatible != (failureCode == FailureCode.NONE)) {
                throw new IllegalArgumentException(
                        "compatible must be true exactly when failureCode is NONE");
            }
        }
    }

    /**
     * Evaluates descriptor-format, SPI and running-Core compatibility.
     *
     * <p>Host-supported ranges and the running Core version are explicit inputs; this method
     * has no global defaults or mutable policy. Both host ranges and the descriptor's Core
     * compatibility range use inclusive minimum and exclusive maximum semantics.</p>
     *
     * @param descriptor data-only provider descriptor
     * @param supportedDescriptorVersions host-supported descriptor-format range
     * @param supportedSpiVersions host-supported SPI range
     * @param runningCoreVersion current host Core version
     * @return immutable result with a stable failure code and deterministic diagnostic
     */
    public static Result evaluate(
            final PluginProviderDescriptor descriptor,
            final PluginSemanticVersionRange supportedDescriptorVersions,
            final PluginSemanticVersionRange supportedSpiVersions,
            final PluginSemanticVersion runningCoreVersion) {

        if (descriptor == null) {
            return failure(FailureCode.NULL_DESCRIPTOR,
                    "Provider descriptor was not supplied.");
        }
        if (supportedDescriptorVersions == null) {
            return failure(FailureCode.NULL_DESCRIPTOR_RANGE,
                    "Host-supported descriptor-format range was not supplied.");
        }
        if (supportedSpiVersions == null) {
            return failure(FailureCode.NULL_SPI_RANGE,
                    "Host-supported SPI range was not supplied.");
        }
        if (runningCoreVersion == null) {
            return failure(FailureCode.NULL_CORE_VERSION,
                    "Running Core version was not supplied.");
        }

        final PluginSemanticVersion descriptorVersion;
        try {
            descriptorVersion = PluginSemanticVersion.parse(descriptor.descriptorVersion());
        } catch (IllegalArgumentException exception) {
            return failure(FailureCode.INVALID_DESCRIPTOR_VERSION,
                    "Descriptor format version '" + descriptor.descriptorVersion()
                            + "' is not a valid Semantic Version 2.0.0 value.");
        }

        if (!supportedDescriptorVersions.contains(descriptorVersion)) {
            return failure(FailureCode.UNSUPPORTED_DESCRIPTOR_VERSION,
                    "Descriptor format version '" + descriptorVersion
                            + "' is outside the host-supported range "
                            + supportedDescriptorVersions + ".");
        }

        final PluginSemanticVersion spiVersion;
        try {
            spiVersion = PluginSemanticVersion.parse(descriptor.spiVersion());
        } catch (IllegalArgumentException exception) {
            return failure(FailureCode.INVALID_SPI_VERSION,
                    "Provider SPI version '" + descriptor.spiVersion()
                            + "' is not a valid Semantic Version 2.0.0 value.");
        }

        if (!supportedSpiVersions.contains(spiVersion)) {
            return failure(FailureCode.UNSUPPORTED_SPI_VERSION,
                    "Provider SPI version '" + spiVersion
                            + "' is outside the host-supported range " + supportedSpiVersions + ".");
        }

        final PluginProviderDescriptor.VersionRange declaredCoreRange = descriptor.coreCompatibility();
        if (declaredCoreRange == null) {
            return failure(FailureCode.INVALID_CORE_COMPATIBILITY_RANGE,
                    "Descriptor Core compatibility range was not supplied.");
        }

        final PluginSemanticVersionRange coreRange;
        try {
            final String maximumExclusive = declaredCoreRange.maximumExclusive();
            coreRange = new PluginSemanticVersionRange(
                    declaredCoreRange.minimumInclusive(),
                    maximumExclusive == null || maximumExclusive.isEmpty() ? null : maximumExclusive);
        } catch (IllegalArgumentException | NullPointerException exception) {
            return failure(FailureCode.INVALID_CORE_COMPATIBILITY_RANGE,
                    "Descriptor Core compatibility range is malformed: minimumInclusive='"
                            + declaredCoreRange.minimumInclusive() + "', maximumExclusive='"
                            + declaredCoreRange.maximumExclusive() + "'.");
        }

        if (!coreRange.contains(runningCoreVersion)) {
            return failure(FailureCode.CORE_VERSION_INCOMPATIBLE,
                    "Running Core version '" + runningCoreVersion
                            + "' is outside the descriptor-declared compatibility range "
                            + coreRange + ".");
        }

        return new Result(true, FailureCode.NONE,
                "Descriptor format, provider SPI and running Core versions are compatible.");
    }

    private static Result failure(final FailureCode code, final String diagnostic) {
        return new Result(false, code, diagnostic);
    }
}
