/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.plugin.ftp;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributorSupport;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;

/**
 * Host-classpath descriptor provider for the FTP optional module.
 */
public final class FtpHostClasspathPluginContributor implements HostClasspathPluginContributor {

    private static final HostClasspathPluginContributor DELEGATE =
            HostClasspathPluginContributorSupport.module(
                    "webharvest.ftp",
                    "webharvest-ftp",
                    Set.of(CanonicalPluginPermissions.NET_OUTBOUND),
                    List.of(
                            FtpPlugin.class,
                            FtpGetPlugin.class,
                            FtpPutPlugin.class,
                            FtpListPlugin.class));

    /** Service-loader entry point. */
    public FtpHostClasspathPluginContributor() {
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