package org.webharvest.server.manager;

import java.util.List;
import java.util.Set;

import org.webharvest.runtime.extension.host.HostClasspathPluginContributor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributorSupport;

/**
 * Publishes the pause/resume integration-test blocking plugin through host-classpath SPI.
 */
public final class PauseResumeBlockingPluginContributor implements HostClasspathPluginContributor {

    private static final HostClasspathPluginContributor DELEGATE =
            HostClasspathPluginContributorSupport.module(
                    "webharvest.ide.tests.pause",
                    "webharvest-ide-test",
                    Set.of(),
                    List.of(PauseResumeTest.BlockingPlugin.class));

    /** Service-loader entry point. */
    public PauseResumeBlockingPluginContributor() {
    }

    @Override
    public org.webharvest.plugin.spi.PluginProviderDescriptor descriptor() {
        return DELEGATE.descriptor();
    }

    @Override
    public java.util.Map<String, Class<? extends org.webharvest.plugin.Plugin>> classBindingsByPluginId() {
        return DELEGATE.classBindingsByPluginId();
    }
}