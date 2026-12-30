package org.webharvest.semantic;

import org.testng.annotations.Test;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class PluginDescriptorIndexGenerationCatalogTest {

    @Test
    public void fromRuntimeRegistryGeneration_indexesExternalFromMetadataCatalog() {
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
                List.of(new PluginProviderDescriptor.Component(
                        "csv.read",
                        "csv.read.factory",
                        new PluginProviderDescriptor.XmlName("urn:example:csv", "csv"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));

        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(external), List.of(), null);
        assertTrue(composed.accepted(), composed.diagnostics().toString());

        Map<String, Class<? extends org.webharvest.plugin.Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        RuntimePluginRegistryGeneration generation = RuntimePluginRegistryGeneration.fromSnapshot(
                "generation-catalog-test",
                composed.snapshot(),
                bindings);

        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);
        PluginResolution csv = index.resolve("urn:example:csv", "csv");
        assertEquals(csv.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(csv.getDescriptor().orElseThrow().getId(), "csv.read");
    }

    @Test
    public void fromRuntimeRegistryGeneration_resolvesConfigRootAndRejectsUnknownExternal() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("generation-catalog-config");
        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);

        assertEquals(
                index.resolve(CORE_NS, "config").getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(
                index.resolve("urn:example:csv", "csv").getStatus(),
                PluginResolutionStatus.UNKNOWN_ELEMENT);
    }

    @Test
    public void fromRuntimeRegistryGeneration_resolvesBuiltinDefAndSetVarAlias() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("generation-catalog-builtin");
        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);

        PluginResolution def = index.resolve(CORE_NS, "def");
        assertEquals(def.getStatus(), PluginResolutionStatus.RESOLVED);

        PluginResolution setVar = index.resolve(CORE_NS, "set-var");
        assertEquals(setVar.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(setVar.getDescriptor().orElseThrow().getId(), "core.set-var");

        PluginResolution setAlias = index.resolve(CORE_NS, "set");
        assertEquals(setAlias.getStatus(), PluginResolutionStatus.RESOLVED);

        PluginResolution defAlias = index.resolve(CORE_NS, "var-def");
        assertEquals(defAlias.getStatus(), PluginResolutionStatus.RESOLVED);
    }

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";
}