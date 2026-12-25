package org.webharvest.plugin.spi;

import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.CorePluginsRegistrar;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/** Bounded external descriptor loading and fail-closed provider validation. */
public class ExternalPluginDescriptorLoaderTest {

    @Test
    public void loadsValidExternalDocumentBesideBuiltInCatalogWithoutChangingDispatch() {
        CorePluginsRegistrar.reset();
        CorePluginsRegistrar.registerCorePlugins();
        Set<String> dispatchBefore =
                CorePluginRegistry.getInstance().getPublishedGeneration().getElementNames();

        ExternalPluginDescriptorLoader.LoadResult result = ExternalPluginDescriptorLoader.load(
                null,
                List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                stream(validCsvDocument()),
                List.of(),
                null);

        assertTrue(result.accepted(), result.diagnostics().toString());
        assertEquals(result.snapshot().providers().size(), 2);
        assertEquals(
                result.snapshot().findByXmlName(
                        new PluginProviderDescriptor.XmlName("urn:example:csv", "csv"))
                        .orElseThrow()
                        .pluginId(),
                "csv.read");
        assertEquals(
                result.snapshot().findByXmlName(
                        new PluginProviderDescriptor.XmlName("", "http"))
                        .orElseThrow()
                        .pluginId(),
                "core.http");
        assertEquals(
                CorePluginRegistry.getInstance().getPublishedGeneration().getElementNames(),
                dispatchBefore);
        assertNull(CorePluginRegistry.getInstance().getPluginClass("csv"));
        CorePluginsRegistrar.reset();
    }

