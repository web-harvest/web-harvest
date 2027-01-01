/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.runtime.extension.policy.ExtensionPermissionHooks;
import org.webharvest.runtime.extension.policy.ExtensionPolicyDiagnostic;
import org.webharvest.runtime.extension.policy.ExternalExtensionProviderGrant;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument.InvalidGrantDocumentException;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument.ProviderGrantEntry;
import org.webharvest.runtime.extension.policy.ManagedExtensionHostPolicy;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Service startup reconcile-and-publish loop for managed external extensions.
 */
public final class ManagedExtensionServiceBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(ManagedExtensionServiceBootstrap.class);

    private final ManagedExtensionActivationSettings settings;
    private final ManagedExtensionRegistryPublisher publisher;
    private final ManagedExtensionDispatchBindingResolver bindingResolver;

    /**
     * Creates a bootstrap using default collaborators.
     */
    public ManagedExtensionServiceBootstrap() {
        this(
                ManagedExtensionActivationSettings.fromSystemProperties(),
                new ManagedExtensionRegistryPublisher(),
                ManagedExtensionDispatchBindingResolver.noExternalBindings());
    }

    /**
     * Creates a bootstrap with explicit settings and collaborators.
     *
     * @param settings host settings
     * @param publisher registry publisher
     * @param bindingResolver external dispatch binding resolver
     */
    public ManagedExtensionServiceBootstrap(
            ManagedExtensionActivationSettings settings,
            ManagedExtensionRegistryPublisher publisher,
            ManagedExtensionDispatchBindingResolver bindingResolver) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.bindingResolver = Objects.requireNonNull(bindingResolver, "bindingResolver");
    }

    /**
     * When enabled, reconciles the managed directory and publishes admitted providers.
     *
     * @param publication service registry publication boundary
     * @param permissionHooks hooks invoked for each granted permission after admission
     * @return publication outcome, or {@code null} when the feature is disabled or skipped
     * @throws IOException when reconciliation fails
     */
    public ManagedExtensionPublicationOutcome bootstrapIfEnabled(
            RuntimePluginRegistryGeneration.Publication publication,
            ExtensionPermissionHooks permissionHooks) throws IOException {
        Objects.requireNonNull(publication, "publication");
        ExtensionPermissionHooks hooks =
                permissionHooks == null ? ExtensionPermissionHooks.NO_OP : permissionHooks;
        if (!settings.enabled()) {
            LOG.debug("Managed extension directory is disabled ({}=false)", ManagedExtensionActivationSettings.ENABLED_PROPERTY);
            return null;
        }
        if (!ManagedExtensionDirectorySecurity.isSecureForHost(settings.directoryRoot())) {
            LOG.warn(
                    "Managed extension directory rejected: {}",
                    ManagedExtensionDirectorySecurity.DIRECTORY_INSECURE_WRITABLE_BY_OTHERS);
            return null;
        }
        ManagedExtensionDirectorySecurity.createSecureHostRoot(settings.directoryRoot());
        if (!ManagedExtensionDirectorySecurity.isSecureForHost(settings.directoryRoot())) {
            LOG.warn(
                    "Managed extension directory rejected after creation: {}",
                    ManagedExtensionDirectorySecurity.DIRECTORY_INSECURE_WRITABLE_BY_OTHERS);
            return null;
        }
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(settings.directoryRoot());
        ManagedExtensionHostPolicy policy;
        try {
            policy = buildPolicy(settings.directoryRoot());
        } catch (InvalidGrantDocumentException invalidGrants) {
            LOG.warn(
                    "Managed extension grants file is invalid; skipping managed extensions: {}",
                    invalidGrants.getMessage());
            return null;
        }
        ManagedExtensionDispatchBindingResolver effectiveResolver = bindingResolver;
        if (bindingResolver == ManagedExtensionDispatchBindingResolver.noExternalBindings()) {
            effectiveResolver = ManagedExtensionSpiDispatchBindingResolver.forDirectory(directory);
        }
        ManagedExtensionPublicationOutcome outcome = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                effectiveResolver,
                List.of(),
                null);
        invokePermissionHooks(hooks, policy, outcome);
        logPolicyDiagnostics(outcome);
        return outcome;
    }

    private static ManagedExtensionHostPolicy buildPolicy(java.nio.file.Path managedRoot)
            throws IOException, InvalidGrantDocumentException {
        ManagedExtensionHostPolicy policy =
                new ManagedExtensionHostPolicy(CanonicalPluginPermissions.all());
        for (ProviderGrantEntry entry : ManagedExtensionGrantDocument.load(managedRoot)) {
            if (!entry.enabled()) {
                continue;
            }
            policy.enableExternalProvider(entry.providerId());
            policy.grantExternal(new ExternalExtensionProviderGrant(
                    entry.providerId(),
                    org.webharvest.runtime.extension.artifact.ArtifactContentDigest.parse(
                            entry.artifactDigest()),
                    entry.grantedPermissions()));
        }
        return policy;
    }

    private static void invokePermissionHooks(
            ExtensionPermissionHooks hooks,
            ManagedExtensionHostPolicy policy,
            ManagedExtensionPublicationOutcome outcome) {
        if (outcome == null) {
            return;
        }
        for (org.webharvest.plugin.spi.PluginProviderDescriptor descriptor : outcome.reconcile().descriptors()) {
            if (!policy.admission(descriptor).executable()) {
                continue;
            }
            for (org.webharvest.plugin.spi.PluginProviderDescriptor.Component component
                    : descriptor.components()) {
                for (String permission : component.requiredPermissions()) {
                    hooks.invokeForPermission(descriptor.providerId(), permission);
                }
            }
        }
    }

    private static void logPolicyDiagnostics(ManagedExtensionPublicationOutcome outcome) {
        if (outcome == null || outcome.policyDiagnostics().isEmpty()) {
            return;
        }
        for (ExtensionPolicyDiagnostic diagnostic : outcome.policyDiagnostics()) {
            if (ExtensionPolicyDiagnostic.UNKNOWN_PERMISSION.equals(diagnostic.category())) {
                LOG.warn(
                        "Managed extension policy denied provider '{}': {}",
                        diagnostic.providerId(),
                        diagnostic.message());
            } else {
                LOG.info(
                        "Managed extension policy: {} provider '{}': {}",
                        diagnostic.category(),
                        diagnostic.providerId(),
                        diagnostic.message());
            }
        }
    }

}