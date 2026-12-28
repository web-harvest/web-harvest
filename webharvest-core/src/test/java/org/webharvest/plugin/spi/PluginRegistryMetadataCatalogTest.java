package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/** Metadata catalog projection from published descriptor registry generations. */
public class PluginRegistryMetadataCatalogTest {

    @Test
    public void builtInCatalogProjectionMatchesPublishedGeneration() {
        PluginRegistryMetadataCatalog catalog = PluginRegistryMetadataCatalog.fromBuiltInCatalog();
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeBuiltInOnly(null, java.util.List.of(), null);

        assertTrue(composed.accepted());
        assertEquals(catalog.generationId(), composed.snapshot().generationId());
        assertEquals(catalog.components().size(),
                composed.snapshot().projection().components().size());
        assertEquals(catalog.findByXmlLocalName("set-var").orElseThrow().pluginId(), "core.set-var");
        assertEquals(catalog.findByXmlLocalName("set").orElseThrow().pluginId(), "core.set-var");
        assertEquals(catalog.findByXmlLocalName("then").orElseThrow().pluginId(), "core.body");
        assertEquals(catalog.capabilityCatalog().descriptors().size(), 0);
    }

    @Test
    public void composedExternalGenerationSharesOneMetadataView() {
        PluginProviderDescriptor external = new PluginProviderDescriptor(
                "com.example.csv",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-csv",
                "sha256:csv",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-csv"),
                null,
                java.util.List.of(new PluginProviderDescriptor.Component(
                        "csv.read",
                        "csv.read.factory",
                        new PluginProviderDescriptor.XmlName("urn:example:csv", "csv"),
                        java.util.List.of(),
                        java.util.List.of(),
                        java.util.List.of(),
                        java.util.Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));

        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, java.util.List.of(external), java.util.List.of(), null);
        assertTrue(composed.accepted(), composed.diagnostics().toString());

        PluginRegistryMetadataCatalog catalog =
                PluginRegistryMetadataCatalog.fromSnapshot(composed.snapshot());
        assertEquals(catalog.generationId(), composed.snapshot().generationId());
        assertEquals(catalog.findByXmlLocalName("csv").orElseThrow().pluginId(), "csv.read");
        assertTrue(catalog.findByXmlLocalName("http").isPresent());
    }
}
