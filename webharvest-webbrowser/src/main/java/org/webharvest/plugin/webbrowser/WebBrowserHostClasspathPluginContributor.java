/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.plugin.webbrowser;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributorSupport;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;

/**
 * Host-classpath descriptor provider for the WebBrowser optional module.
 */
public final class WebBrowserHostClasspathPluginContributor implements HostClasspathPluginContributor {

    private static final HostClasspathPluginContributor DELEGATE =
            HostClasspathPluginContributorSupport.module(
                    "webharvest.webbrowser",
                    "webharvest-webbrowser",
                    Set.of(CanonicalPluginPermissions.BROWSER),
                    List.of(WebBrowserPlugin.class));

    /** Service-loader entry point. */
    public WebBrowserHostClasspathPluginContributor() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PluginProviderDescriptor descriptor() {
        return DELEGATE.descriptor();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, Class<? extends Plugin>> classBindingsByPluginId() {
        return DELEGATE.classBindingsByPluginId();
    }
}