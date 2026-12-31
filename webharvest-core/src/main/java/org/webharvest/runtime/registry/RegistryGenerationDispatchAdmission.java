package org.webharvest.runtime.registry;

import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Dispatch-generation admission for projected registry components.
 *
 * <p>Shared by generation-bound semantic indexing and headless capability introspection.
 * Admission is qualified by dispatch binding to the component's plugin identity, not by
 * local name alone.</p>
 */
public final class RegistryGenerationDispatchAdmission {

    private RegistryGenerationDispatchAdmission() {
    }

    /**
     * @param component projected registry component
     * @param dispatch active dispatch generation
     * @return whether the component is admitted for grammar and dispatch for this generation
     * @deprecated use {@link #admitsProjectedComponent(PluginDescriptorProjection.ProjectedComponent, ImmutablePluginDispatchGeneration, Map)}
     */
    @Deprecated
    public static boolean admitsProjectedComponent(
            PluginDescriptorProjection.ProjectedComponent component,
            ImmutablePluginDispatchGeneration dispatch) {
        return admitsProjectedComponent(component, dispatch, Map.of());
    }

    /**
     * @param component projected registry component
     * @param dispatch active dispatch generation
     * @param classesByPluginId plugin id to implementation class bindings for this generation
     * @return whether the component is admitted using qualified dispatch binding
     */
    public static boolean admitsProjectedComponent(
            PluginDescriptorProjection.ProjectedComponent component,
            ImmutablePluginDispatchGeneration dispatch,
            Map<String, Class<? extends Plugin>> classesByPluginId) {
        Objects.requireNonNull(component, "component");
        Objects.requireNonNull(dispatch, "dispatch");
        Objects.requireNonNull(classesByPluginId, "classesByPluginId");
        String localName = component.xmlName().localName();
        if ("config".equals(localName)) {
            return true;
        }
        Class<? extends Plugin> expected = classesByPluginId.get(component.pluginId());
        if (expected == null) {
            return false;
        }
        if (dispatchesPlugin(dispatch, component.xmlName(), expected)) {
            return true;
        }
        for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
            if (dispatchesPlugin(dispatch, alias, expected)) {
                return true;
            }
        }
        return false;
    }

    private static boolean dispatchesPlugin(
            ImmutablePluginDispatchGeneration dispatch,
            PluginProviderDescriptor.XmlName xmlName,
            Class<? extends Plugin> expectedClass) {
        Class<? extends Plugin> bound = dispatch.getPluginClass(xmlName.localName());
        return bound != null && bound.equals(expectedClass);
    }
}