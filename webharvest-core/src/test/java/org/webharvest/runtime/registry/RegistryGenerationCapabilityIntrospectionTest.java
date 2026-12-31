package org.webharvest.runtime.registry;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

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

public class RegistryGenerationCapabilityIntrospectionTest {

    private static final String CSV_NS = "urn:example:csv";

    @Test
    public void builtinGenerationExposesCorePluginsWithoutGlobalCatalog() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("introspection-builtin");
        RegistryGenerationCapabilityIntrospection view =
                RegistryGenerationCapabilityIntrospection.fromGeneration(generation);

        assertEquals(view.descriptorGenerationId(), generation.getSnapshot().generationId());
        assertEquals(view.dispatchLifetimeId(), generation.getDispatchGeneration().getGenerationId());
        assertTrue(view.admittedPlugins().size() > 20);
        assertTrue(view.findAdmittedPluginByXmlLocalName("def").isPresent());
        assertTrue(view.findAdmittedPluginByXmlLocalName("set").isPresent());
        assertFalse(view.findAdmittedPluginByXmlLocalName("csv").isPresent());
    }

    @Test
    public void externalProviderAppearsWhenGenerationAdmitsIt() {
        RuntimePluginRegistryGeneration generation = generationWithExternalCsv();
        RegistryGenerationCapabilityIntrospection view =
                RegistryGenerationCapabilityIntrospection.fromGeneration(generation);

        RegistryGenerationCapabilityIntrospection.AdmittedPluginView csv =
                view.findAdmittedPluginByXmlLocalName("csv").orElseThrow();
        assertEquals(csv.pluginId(), "csv.read");
        assertEquals(csv.namespaceUri(), CSV_NS);
        assertTrue(csv.dispatchRegistered());
        assertTrue(view.admittedCapabilities().descriptors().isEmpty());
    }

    private static RuntimePluginRegistryGeneration generationWithExternalCsv() {
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        assertTrue(composed.accepted(), composed.diagnostics().toString());
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        return RuntimePluginRegistryGeneration.fromSnapshot(
                "introspection-external", composed.snapshot(), bindings);
    }

    private static PluginProviderDescriptor externalCsv() {
        return new PluginProviderDescriptor(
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
                        new PluginProviderDescriptor.XmlName(CSV_NS, "csv"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}