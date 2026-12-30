/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.util.Objects;
import java.util.Set;

import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;

/**
 * Authorization grant bound to one external provider identity and verified artifact digest.
 *
 * @param providerId stable provider identity
 * @param artifactDigest digest of immutable provider bytes
 * @param grantedPermissions permission identifiers approved by the host
 */
public record ExternalExtensionProviderGrant(
        String providerId,
        ArtifactContentDigest artifactDigest,
        Set<String> grantedPermissions) {

    /** Validates grant fields. */
    public ExternalExtensionProviderGrant {
        providerId = requireId(providerId, "providerId");
        artifactDigest = Objects.requireNonNull(artifactDigest, "artifactDigest");
        grantedPermissions = Set.copyOf(Objects.requireNonNull(grantedPermissions, "grantedPermissions"));
        if (grantedPermissions.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("grantedPermissions must not contain blank values");
        }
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