/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Immutable, content-addressed artifact retained by the managed extension store.
 *
 * @param logicalArtifactId operator-facing identity (for example incoming file name)
 * @param contentDigest digest of exact promoted bytes
 * @param storedPath immutable path under the content store
 * @param byteLength promoted byte length
 */
public record PromotedArtifact(
        String logicalArtifactId,
        ArtifactContentDigest contentDigest,
        Path storedPath,
        long byteLength) {

    /** Validates promoted artifact fields. */
    public PromotedArtifact {
        logicalArtifactId = requireId(logicalArtifactId, "logicalArtifactId");
        contentDigest = Objects.requireNonNull(contentDigest, "contentDigest");
        storedPath = Objects.requireNonNull(storedPath, "storedPath");
        if (byteLength < 0) {
            throw new IllegalArgumentException("byteLength must not be negative");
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