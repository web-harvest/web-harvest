/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.util.Objects;

/**
 * Actionable host-policy diagnostic without secrets or host filesystem paths.
 *
 * @param category stable denial category
 * @param providerId affected provider id or empty when global
 * @param message human-readable message
 */
public record ExtensionPolicyDiagnostic(String category, String providerId, String message) {

    /** External provider is discovered but not enabled by host policy. */
    public static final String NOT_ENABLED = "NOT_ENABLED";
    /** External provider has no grant or an insufficient grant. */
    public static final String NOT_AUTHORIZED = "NOT_AUTHORIZED";
    /** Grant digest does not match the verified artifact digest. */
    public static final String GRANT_DIGEST_MISMATCH = "GRANT_DIGEST_MISMATCH";
    /** Descriptor requests a permission unknown to the host. */
    public static final String UNKNOWN_PERMISSION = "UNKNOWN_PERMISSION";
    /** Default deny for external providers without explicit enablement and grant. */
    public static final String DEFAULT_DENY = "DEFAULT_DENY";

    /** Validates diagnostic fields. */
    public ExtensionPolicyDiagnostic {
        category = requireToken(category, "category");
        providerId = providerId == null ? "" : providerId.trim();
        message = Objects.requireNonNull(message, "message");
    }

    private static String requireToken(String value, String name) {
        Objects.requireNonNull(value, name);
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return trimmed;
    }
}