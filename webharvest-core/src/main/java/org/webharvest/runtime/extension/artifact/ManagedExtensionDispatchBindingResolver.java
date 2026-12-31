/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.util.Collection;
import java.util.Map;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Supplies host- or test-injected plugin class bindings for admitted external providers.
 *
 * <p>Bindings must not be loaded from extension JAR bytes in this tranche.</p>
 */
@FunctionalInterface
public interface ManagedExtensionDispatchBindingResolver {

    /**
     * Returns a resolver that supplies no external bindings (descriptor-only admission).
     *
     * @return resolver yielding an empty map
     */
    static ManagedExtensionDispatchBindingResolver noExternalBindings() {
        return admitted -> Map.of();
    }

    /**
     * Resolves dispatch bindings for one admitted provider set.
     *
     * @param admittedProviders providers authorized for the candidate generation
     * @return plugin id to implementation class bindings for external contributions only
     */
    Map<String, Class<? extends Plugin>> bindingsFor(
            Collection<PluginProviderDescriptor> admittedProviders);
}