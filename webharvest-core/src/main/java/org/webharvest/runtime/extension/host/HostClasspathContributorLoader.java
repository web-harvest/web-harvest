/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads allowlisted {@link HostClasspathPluginContributor} services without instantiating strangers.
 */
final class HostClasspathContributorLoader {

    private static final Logger LOG = LoggerFactory.getLogger(HostClasspathContributorLoader.class);

    private HostClasspathContributorLoader() {
    }

    static List<InRepoHostClasspathContributorAllowlist.AdmittedContributor> loadAdmitted() {
        return loadAdmitted(HostClasspathPluginContributor.class.getClassLoader());
    }

    static List<InRepoHostClasspathContributorAllowlist.AdmittedContributor> loadAdmitted(
            ClassLoader classLoader) {
        ServiceLoader<HostClasspathPluginContributor> loader =
                ServiceLoader.load(HostClasspathPluginContributor.class, classLoader);
        List<InRepoHostClasspathContributorAllowlist.AdmittedContributor> admitted = new ArrayList<>();
        loader.stream().forEach(provider -> {
            try {
                Class<? extends HostClasspathPluginContributor> type = provider.type();
                if (!InRepoHostClasspathContributorAllowlist.isAllowedProviderType(type)) {
                    LOG.warn(
                            "Ignoring host classpath contributor not on the in-repo allowlist: {}",
                            type.getName());
                    return;
                }
                InRepoHostClasspathContributorAllowlist.admit(provider).ifPresentOrElse(
                        admitted::add,
                        () -> LOG.warn(
                                "Ignoring host classpath contributor that failed host admission: {}",
                                type.getName()));
            } catch (ServiceConfigurationError broken) {
                LOG.warn(
                        "Ignoring broken host classpath contributor service entry: {}",
                        broken.getMessage());
            }
        });
        return List.copyOf(admitted);
    }
}