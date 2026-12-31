/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Test-only SPI entry that must never be allowlisted or instantiated by the host loader.
 */
public final class ForeignHostClasspathPluginContributor implements HostClasspathPluginContributor {

    private final HostClasspathPluginContributor delegate =
            HostClasspathPluginContributorSupport.module(
                    "foreign.test",
                    "foreign-test",
                    Set.of(),
                    List.of(ForeignTestPlugin.class));

    /** Service-loader entry point. */
    public ForeignHostClasspathPluginContributor() {
        ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.set(true);
    }

    @Override
    public PluginProviderDescriptor descriptor() {
        PluginProviderDescriptor declared = delegate.descriptor();
        return new PluginProviderDescriptor(
                declared.providerId(),
                declared.providerVersion(),
                declared.descriptorVersion(),
                declared.spiVersion(),
                declared.coreCompatibility(),
                declared.artifactId(),
                declared.artifactDigest(),
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH,
                        "foreign-test"),
                null,
                declared.components());
    }

    @Override
    public Map<String, Class<? extends Plugin>> classBindingsByPluginId() {
        return delegate.classBindingsByPluginId();
    }

    @CorePlugin(elementName = "foreign-test", description = "foreign test", version = "1.0")
    static final class ForeignTestPlugin extends org.webharvest.plugin.AbstractPlugin {
        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            // test plugin
        }

        @Override
        protected org.webharvest.runtime.variables.Variable doExecute(
                org.webharvest.runtime.DynamicScopeContext context) {
            return org.webharvest.runtime.variables.EmptyVariable.INSTANCE;
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // test plugin
        }

        @Override
        public org.webharvest.plugin.PluginMetadata getMetadata() {
            return null;
        }
    }
}