    @Test
    public void rejectsXmlCollisionAndPreservesLastKnownGood() {
        ExternalPluginDescriptorLoader.LoadResult initial = ExternalPluginDescriptorLoader.load(
                null,
                List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                stream(validCsvDocument()),
                List.of(),
                null);
        assertTrue(initial.accepted(), initial.diagnostics().toString());

        ExternalPluginDescriptorLoader.LoadResult rejected = ExternalPluginDescriptorLoader.load(
                initial.snapshot(),
                List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                stream(collidingHttpDocument()),
                List.of(),
                null);

        assertFalse(rejected.accepted());
        assertEquals(rejected.snapshot().generationId(), initial.snapshot().generationId());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> "XML_NAME_COLLISION".equals(diagnostic.code())));
    }

    @Test
    public void rejectsOversizedDocumentFailClosed() {
        byte[] oversized = new byte[ExternalPluginDescriptorLoader.MAX_DOCUMENT_BYTES + 8];
        ExternalPluginDescriptorLoader.LoadResult rejected = ExternalPluginDescriptorLoader.load(
                null,
                List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                new ByteArrayInputStream(oversized),
                List.of(),
                null);

        assertFalse(rejected.accepted());
        assertNull(rejected.snapshot());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> "DOCUMENT_TOO_LARGE".equals(diagnostic.code())));
    }

    @Test
    public void rejectsNonExternalProvenanceAndReservedProviderIdentity() {
        PluginProviderDescriptor builtInMasquerading = CoreBuiltinDescriptorCatalog.descriptor();
        ExternalPluginDescriptorLoader.LoadResult provenanceRejected =
                ExternalPluginDescriptorLoader.loadDescriptors(
                        null,
                        List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                        List.of(builtInMasquerading),
                        List.of(),
                        null);
        assertFalse(provenanceRejected.accepted());
        assertTrue(provenanceRejected.diagnostics().stream()
                .anyMatch(diagnostic -> "EXTERNAL_PROVENANCE_REQUIRED".equals(diagnostic.code())));
        assertTrue(provenanceRejected.diagnostics().stream()
                .anyMatch(diagnostic -> "RESERVED_PROVIDER_ID".equals(diagnostic.code())));

        PluginProviderDescriptor unknown = externalCsv(
                PluginDescriptorProvenance.SourceKind.UNKNOWN, "com.example.csv");
        ExternalPluginDescriptorLoader.LoadResult unknownRejected =
                ExternalPluginDescriptorLoader.loadDescriptors(
                        null,
                        List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                        List.of(unknown),
                        List.of(),
                        null);
        assertFalse(unknownRejected.accepted());
        assertTrue(unknownRejected.diagnostics().stream()
                .anyMatch(diagnostic -> "EXTERNAL_PROVENANCE_REQUIRED".equals(diagnostic.code())));
    }

    @Test
    public void rejectsIncompatibleExternalProviderWhenHostPolicyIsSupplied() {
        PluginProviderDescriptor incompatible = new PluginProviderDescriptor(
                "com.example.csv",
                "1.0.0",
                "2.0.0",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-csv",
                "sha256:csv",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-csv"),
                null,
                List.of(csvComponent()));

        PluginProviderDescriptor builtIn = new PluginProviderDescriptor(
                "webharvest.core.fixture",
                "2.3.1",
                "1.0.0",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "webharvest-core-fixture",
                "builtin:webharvest-core-fixture",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN, "webharvest-core-fixture"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "fixture.http",
                        "fixture.http.factory",
                        new PluginProviderDescriptor.XmlName("urn:webharvest:fixture", "http"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));

        ExternalPluginDescriptorLoader.LoadResult rejected =
                ExternalPluginDescriptorLoader.loadDescriptors(
                        null,
                        List.of(builtIn),
                        List.of(incompatible),
                        List.of(),
                        hostPolicy());

        assertFalse(rejected.accepted());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> "UNSUPPORTED_DESCRIPTOR_VERSION".equals(diagnostic.code())));
    }

    @Test
    public void rejectsProviderCountAboveBound() {
        List<PluginProviderDescriptor> tooMany = new ArrayList<>();
        for (int index = 0; index < ExternalPluginDescriptorLoader.MAX_PROVIDERS + 1; index++) {
            tooMany.add(externalCsv(
                    PluginDescriptorProvenance.SourceKind.EXTERNAL, "com.example.csv" + index));
        }

        ExternalPluginDescriptorLoader.LoadResult rejected =
                ExternalPluginDescriptorLoader.loadDescriptors(
                        null,
                        List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                        tooMany,
                        List.of(),
                        null);

        assertFalse(rejected.accepted());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> "TOO_MANY_PROVIDERS".equals(diagnostic.code())));
    }

    private static ByteArrayInputStream stream(String json) {
        return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
    }

    private static ImmutablePluginDescriptorRegistry.HostCompatibility hostPolicy() {
        return new ImmutablePluginDescriptorRegistry.HostCompatibility(
                new PluginSemanticVersionRange("1.0.0", "2.0.0"),
                new PluginSemanticVersionRange("1.0.0-preview", "1.0.1"),
                PluginSemanticVersion.parse("2.3.1"));
    }

    private static PluginProviderDescriptor externalCsv(
            PluginDescriptorProvenance.SourceKind sourceKind, String providerId) {
        return new PluginProviderDescriptor(
                providerId,
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                providerId,
                "sha256:" + providerId,
                new PluginDescriptorProvenance(sourceKind, providerId),
                null,
                List.of(csvComponent(providerId)));
    }

    private static PluginProviderDescriptor.Component csvComponent() {
        return csvComponent("csv.read");
    }

    private static PluginProviderDescriptor.Component csvComponent(String pluginId) {
        return new PluginProviderDescriptor.Component(
                pluginId,
                pluginId + ".factory",
                new PluginProviderDescriptor.XmlName("urn:example:csv", pluginId),
                List.of(),
                List.of("data.csv"),
                List.of(),
                Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }

    private static String validCsvDocument() {
        return ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"com.example.csv\","
                + "\"providerVersion\":\"1.0.0\","
                + "\"descriptorVersion\":\"1\","
                + "\"spiVersion\":\"1.0.0-preview\","
                + "\"coreCompatibility\":{\"minimumInclusive\":\"2.3.1\",\"maximumExclusive\":\"\"},"
                + "\"artifactId\":\"example-csv\","
                + "\"artifactDigest\":\"sha256:csv\","
                + "\"sourceId\":\"example-csv\","
                + "\"components\":[{"
                + "\"pluginId\":\"csv.read\","
                + "\"factoryId\":\"csv.read.factory\","
                + "\"xmlName\":{\"namespaceUri\":\"urn:example:csv\",\"localName\":\"csv\"},"
                + "\"capabilityIds\":[\"data.csv\"],"
                + "\"invocationMode\":\"SERIALIZED\""
                + "}]"
                + "}]"
                + "}";
    }

    private static String collidingHttpDocument() {
        return validCsvDocument()
                .replace("urn:example:csv", "")
                .replace("\"localName\":\"csv\"", "\"localName\":\"http\"");
    }
}
