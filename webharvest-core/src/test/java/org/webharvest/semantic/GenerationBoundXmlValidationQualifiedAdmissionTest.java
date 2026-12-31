package org.webharvest.semantic;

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
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

public class GenerationBoundXmlValidationQualifiedAdmissionTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    @Test
    public void validateGenerationBoundXml_refusesForeignNamespaceSameLocalName() {
        RuntimePluginRegistryGeneration generation = generationWithExternalCsv();
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:alt\"/>"
                + "</config>";

        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);

        assertFalse(token.getValidationResult().isSuccessful());
    }

    @Test
    public void validateGenerationBoundXml_admitsMatchingNamespaceForExternal() {
        RuntimePluginRegistryGeneration generation = generationWithExternalCsv();
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:csv\"/>"
                + "</config>";

        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);

        assertTrue(token.getValidationResult().isSuccessful());
    }

    private static RuntimePluginRegistryGeneration generationWithExternalCsv() {
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        return RuntimePluginRegistryGeneration.fromSnapshot(
                "gb-qualified-admission", composed.snapshot(), bindings);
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
                        new PluginProviderDescriptor.XmlName("urn:example:csv", "csv"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}