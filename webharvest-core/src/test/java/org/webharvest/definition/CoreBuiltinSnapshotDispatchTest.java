package org.webharvest.definition;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.BodyProcessorPlugin;
import org.webharvest.plugin.core.DefPlugin;
import org.webharvest.plugin.core.GetVarPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinDescriptorCatalog;
import org.webharvest.plugin.spi.CoreBuiltinShadowXmlNameResolver;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/** Snapshot-backed Core XML name to class lookup, including historical aliases. */
public class CoreBuiltinSnapshotDispatchTest {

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
    public void snapshotNamesAndAliasesDriveLiveLookup() {
        ImmutablePluginDescriptorRegistry.Snapshot snapshot =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog().snapshot();
        ImmutablePluginDispatchGeneration generation =
                CorePluginsRegistrar.coreDispatchBuilder().build();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();

        assertEquals(generation.size(), CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT);
        assertEquals(registry.getRegisteredElementNames(), generation.getElementNames());

        for (PluginDescriptorProjection.ProjectedComponent component
                : snapshot.projection().components()) {
            assertSnapshotName(registry, generation, component.xmlName().localName(),
                    component.xmlName().localName());
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                assertSnapshotName(registry, generation, alias.localName(),
                        component.xmlName().localName());
            }
        }
    }

    @Test
    public void preservesHistoricalAliasClasses() {
        CorePluginRegistry registry = CorePluginRegistry.getInstance();

        assertEquals(registry.getPluginClass("then"), BodyProcessorPlugin.class);
        assertEquals(registry.getPluginClass("body"), BodyProcessorPlugin.class);
        assertEquals(registry.getPluginClass("var-def"), DefPlugin.class);
        assertEquals(registry.getPluginClass("def"), DefPlugin.class);
        assertEquals(registry.getPluginClass("var"), GetVarPlugin.class);
        assertEquals(registry.getPluginClass("get"), GetVarPlugin.class);
        assertEquals(registry.getPluginClass("set-var"), SetVarPlugin.class);
        assertEquals(registry.getPluginClass("set"), SetVarPlugin.class);
        assertTrue(registry.getRegisteredElementNames().containsAll(
                CoreBuiltinDescriptorCatalog.xmlLocalNames()));
    }

    private static void assertSnapshotName(
            CorePluginRegistry registry,
            ImmutablePluginDispatchGeneration generation,
            String localName,
            String primaryLocalName) {
        Class<? extends Plugin> liveClass = registry.getPluginClass(localName);
        assertNotNull(liveClass, "Live lookup missed snapshot name " + localName);
        assertEquals(generation.getPluginClass(localName), liveClass);
        assertEquals(liveClass, registry.getPluginClass(primaryLocalName),
                "Alias " + localName + " must keep the class of " + primaryLocalName);
    }
}
