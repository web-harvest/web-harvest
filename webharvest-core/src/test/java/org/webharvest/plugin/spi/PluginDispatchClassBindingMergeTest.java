package org.webharvest.plugin.spi;

import static org.testng.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.ConfigPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

public class PluginDispatchClassBindingMergeTest {

    @Test(expectedExceptions = IllegalStateException.class)
    public void mergeInto_samePluginIdDifferentClass_refuses() {
        Map<String, Class<? extends Plugin>> target =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        PluginDispatchClassBindingMerge.mergeInto(
                target, Map.of("core.set-var", ConfigPlugin.class));
    }

    @Test
    public void mergeInto_samePluginIdDifferentClass_reportsBindingNames() {
        Map<String, Class<? extends Plugin>> target =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        try {
            PluginDispatchClassBindingMerge.mergeInto(
                    target, Map.of("core.set-var", ConfigPlugin.class));
            throw new AssertionError("expected collision");
        } catch (IllegalStateException failure) {
            assertEquals(
                    failure.getMessage(),
                    "Plugin id binding collision for 'core.set-var': "
                            + SetVarPlugin.class.getName()
                            + " vs "
                            + ConfigPlugin.class.getName());
        }
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void dispatchBuilder_sameLocalNameDifferentClass_refuses() {
        ImmutablePluginDispatchGeneration.Builder builder =
                ImmutablePluginDispatchGeneration.builder();
        builder.put("set-var", SetVarPlugin.class);
        builder.put("set-var", ConfigPlugin.class);
    }
}