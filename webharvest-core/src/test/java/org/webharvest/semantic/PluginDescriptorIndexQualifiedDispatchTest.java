package org.webharvest.semantic;

import static org.testng.Assert.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

public class PluginDescriptorIndexQualifiedDispatchTest {

    private static final String CSV_NS = "urn:example:csv";
    private static final String ALT_NS = "urn:example:alt";

    @Test
    public void wrongNamespaceSameLocalName_reportsQualifiedDispatchRejected() {
        PluginDescriptorIndex index = PluginDescriptorIndex.fromDescriptors(
                List.of(Stage1PluginDescriptor.builder()
                        .id("alt.read")
                        .namespaceUri(ALT_NS)
                        .localName("csv")
                        .className("descriptor-only:alt.read")
                        .build()),
                PluginDescriptorIndex.RuntimeAvailability.qualifiedDispatch(
                        generationWith(csvExternal()).getDispatchGeneration(),
                        generationWith(csvExternal()).getClassesByPluginId(),
                        generationWith(csvExternal()).getSnapshot()));
        PluginResolution resolution = index.resolve(ALT_NS, "csv");
        assertEquals(resolution.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(
                resolution.getRuntimeAvailabilityStatus(),
                RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_REJECTED);
    }

    @Test
    public void qualifiedDispatch_rejectsWhenPluginBindingMissing() {
        RuntimePluginRegistryGeneration generation = generationWith(csvExternal());
        PluginDescriptorIndex index = PluginDescriptorIndex.builder()
                .descriptors(List.of(Stage1PluginDescriptor.fromProjectedComponent(
                        generation.getMetadataCatalog().components().stream()
                                .filter(c -> "csv.read".equals(c.pluginId()))
                                .findFirst()
                                .orElseThrow())))
                .runtimeAvailability(
                        PluginDescriptorIndex.RuntimeAvailability.qualifiedDispatch(
                                generation.getDispatchGeneration(),
                                java.util.Map.of(),
                                generation.getSnapshot()))
                .build();
        PluginResolution resolution = index.resolve(CSV_NS, "csv");
        assertEquals(resolution.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(
                resolution.getRuntimeAvailabilityStatus(),
                RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_REJECTED);
    }

    @Test
    public void generationBoundIndex_admitsStructuralConfigRoot() {
        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(
                        RuntimePluginRegistryGeneration.bootstrapBuiltIn("config-root-qualified"));
        PluginResolution resolution =
                index.resolve("http://org.webharvest/schema/2.1/core", "config");
        assertEquals(resolution.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(
                resolution.getRuntimeAvailabilityStatus(),
                RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_ADMITTED);
    }

    @Test
    public void admittedNamespace_reportsQualifiedDispatchAdmitted() {
        RuntimePluginRegistryGeneration generation = generationWith(csvExternal());
        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);
        PluginResolution resolution = index.resolve(CSV_NS, "csv");
        assertEquals(resolution.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(
                resolution.getRuntimeAvailabilityStatus(),
                RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_ADMITTED);
    }

    private static RuntimePluginRegistryGeneration generationWith(PluginProviderDescriptor external) {
        var composed = PluginDescriptorRegistryComposer.composeWithExternal(
                null, List.of(external), List.of(), null);
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        return RuntimePluginRegistryGeneration.fromSnapshot(
                "qualified-index", composed.snapshot(), bindings);
    }

    private static PluginProviderDescriptor csvExternal() {
        return external("com.example.csv", CSV_NS, "csv", "csv.read");
    }

    private static PluginProviderDescriptor external(
            String providerId, String ns, String localName, String pluginId) {
        return new PluginProviderDescriptor(
                providerId,
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                providerId,
                "sha256:" + pluginId,
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, providerId),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        pluginId,
                        pluginId + ".factory",
                        new PluginProviderDescriptor.XmlName(ns, localName),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}