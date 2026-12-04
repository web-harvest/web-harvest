/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Caller-requested execution constraints for one finite plan.
 *
 * <p>The runtime may reduce requested concurrency to fit runtime-wide and
 * per-session limits; it must never exceed this request. Version 1 performs no
 * implicit retries. In particular, FAILED and UNKNOWN partition outcomes are
 * not automatically retried; adapters need explicit idempotency guarantees
 * before implementing their own retry behavior.</p>
 */
public final class WorkExecutionPolicy {

    private final int maxConcurrentPartitions;
    private final WorkFailurePolicy failurePolicy;

    /**
     * Creates caller-requested execution constraints.
     *
     * @param maxConcurrentPartitions requested upper bound on active partitions
     * @param failurePolicy behavior after a partition fails
     * @throws IllegalArgumentException when concurrency is not positive
     * @throws NullPointerException when failure policy is {@code null}
     */
    public WorkExecutionPolicy(final int maxConcurrentPartitions, final WorkFailurePolicy failurePolicy) {
        if (maxConcurrentPartitions < 1) {
            throw new IllegalArgumentException("Maximum concurrent partitions must be positive");
        }
        this.maxConcurrentPartitions = maxConcurrentPartitions;
        this.failurePolicy = Objects.requireNonNull(failurePolicy, "Failure policy cannot be null");
    }

    /**
     * Returns the caller-requested active partition ceiling.
     *
     * @return requested maximum concurrent partitions
     */
    public int getMaxConcurrentPartitions() {
        return maxConcurrentPartitions;
    }

    /**
     * Returns the selected scheduling behavior after a partition failure.
     *
     * @return failure policy
     */
    public WorkFailurePolicy getFailurePolicy() {
        return failurePolicy;
    }
}
