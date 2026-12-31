package org.webharvest.semantic;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.testng.annotations.Test;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Generation-bound structural validation for externally composed registry generations.
 */
public class GenerationBoundExternalProviderValidationTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";
    private static final String CSV_NS = "urn:example:csv";

    @Test
    public void externalElementAcceptsWhenGenerationIncludesProvider() {
        RuntimePluginRegistryGeneration generation = generationWithExternalCsv();
        String xml = externalCsvConfigXml();

        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);
        assertTrue(token.getValidationResult().isSuccessful(), token.getValidationResult().getDiagnostics().toString());
    }

    @Test
    public void validationTokenMatchesGenerationBoundLoad() {
        RuntimePluginRegistryGeneration generation = generationWithExternalCsv();
        String xml = externalCsvConfigXml();

        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);
        org.webharvest.definition.Config config = GenerationBoundConfigLoader.load(xml, generation);
        assertNotNull(config);
        assertTrue(token.matchesXmlInput(xml));
    }

    private static RuntimePluginRegistryGeneration generationWithExternalCsv() {
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        assertTrue(composed.accepted(), composed.diagnostics().toString());
        Map<String, Class<? extends org.webharvest.plugin.Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        return RuntimePluginRegistryGeneration.fromSnapshot(
                "external-validation-generation", composed.snapshot(), bindings);
    }

    private static String externalCsvConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"" + CSV_NS + "\"/>"
                + "</config>";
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