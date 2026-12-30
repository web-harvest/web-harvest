/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable finite plan of uniquely identified partitions.
 *
 * @param <P> adapter-owned opaque partition payload type
 */
public final class WorkPlan<P> {

    private final String planId;
    private final List<WorkPartition<P>> partitions;

    /**
     * Creates an immutable snapshot of the supplied partitions.
     *
     * @param planId stable plan identifier
     * @param partitions finite non-empty partition list
     * @throws IllegalArgumentException when {@code planId} is blank, the list is empty,
     *         contains duplicates or null entries
     * @throws NullPointerException when {@code partitions} is null
     */
    public WorkPlan(String planId, List<WorkPartition<P>> partitions) {
        if (planId == null || planId.trim().isEmpty()) {
            throw new IllegalArgumentException("Plan ID cannot be null or empty");
        }
        Objects.requireNonNull(partitions, "Partitions cannot be null");
        if (partitions.isEmpty()) {
            throw new IllegalArgumentException("A work plan must contain at least one partition");
        }

        List<WorkPartition<P>> snapshot = List.copyOf(partitions);
        Set<String> ids = new HashSet<>();
        for (WorkPartition<P> partition : snapshot) {
            Objects.requireNonNull(partition, "A work partition cannot be null");
            if (!ids.add(partition.getPartitionId())) {
                throw new IllegalArgumentException(
                    "Duplicate partition ID in work plan: " + partition.getPartitionId());
            }
        }
        this.planId = planId;
        this.partitions = snapshot;
    }

    /**
     * Returns the stable plan identifier.
     *
     * @return plan identifier
     */
    public String getPlanId() {
        return planId;
    }

    /**
     * Returns an immutable list view of partitions in plan order.
     *
     * @return unmodifiable partition list
     */
    public List<WorkPartition<P>> getPartitions() {
        return partitions;
    }

    /**
     * Returns the number of partitions in this plan.
     *
     * @return partition count
     */
    public int getPartitionCount() {
        return partitions.size();
    }
}