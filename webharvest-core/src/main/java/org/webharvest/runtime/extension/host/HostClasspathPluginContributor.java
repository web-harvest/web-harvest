/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.Map;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Supplies one optional in-repo module's descriptor and implementation bindings for host-classpath publication.
 *
 * <p>Contributors are discovered through {@link java.util.ServiceLoader}. They must not mutate
 * {@link org.webharvest.definition.CorePluginRegistry} or any other global dispatch facade.</p>
 */
public interface HostClasspathPluginContributor {

    /**
     * @return immutable provider descriptor for this module
     */
    PluginProviderDescriptor descriptor();

    /**
     * @return plugin id to implementation class bindings for every component in {@link #descriptor()}
     */
    Map<String, Class<? extends Plugin>> classBindingsByPluginId();
}