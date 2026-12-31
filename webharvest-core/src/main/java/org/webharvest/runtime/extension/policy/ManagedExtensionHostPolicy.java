/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;

/**
 * Backend-neutral host policy for managed external extension providers.
 *
 * <p>Discovered, enabled and authorized states are explicit. External providers are
 * disabled and unauthorized by default. Built-in providers keep existing behavior and
 * are always executable when presented to this policy.</p>
 */
public final class ManagedExtensionHostPolicy {

    private static final Logger LOG = LoggerFactory.getLogger(ManagedExtensionHostPolicy.class);

    private final Set<String> knownPermissions;
    private final Set<String> enabledExternalProviderIds = new HashSet<>();
    private final Map<String, ExternalExtensionProviderGrant> grantsByProviderId = new HashMap<>();

    /**
     * Creates a policy with a closed permission vocabulary.
     *
     * @param knownPermissions permission identifiers the host understands; unknown required
     *        permissions are denied
     * @throws IllegalArgumentException when {@code knownPermissions} contains blank values
     */
    public ManagedExtensionHostPolicy(Set<String> knownPermissions) {
        this.knownPermissions = Set.copyOf(Objects.requireNonNull(knownPermissions, "knownPermissions"));
        if (this.knownPermissions.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("knownPermissions must not contain blank values");
        }
    }

    /**
     * Enables one external provider for selection by host policy.
     *
     * @param providerId external provider identity
     */
    public void enableExternalProvider(String providerId) {
        enabledExternalProviderIds.add(requireId(providerId, "providerId"));
    }

    /**
     * Records or replaces an authorization grant for one external provider.
     *
     * @param grant grant bound to provider id and artifact digest
     */
    public void grantExternal(ExternalExtensionProviderGrant grant) {
        Objects.requireNonNull(grant, "grant");
        grantsByProviderId.put(grant.providerId(), grant);
    }

    /**
     * Describes policy state for one provider descriptor.
     *
     * @param descriptor provider contribution
     * @return lifecycle view
     */
    public ExtensionProviderPolicyState describe(PluginProviderDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        if (isBuiltIn(descriptor)) {
            return new ExtensionProviderPolicyState(true, true, true, true);
        }
        boolean discovered = true;
        boolean enabled = enabledExternalProviderIds.contains(descriptor.providerId());
        boolean authorized = grantCovers(descriptor) == null;
        boolean executable = admission(descriptor).executable();
        return new ExtensionProviderPolicyState(discovered, enabled, authorized, executable);
    }

    /**
     * Evaluates whether a provider may be prepared on an execution backend.
     *
     * @param descriptor provider contribution with verified digest metadata
     * @return admission outcome
     */
    public ExtensionProviderAdmission admission(PluginProviderDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        if (isBuiltIn(descriptor)) {
            return ExtensionProviderAdmission.permit();
        }
        String providerId = descriptor.providerId();
        if (!enabledExternalProviderIds.contains(providerId)) {
            return ExtensionProviderAdmission.deny(new ExtensionPolicyDiagnostic(
                    ExtensionPolicyDiagnostic.NOT_ENABLED,
                    providerId,
                    "External provider is disabled by default; enablement is required"));
        }
        ExtensionPolicyDiagnostic grantIssue = grantCovers(descriptor);
        if (grantIssue != null) {
            return ExtensionProviderAdmission.deny(grantIssue);
        }
        for (PluginProviderDescriptor.Component component : descriptor.components()) {
            for (String required : component.requiredPermissions()) {
                if (!knownPermissions.contains(required)) {
                    LOG.warn(
                            "Unknown permission '{}' required by provider '{}'; denying activation",
                            required,
                            providerId);
                    return ExtensionProviderAdmission.deny(new ExtensionPolicyDiagnostic(
                            ExtensionPolicyDiagnostic.UNKNOWN_PERMISSION,
                            providerId,
                            "Provider requires unknown permission '" + required + "'"));
                }
            }
        }
        ExternalExtensionProviderGrant grant = grantsByProviderId.get(providerId);
        for (PluginProviderDescriptor.Component component : descriptor.components()) {
            for (String required : component.requiredPermissions()) {
                if (!grant.grantedPermissions().contains(required)) {
                    return ExtensionProviderAdmission.deny(new ExtensionPolicyDiagnostic(
                            ExtensionPolicyDiagnostic.NOT_AUTHORIZED,
                            providerId,
                            "Provider requires permission '" + required + "' that is not granted"));
                }
            }
        }
        return ExtensionProviderAdmission.permit();
    }

    private ExtensionPolicyDiagnostic grantCovers(PluginProviderDescriptor descriptor) {
        ExternalExtensionProviderGrant grant = grantsByProviderId.get(descriptor.providerId());
        if (grant == null) {
            return new ExtensionPolicyDiagnostic(
                    ExtensionPolicyDiagnostic.DEFAULT_DENY,
                    descriptor.providerId(),
                    "External provider is not authorized");
        }
        ArtifactContentDigest descriptorDigest;
        try {
            descriptorDigest = ArtifactContentDigest.parse(descriptor.artifactDigest());
        } catch (IllegalArgumentException exception) {
            return new ExtensionPolicyDiagnostic(
                    ExtensionPolicyDiagnostic.NOT_AUTHORIZED,
                    descriptor.providerId(),
                    "Provider artifact digest is invalid");
        }
        if (!grant.artifactDigest().equals(descriptorDigest)) {
            return new ExtensionPolicyDiagnostic(
                    ExtensionPolicyDiagnostic.GRANT_DIGEST_MISMATCH,
                    descriptor.providerId(),
                    "Authorization grant does not match verified artifact digest");
        }
        return null;
    }

    private static boolean isBuiltIn(PluginProviderDescriptor descriptor) {
        return descriptor.provenance().sourceKind() != PluginDescriptorProvenance.SourceKind.EXTERNAL;
    }

    private static String requireId(String value, String name) {
        Objects.requireNonNull(value, name);
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return trimmed;
    }
}