package org.webharvest.runtime.registry;

import static org.testng.Assert.assertFalse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.composition.ReflectivePluginConstructionPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.semantic.PluginDescriptorIndex;
import org.webharvest.semantic.SemanticDocument;
import org.webharvest.semantic.Stage1PluginDescriptor;
import org.webharvest.semantic.SemanticLoadResult;
import org.webharvest.semantic.SemanticModel;
import org.webharvest.semantic.StructuralValidationResult;
import org.webharvest.semantic.SourceOrigin;
import org.webharvest.WHConstants;
import static org.testng.Assert.assertTrue;

public class QualifiedDispatchExecutionAdmissionTest {

    private static final String CSV_NS = "urn:example:csv";
    private static final String ALT_NS = "urn:example:alt";

    @Test
    public void foreignNamespaceSameLocalName_structuralValidationFailsClosed() throws Exception {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        PluginDescriptorIndex index = PluginDescriptorIndex.fromDescriptors(
                List.of(Stage1PluginDescriptor.builder()
                        .id("alt.read")
                        .namespaceUri(ALT_NS)
                        .localName("csv")
                        .className("descriptor-only:alt.read")
                        .build()),
                PluginDescriptorIndex.RuntimeAvailability.qualifiedDispatch(
                        generation.getDispatchGeneration(),
                        generation.getClassesByPluginId(),
                        generation.getSnapshot()));
        SemanticModel model = new SemanticModel(index);
        String xml = ""
                + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                + "  <csv xmlns=\"" + ALT_NS + "\" var=\"x\" value=\"1\"/>"
                + "</config>";
        SemanticLoadResult loaded = model.load(xml, new SourceOrigin("test:qualified-exec"));
        assertTrue(loaded.isSuccessful(), String.valueOf(loaded.getDiagnostics()));
        SemanticDocument document = loaded.getDocument().get();
        StructuralValidationResult result = model.validateStructural(document);
        assertFalse(result.isSuccessful());
    }

    @Test(expectedExceptions = QualifiedDispatchRejectedException.class)
    public void foreignNamespaceSameLocalName_runtimeFactoryRefused() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        RuntimePluginFactory factory = new RuntimePluginFactory(
                generation.getDispatchGeneration(),
                new ReflectivePluginConstructionPort(),
                PluginGenerationDispatchResolver.fromRegistryGeneration(generation));
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("csv", ALT_NS, "csv");
        config.setProperty("var", "x");
        config.setProperty("value", "1");
        factory.create("csv", config);
    }

    @Test(expectedExceptions = QualifiedDispatchRejectedException.class)
    public void foreignNamespaceSameLocalName_pluginBodyExecutorRefused() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        RuntimePluginFactory factory = new RuntimePluginFactory(
                generation.getDispatchGeneration(),
                new ReflectivePluginConstructionPort(),
                PluginGenerationDispatchResolver.fromRegistryGeneration(generation));
        DefaultPluginBodyExecutor executor = new DefaultPluginBodyExecutor(factory);
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("csv", ALT_NS, "csv");
        config.setProperty("var", "x");
        config.setProperty("value", "1");
        executor.createChildPlugin(config);
    }

    private static RuntimePluginRegistryGeneration generationWithCsvExternal() {
        var composed = PluginDescriptorRegistryComposer.composeWithExternal(
                null, List.of(external("com.example.csv", CSV_NS, "csv", "csv.read")), List.of(), null);
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        return RuntimePluginRegistryGeneration.fromSnapshot(
                "qualified-exec", composed.snapshot(), bindings);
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