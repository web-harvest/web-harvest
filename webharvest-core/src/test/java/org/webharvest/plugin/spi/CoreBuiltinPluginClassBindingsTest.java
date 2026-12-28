package org.webharvest.plugin.spi;

import org.testng.annotations.Test;
import org.webharvest.definition.CoreBuiltinSnapshotDispatch;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.BodyProcessorPlugin;
import org.webharvest.plugin.core.DefPlugin;
import org.webharvest.plugin.core.GetVarPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

/** Authoritative built-in plugin identity to class binding parity with the descriptor catalog. */
public class CoreBuiltinPluginClassBindingsTest {

    @Test
    public void bindingsMatchCatalogPluginIdentities() {
        CoreBuiltinPluginClassBindings.verifyMatchesCatalog();
        Set<String> fromCatalog = new LinkedHashSet<>();
        for (PluginProviderDescriptor.Component component
                : CoreBuiltinDescriptorCatalog.descriptor().components()) {
            fromCatalog.add(component.pluginId());
        }
        assertEquals(CoreBuiltinPluginClassBindings.classesByPluginId().keySet(), fromCatalog);
    }

    @Test
    public void bindingsDriveSnapshotDispatchForAliases() {
        CorePluginsRegistrar.reset();
        ImmutablePluginDispatchGeneration generation =
                CoreBuiltinSnapshotDispatch.builder().build();
        Map<String, Class<? extends Plugin>> bindings =
                CoreBuiltinPluginClassBindings.classesByPluginId();

        assertEquals(generation.getPluginClass("then"), BodyProcessorPlugin.class);
        assertEquals(generation.getPluginClass("body"), bindings.get("core.body"));
        assertEquals(generation.getPluginClass("var-def"), DefPlugin.class);
        assertEquals(generation.getPluginClass("set-var"), SetVarPlugin.class);
        assertEquals(generation.getPluginClass("var"), GetVarPlugin.class);

        for (PluginProviderDescriptor.Component component
                : CoreBuiltinDescriptorCatalog.descriptor().components()) {
            Class<? extends Plugin> bound = bindings.get(component.pluginId());
            assertNotNull(bound, component.pluginId());
            assertEquals(
                    generation.getPluginClass(component.xmlName().localName()),
                    bound,
                    component.pluginId());
        }
        CorePluginsRegistrar.reset();
    }
}