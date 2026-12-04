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
 * Immutable finite snapshot of uniquely identified work partitions and their
 * explicit read or write semantics.
 *
 * <p>The constructor snapshots the list but does not deep-copy adapter payloads.
 * Payloads must be immutable for the duration of execution. A runtime applies its
 * configured hard plan-size and outstanding-capacity limits during atomic admission.</p>
 */
public final class WorkPlan<P> {

    private final String planId;
    private final WorkSemantics semantics;
    private final List<WorkPartition<P>> partitions;

    /**
     * Creates an immutable finite work plan.
     *
     * @param planId stable non-blank identifier for this logical plan
     * @param semantics explicit read consistency or write transaction semantics
     * @param partitions non-empty finite list of uniquely identified partitions
     * @throws IllegalArgumentException when the plan ID is blank or partitions are empty
     * @throws NullPointerException when semantics, partitions or a partition entry is {@code null}
     */
    public WorkPlan(final String planId, final WorkSemantics semantics,
                    final List<WorkPartition<P>> partitions) {
        if (planId == null || planId.trim().isEmpty()) {
            throw new IllegalArgumentException("Plan ID cannot be null or empty");
        }
        this.semantics = Objects.requireNonNull(semantics, "Work semantics cannot be null");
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
     * Returns the explicit read or write semantics for this plan.
     *
     * @return immutable work semantics
     */
    public WorkSemantics getSemantics() {
        return semantics;
    }

    /**
     * Returns the immutable partition snapshot in source plan order.
     *
     * @return unmodifiable ordered partition list
     */
    public List<WorkPartition<P>> getPartitions() {
        return partitions;
    }

    /**
     * Returns the finite number of partitions in this plan.
     *
     * @return partition count
     */
    public int getPartitionCount() {
        return partitions.size();
    }
}
