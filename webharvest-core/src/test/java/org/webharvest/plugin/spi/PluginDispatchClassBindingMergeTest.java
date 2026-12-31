package org.webharvest.plugin.spi;

import static org.testng.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.ConfigPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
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

}