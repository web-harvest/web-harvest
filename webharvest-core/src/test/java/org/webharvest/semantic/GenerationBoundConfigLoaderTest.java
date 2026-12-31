package org.webharvest.semantic;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.plugin.Plugin;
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

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class GenerationBoundConfigLoaderTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    @Test
    public void load_builtinXml_succeedsForBuiltInGeneration() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("config-loader-builtin");
        Config config = GenerationBoundConfigLoader.load(minimalConfigXml(), generation);
        assertNotNull(config.getConfigurationTree());
    }

    @Test
    public void load_externalXml_succeedsWhenGenerationAdmitsProvider() {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("config-loader-external");
        publishExternalCsv(publication);
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:csv\"/>"
                + "</config>";
        Config config = GenerationBoundConfigLoader.load(xml, publication.captureCurrent());
        assertNotNull(config.getConfigurationTree());
    }

    @Test
    public void load_setVarWithTemplateChild_succeedsForBuiltInGeneration() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("config-loader-setvar");
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<set-var name=\"x\"><template>1</template></set-var>"
                + "</config>";
        Config config = GenerationBoundConfigLoader.load(xml, generation);
        assertTrue(config.getConfigurationTree().getChildren().size() >= 1);
    }

    @Test
    public void load_defChild_succeedsForBuiltInGeneration() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("config-loader-def");
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<def var=\"x\" value=\"1\"/>"
                + "</config>";
        Config config = GenerationBoundConfigLoader.load(xml, generation);
        assertNotNull(config.getConfigurationTree().getChildren());
        assertTrue(config.getConfigurationTree().getChildren().size() >= 1);
    }

    @Test
    public void load_malformedXml_wrapsSemanticFailure() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("config-loader-malformed");
        expectThrows(IllegalArgumentException.class,
                () -> GenerationBoundConfigLoader.load("<config>", generation));
    }

    @Test
    public void load_rejectsForeignNamespaceSameLocalNameAsAdmittedExternal() {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("config-loader-qualified-ns");
        publishExternalCsv(publication);
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:alt\"/>"
                + "</config>";
        expectThrows(IllegalArgumentException.class,
                () -> GenerationBoundConfigLoader.load(xml, publication.captureCurrent()));
    }

    @Test
    public void load_rejectsElementAbsentFromPinnedGeneration() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("config-loader-reject");
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:csv\"/>"
                + "</config>";
        expectThrows(IllegalArgumentException.class,
                () -> GenerationBoundConfigLoader.load(xml, generation));
    }

    private static String minimalConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\"/>";
    }

    private static void publishExternalCsv(RuntimePluginRegistryGeneration.Publication publication) {
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        assertTrue(publication.tryPublish(
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null),
                bindings).accepted());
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

    private static <T extends Throwable> void expectThrows(Class<T> expectedType, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected " + expectedType.getSimpleName());
        } catch (Throwable actual) {
            if (!expectedType.isInstance(actual)) {
                throw new AssertionError(
                        "Expected " + expectedType.getSimpleName() + " but got " + actual, actual);
            }
        }
    }
}