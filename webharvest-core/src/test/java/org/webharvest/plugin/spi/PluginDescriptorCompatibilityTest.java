package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.*;

public class PluginDescriptorCompatibilityTest {

    private static final PluginSemanticVersionRange DESCRIPTOR_RANGE =
            new PluginSemanticVersionRange("1.0.0", "2.0.0");
    private static final PluginSemanticVersionRange SPI_RANGE =
            new PluginSemanticVersionRange("3.0.0", "4.0.0");
    private static final PluginSemanticVersion CORE_VERSION =
            PluginSemanticVersion.parse("5.2.0");

    @Test
    public void acceptsCompatibleDescriptorSpiAndCoreVersions() {
        PluginDescriptorCompatibility.Result result = evaluate(
                descriptor("1.4.0", "3.2.1", "5.0.0", "6.0.0"), CORE_VERSION);

        assertTrue(result.compatible());
        assertEquals(result.failureCode(), PluginDescriptorCompatibility.FailureCode.NONE);
        assertEquals(result.diagnostic(),
                "Descriptor format, provider SPI and running Core versions are compatible.");
    }

    @Test
    public void descriptorFormatRangeIncludesMinimumAndExcludesMaximum() {
        assertTrue(evaluate(descriptor("1.0.0", "3.0.0", "5.0.0", null), CORE_VERSION)
                .compatible());
        assertTrue(evaluate(descriptor("1.9.9", "3.0.0", "5.0.0", null), CORE_VERSION)
                .compatible());

        assertFailure(evaluate(descriptor("2.0.0", "3.0.0", "5.0.0", null), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.UNSUPPORTED_DESCRIPTOR_VERSION);
        assertFailure(evaluate(descriptor("0.9.9", "3.0.0", "5.0.0", null), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.UNSUPPORTED_DESCRIPTOR_VERSION);
    }

    @Test
    public void rejectsUnsupportedSpiVersion() {
        PluginDescriptorCompatibility.Result result = evaluate(
                descriptor("1.2.0", "4.0.0", "5.0.0", null), CORE_VERSION);

        assertFailure(result, PluginDescriptorCompatibility.FailureCode.UNSUPPORTED_SPI_VERSION);
        assertTrue(result.diagnostic().contains("[3.0.0, 4.0.0)"));
    }

    @Test
    public void coreCompatibilityIncludesMinimumAndExcludesMaximum() {
        assertTrue(evaluate(descriptor("1.2.0", "3.1.0", "5.2.0", "6.0.0"),
                PluginSemanticVersion.parse("5.2.0")).compatible());

        assertFailure(evaluate(descriptor("1.2.0", "3.1.0", "5.2.1", "6.0.0"),
                        PluginSemanticVersion.parse("5.2.0")),
                PluginDescriptorCompatibility.FailureCode.CORE_VERSION_INCOMPATIBLE);

        assertTrue(evaluate(descriptor("1.2.0", "3.1.0", "1.0.0", "2.0.0"),
                PluginSemanticVersion.parse("2.0.0-rc.1")).compatible());

        assertFailure(evaluate(descriptor("1.2.0", "3.1.0", "1.0.0", "2.0.0"),
                        PluginSemanticVersion.parse("2.0.0")),
                PluginDescriptorCompatibility.FailureCode.CORE_VERSION_INCOMPATIBLE);
    }

    @Test
    public void rejectsMalformedDescriptorAndSpiVersions() {
        assertFailure(evaluate(descriptor("1.0", "3.1.0", "5.0.0", null), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.INVALID_DESCRIPTOR_VERSION);
        assertFailure(evaluate(descriptor("1.2.0", "3.0", "5.0.0", null), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.INVALID_SPI_VERSION);
    }

    @Test
    public void rejectsMalformedOrReversedDescriptorCoreRanges() {
        assertFailure(evaluate(descriptor("1.2.0", "3.1.0", "5.0", "6.0.0"), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.INVALID_CORE_COMPATIBILITY_RANGE);
        assertFailure(evaluate(descriptor("1.2.0", "3.1.0", "5.0.0", "6.0"), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.INVALID_CORE_COMPATIBILITY_RANGE);
        assertFailure(evaluate(descriptor("1.2.0", "3.1.0", "6.0.0", "5.0.0"), CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.INVALID_CORE_COMPATIBILITY_RANGE);
    }

    @Test
    public void appliesPrereleaseOrderingToDeclaredRanges() {
        PluginSemanticVersionRange prereleaseDescriptorRange =
                new PluginSemanticVersionRange("1.0.0-alpha", "1.0.0");

        assertTrue(PluginDescriptorCompatibility.evaluate(
                descriptor("1.0.0-beta", "3.1.0", "5.0.0", null),
                prereleaseDescriptorRange, SPI_RANGE, CORE_VERSION).compatible());

        assertFailure(PluginDescriptorCompatibility.evaluate(
                        descriptor("1.0.0", "3.1.0", "5.0.0", null),
                        prereleaseDescriptorRange, SPI_RANGE, CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.UNSUPPORTED_DESCRIPTOR_VERSION);
    }

    @Test
    public void buildMetadataDoesNotAffectRangePrecedence() {
        PluginSemanticVersionRange descriptorRange =
                new PluginSemanticVersionRange("1.0.0+host", "2.0.0+host");

        assertTrue(PluginDescriptorCompatibility.evaluate(
                descriptor("1.0.0+provider", "3.1.0", "5.0.0+host", "6.0.0+host"),
                descriptorRange, SPI_RANGE, PluginSemanticVersion.parse("5.0.0+runtime"))
                .compatible());

        assertFailure(PluginDescriptorCompatibility.evaluate(
                        descriptor("2.0.0+provider", "3.1.0", "5.0.0", "6.0.0"),
                        descriptorRange, SPI_RANGE, CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.UNSUPPORTED_DESCRIPTOR_VERSION);
    }

    @Test
    public void returnsStableFailuresForNullInputs() {
        PluginProviderDescriptor descriptor = descriptor("1.2.0", "3.1.0", "5.0.0", null);

        assertFailure(PluginDescriptorCompatibility.evaluate(
                        null, DESCRIPTOR_RANGE, SPI_RANGE, CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.NULL_DESCRIPTOR);
        assertFailure(PluginDescriptorCompatibility.evaluate(
                        descriptor, null, SPI_RANGE, CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.NULL_DESCRIPTOR_RANGE);
        assertFailure(PluginDescriptorCompatibility.evaluate(
                        descriptor, DESCRIPTOR_RANGE, null, CORE_VERSION),
                PluginDescriptorCompatibility.FailureCode.NULL_SPI_RANGE);
        assertFailure(PluginDescriptorCompatibility.evaluate(
                        descriptor, DESCRIPTOR_RANGE, SPI_RANGE, null),
                PluginDescriptorCompatibility.FailureCode.NULL_CORE_VERSION);
    }

    @Test
    public void malformedDeclarationProducesDeterministicCodeAndDiagnostic() {
        PluginProviderDescriptor malformed = descriptor("not-semver", "3.1.0", "5.0.0", null);

        PluginDescriptorCompatibility.Result first =
                evaluate(malformed, CORE_VERSION);
        PluginDescriptorCompatibility.Result second =
                evaluate(malformed, CORE_VERSION);

        assertEquals(first.failureCode(),
                PluginDescriptorCompatibility.FailureCode.INVALID_DESCRIPTOR_VERSION);
        assertEquals(first.failureCode(), second.failureCode());
        assertEquals(first.diagnostic(), second.diagnostic());
    }

    @Test
    public void doesNotResolveFactoryIdentifiersOrLoadProviderClasses() {
        PluginProviderDescriptor dataOnlyDescriptor = descriptor(
                "1.2.0", "3.1.0", "5.0.0", null);

        assertEquals(dataOnlyDescriptor.components().get(0).factoryId(),
                "example.provider.DoesNotExist");
        assertTrue(evaluate(dataOnlyDescriptor, CORE_VERSION).compatible());
    }

    private static PluginDescriptorCompatibility.Result evaluate(
            PluginProviderDescriptor descriptor,
            PluginSemanticVersion coreVersion) {
        return PluginDescriptorCompatibility.evaluate(
                descriptor, DESCRIPTOR_RANGE, SPI_RANGE, coreVersion);
    }

    private static PluginProviderDescriptor descriptor(
            String descriptorVersion,
            String spiVersion,
            String coreMinimum,
            String coreMaximum) {
        PluginProviderDescriptor.Component component = new PluginProviderDescriptor.Component(
                "example.plugin",
                "example.provider.DoesNotExist",
                new PluginProviderDescriptor.XmlName("urn:example", "example"),
                List.of(),
                List.of("capability.example"),
                List.of(),
                Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);

        return new PluginProviderDescriptor(
                "example.provider",
                "1.0.0",
                descriptorVersion,
                spiVersion,
                new PluginProviderDescriptor.VersionRange(coreMinimum, coreMaximum),
                "example-artifact",
                "sha256:example",
                List.of(component));
    }

    private static void assertFailure(
            PluginDescriptorCompatibility.Result result,
            PluginDescriptorCompatibility.FailureCode expectedCode) {
        assertFalse(result.compatible());
        assertEquals(result.failureCode(), expectedCode);
        assertFalse(result.diagnostic().isBlank());
    }
}
