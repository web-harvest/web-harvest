/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.util.Objects;

/**
 * Actionable reconciliation diagnostic with a stable category.
 *
 * @param category stable error category
 * @param logicalArtifactId affected artifact id or empty when global
 * @param message human-readable message without secrets
 */
public record ReconcileDiagnostic(String category, String logicalArtifactId, String message) {

    /** Stable categories emitted by the managed extension pipeline. */
    public static final String STAGING_INVALID = "STAGING_INVALID";
    public static final String DIGEST_MISMATCH = "DIGEST_MISMATCH";
    public static final String DESCRIPTOR_PARSE_ERROR = "DESCRIPTOR_PARSE_ERROR";
    public static final String ARCHIVE_INVALID = "ARCHIVE_INVALID";
    public static final String ARTIFACT_TOO_LARGE = "ARTIFACT_TOO_LARGE";
    public static final String PATH_TRAVERSAL = "PATH_TRAVERSAL";

    /** Validates diagnostic fields. */
    public ReconcileDiagnostic {
        category = requireToken(category, "category");
        logicalArtifactId = logicalArtifactId == null ? "" : logicalArtifactId.trim();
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