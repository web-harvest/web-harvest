/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginDispatchClassBindingMerge;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Merges optional in-repo module descriptors from the host classpath into the active registry generation.
 */
public final class HostClasspathExtensionBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(HostClasspathExtensionBootstrap.class);

    private HostClasspathExtensionBootstrap() {
    }

    /**
     * Discovers {@link HostClasspathPluginContributor} services and publishes one composed generation.
     *
     * <p>Failures are logged; the previous generation remains active when composition or publication
     * rejects a candidate.</p>
     *
     * @param publication runtime publication boundary to update
     */
    public static void bootstrapHostClasspathModules(
            RuntimePluginRegistryGeneration.Publication publication) {
        bootstrapAdmittedContributors(publication, HostClasspathContributorLoader.loadAdmitted());
    }

    static void bootstrapAdmittedContributors(
            RuntimePluginRegistryGeneration.Publication publication,
            List<InRepoHostClasspathContributorAllowlist.AdmittedContributor> contributors) {
        if (contributors.isEmpty()) {
            return;
        }
        RuntimePluginRegistryGeneration current = publication.captureCurrent();
        Map<String, Class<? extends Plugin>> mergedBindings =
                new HashMap<>(current.getClassesByPluginId());
        List<PluginProviderDescriptor> externalDescriptors = new ArrayList<>();
        try {
            for (InRepoHostClasspathContributorAllowlist.AdmittedContributor admitted : contributors) {
                externalDescriptors.add(admitted.hostDescriptor());
                PluginDispatchClassBindingMerge.mergeInto(
                        mergedBindings, admitted.contributor().classBindingsByPluginId());
            }
        } catch (IllegalStateException collision) {
            LOG.warn(
                    "Host classpath module binding collision; keeping prior generation: {}",
                    collision.getMessage());
            return;
        }
        PluginDescriptorRegistryComposer.CompositionResult composition =
                PluginDescriptorRegistryComposer.composeWithHostClasspath(
                        current.getSnapshot(),
                        externalDescriptors,
                        List.of(),
                        null);
        if (!composition.accepted()) {
            LOG.warn(
                    "Host classpath module descriptor composition rejected; keeping prior generation: {}",
                    composition.diagnostics());
            return;
        }
        RuntimePluginRegistryGeneration.Publication.Attempt attempt =
                publication.tryPublish(composition, mergedBindings);
        if (!attempt.accepted()) {
            LOG.warn(
                    "Host classpath module publication rejected; keeping prior generation",
                    attempt.failure());
        } else {
            LOG.info(
                    "Published {} host classpath optional module provider(s) into generation {}",
                    contributors.size(),
                    attempt.active().getDispatchGeneration().getGenerationId());
        }
    }
}