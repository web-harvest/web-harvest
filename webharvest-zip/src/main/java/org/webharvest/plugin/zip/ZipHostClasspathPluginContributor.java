/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.plugin.zip;

import java.util.List;
import java.util.Set;

import org.webharvest.runtime.extension.host.HostClasspathPluginContributor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributorSupport;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;

/**
 * Host-classpath descriptor provider for the ZIP optional module.
 */
public final class ZipHostClasspathPluginContributor implements HostClasspathPluginContributor {

    private static final HostClasspathPluginContributor DELEGATE =
            HostClasspathPluginContributorSupport.module(
                    "webharvest.zip",
                    "webharvest-zip",
                    Set.of(CanonicalPluginPermissions.FS_READ, CanonicalPluginPermissions.FS_WRITE),
                    List.of(ZipPlugin.class, ZipEntryPlugin.class));

    /** Service-loader entry point. */
    public ZipHostClasspathPluginContributor() {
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