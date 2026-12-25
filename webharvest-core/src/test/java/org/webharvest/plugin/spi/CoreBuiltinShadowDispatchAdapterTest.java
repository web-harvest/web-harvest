package org.webharvest.plugin.spi;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.BufferConfigSource;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.BodyProcessorPlugin;
import org.webharvest.plugin.core.DefPlugin;
import org.webharvest.plugin.core.HttpPlugin;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/** Shadow adapter parity against live Core dispatch and parsed XML lookups. */
public class CoreBuiltinShadowDispatchAdapterTest {

    @BeforeMethod
    public void setUp() {
        CorePluginsRegistrar.reset();
        CorePluginsRegistrar.registerCorePlugins();
    }

    @AfterMethod
    public void tearDown() {
        CorePluginsRegistrar.reset();
    }

    @Test
    public void adapterVerifiesPublishedDispatchGeneration() {
        CoreBuiltinShadowDispatchAdapter adapter =
                CoreBuiltinShadowDispatchAdapter.fromBuiltInCatalog();
        ImmutablePluginDispatchGeneration generation =
                CorePluginRegistry.getInstance().getPublishedGeneration();

        assertEquals(adapter.verify(generation), List.of());
        adapter.verifyOrThrow(generation);
        assertFalse(adapter.generationId().isBlank());
    }

    @Test
    public void parsedXmlProcessorLookupsMatchShadowResolutionIncludingAliases() {
        String xml = ""
                + "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<var-def name=\"answer\"><constant>42</constant></var-def>"
                + "<if condition=\"true\">"
                + "<then><get var=\"answer\"/></then>"
                + "</if>"
                + "<set-var name=\"copy\"><get var=\"answer\"/></set-var>"
                + "</config>";
        XMLConfig config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());
        config.reload();

        CoreBuiltinShadowDispatchAdapter adapter =
                CoreBuiltinShadowDispatchAdapter.fromBuiltInCatalog();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();
        List<String> names = new ArrayList<>();
        collectElementNames(config.getConfigurationTree(), names);

        assertTrue(names.containsAll(List.of("var-def", "then", "set-var", "get", "if", "constant")));
        for (String name : names) {
            if ("config".equals(name)) {
                continue;
            }
            Class<? extends Plugin> liveClass = registry.getPluginClass(name);
            assertNotNull(liveClass, "Live processor lookup missed " + name);
            CoreBuiltinShadowXmlNameResolver.Resolution resolution =
                    adapter.resolveProcessorLookup(name).orElseThrow(() ->
                            new AssertionError("Shadow lookup missed processor name " + name));
            assertEquals(resolution.localName(), name);
            assertEquals(
                    registry.getPluginClass(resolution.primaryLocalName()),
                    liveClass,
                    "Alias " + name + " must keep the live class of " + resolution.primaryLocalName());
        }

        assertEquals(registry.getPluginClass("then"), BodyProcessorPlugin.class);
        assertEquals(registry.getPluginClass("var-def"), DefPlugin.class);
        assertEquals(
                adapter.resolveProcessorLookup("then").orElseThrow().pluginId(),
                adapter.resolveProcessorLookup("body").orElseThrow().pluginId());
        assertEquals(
                adapter.resolveProcessorLookup("var-def").orElseThrow().pluginId(),
                adapter.resolveProcessorLookup("def").orElseThrow().pluginId());
        assertTrue(adapter.resolveProcessorLookup("then").orElseThrow().alias());
        assertTrue(adapter.resolveProcessorLookup("var-def").orElseThrow().alias());
    }

    @Test
    public void missingDispatchNameProducesShadowLookupDiagnostic() {
        CoreBuiltinShadowDispatchAdapter adapter =
                CoreBuiltinShadowDispatchAdapter.fromBuiltInCatalog();
        ImmutablePluginDispatchGeneration generation = ImmutablePluginDispatchGeneration.builder()
                .put("http", HttpPlugin.class)
                .put("missing-plugin", HttpPlugin.class)
                .build();

        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics = adapter.verify(generation);
        assertTrue(diagnostics.stream().anyMatch(diagnostic ->
                "MISSING_IN_CATALOG".equals(diagnostic.code())
                        && "missing-plugin".equals(diagnostic.subject())));
        assertTrue(diagnostics.stream().anyMatch(diagnostic ->
                "SHADOW_LOOKUP_MISS".equals(diagnostic.code())
                        && "missing-plugin".equals(diagnostic.subject())));
    }

    private static void collectElementNames(PluginConfigurationTree tree, List<String> names) {
        names.add(tree.getConfiguration().getElementName());
        for (PluginConfigurationTree child : tree.getChildren()) {
            collectElementNames(child, names);
        }
    }
}
