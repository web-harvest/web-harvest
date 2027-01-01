/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.ConfigPlugin;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Test-only SPI contributor that collides with a built-in binding when enabled via
 * {@code webharvest.hostClasspath.allowTestContributors}.
 */
public final class BuiltinCollisionHostClasspathContributor implements HostClasspathPluginContributor {

    private final HostClasspathPluginContributor delegate =
            HostClasspathPluginContributorSupport.module(
                    "webharvest.test.collision",
                    "collision-test",
                    Set.of(),
                    List.of(ConfigPlugin.class));

    @Override
    public PluginProviderDescriptor descriptor() {
        PluginProviderDescriptor declared = delegate.descriptor();
        return new PluginProviderDescriptor(
                declared.providerId(),
                declared.providerVersion(),
                declared.descriptorVersion(),
                declared.spiVersion(),
                declared.coreCompatibility(),
                "webharvest-core-test",
                "host-classpath:webharvest-core-test",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH,
                        "webharvest-core-test"),
                null,
                declared.components());
    }

    @Override
    public Map<String, Class<? extends Plugin>> classBindingsByPluginId() {
        return Map.of("core.set-var", ConfigPlugin.class);
    }
}