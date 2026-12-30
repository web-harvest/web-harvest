/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Caller-requested execution constraints for one admitted plan.
 *
 * <p>Runtime {@link WorkAdmissionLimits} may only reduce concurrency and reject admission
 * before any partition starts. Core performs no implicit retries; {@code UNKNOWN} outcomes
 * are not retry-safe without adapter-specific idempotency proof.</p>
 */
public final class WorkExecutionPolicy {

    private final int maxConcurrentPartitions;
    private final WorkFailurePolicy failurePolicy;
    private final WorkSemantics semantics;

    public WorkExecutionPolicy(int maxConcurrentPartitions,
                               WorkFailurePolicy failurePolicy,
                               WorkSemantics semantics) {
        if (maxConcurrentPartitions < 1) {
            throw new IllegalArgumentException("Maximum concurrent partitions must be positive");
        }
        this.maxConcurrentPartitions = maxConcurrentPartitions;
        this.failurePolicy = Objects.requireNonNull(failurePolicy, "Failure policy cannot be null");
        this.semantics = Objects.requireNonNull(semantics, "Work semantics cannot be null");
    }

    public int getMaxConcurrentPartitions() {
        return maxConcurrentPartitions;
    }

    public WorkFailurePolicy getFailurePolicy() {
        return failurePolicy;
    }

    public WorkSemantics getSemantics() {
        return semantics;
    }
}
