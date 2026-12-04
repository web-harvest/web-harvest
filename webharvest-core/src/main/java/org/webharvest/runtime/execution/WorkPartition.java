/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Immutable identity and adapter-owned input for one logical unit of work.
 *
 * @param <P> adapter-owned payload type
 */
public final class WorkPartition<P> {

    private final String partitionId;
    private final P payload;

    /**
     * Creates a partition with a stable non-blank identifier and non-null payload.
     *
     * @param partitionId stable identifier unique within the containing plan
     * @param payload immutable adapter-owned input for the partition
     * @throws IllegalArgumentException when the identifier is blank
     * @throws NullPointerException when payload is {@code null}
     */
    public WorkPartition(final String partitionId, final P payload) {
        if (partitionId == null || partitionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Partition ID cannot be null or empty");
        }
        this.partitionId = partitionId;
        this.payload = Objects.requireNonNull(payload, "Partition payload cannot be null");
    }

    /**
     * Returns the stable partition identifier.
     *
     * @return partition identifier
     */
    public String getPartitionId() {
        return partitionId;
    }

    /**
     * Returns the adapter-owned payload.
     *
     * <p>The caller must supply an immutable payload or otherwise guarantee that
     * it is not mutated while the plan is executing. Core does not deep-copy it.</p>
     *
     * @return partition payload
     */
    public P getPayload() {
        return payload;
    }
}
