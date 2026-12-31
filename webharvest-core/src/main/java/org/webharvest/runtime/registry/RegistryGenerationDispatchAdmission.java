package org.webharvest.runtime.registry;

import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Dispatch-generation admission for projected registry components.
 *
 * <p>Shared by generation-bound semantic indexing and headless capability introspection.</p>
 */
public final class RegistryGenerationDispatchAdmission {

    private RegistryGenerationDispatchAdmission() {
    }

    /**
     * @param component projected registry component
     * @param dispatch active dispatch generation
     * @return whether the component is admitted for grammar and dispatch for this generation
     */
    public static boolean admitsProjectedComponent(
            PluginDescriptorProjection.ProjectedComponent component,
            ImmutablePluginDispatchGeneration dispatch) {
        String localName = component.xmlName().localName();
        if ("config".equals(localName) || dispatch.contains(localName)) {
            return true;
        }
        for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
            if (dispatch.contains(alias.localName())) {
                return true;
            }
        }
        return false;
    }
}