/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.plugin.mail;

import java.util.List;
import java.util.Set;

import org.webharvest.runtime.extension.host.HostClasspathPluginContributor;
import org.webharvest.runtime.extension.host.HostClasspathPluginContributorSupport;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;

/**
 * Host-classpath descriptor provider for the Mail optional module.
 */
public final class MailHostClasspathPluginContributor implements HostClasspathPluginContributor {

    private static final HostClasspathPluginContributor DELEGATE =
            HostClasspathPluginContributorSupport.module(
                    "webharvest.mail",
                    "webharvest-mail",
                    Set.of(CanonicalPluginPermissions.NET_OUTBOUND),
                    List.of(MailPlugin.class));

    /** Service-loader entry point. */
    public MailHostClasspathPluginContributor() {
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