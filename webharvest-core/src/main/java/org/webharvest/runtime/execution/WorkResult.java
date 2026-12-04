/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.List;
import java.util.Objects;

/**
 * Immutable aggregate of exactly one terminal outcome per partition, in original plan order.
 *
 * <p>Aggregate status does not imply a transaction spanning multiple partitions.
 * Streaming item order is preserved within each partition; cross-partition stream
 * order follows worker completion and is not globally ordered.</p>
 */
public final class WorkResult<R> {

    /** Aggregate terminal state derived from the partition outcomes. */
    public enum Status {
        /** Every partition completed successfully. */
        SUCCEEDED,
        /** At least one partition succeeded and at least one did not. */
        PARTIALLY_SUCCEEDED,
        /** No partition succeeded and at least one failed or has an unknown outcome. */
        FAILED,
        /** No partition succeeded and all remaining partitions were cancelled or not started. */
        CANCELLED
    }

    private final String planId;
    private final WorkSemantics semantics;
    private final Status status;
    private final List<PartitionOutcome<R>> outcomes;

    /**
     * Creates a result whose outcomes exactly match the plan's partition IDs and order.
     *
     * @param plan immutable plan that was admitted
     * @param outcomes exactly one terminal outcome for each plan partition, in plan order
     * @throws IllegalArgumentException when outcome count or partition order differs from the plan
     * @throws NullPointerException when plan, outcomes or an outcome entry is {@code null}
     */
    public WorkResult(final WorkPlan<?> plan, final List<PartitionOutcome<R>> outcomes) {
        Objects.requireNonNull(plan, "Work plan cannot be null");
        Objects.requireNonNull(outcomes, "Partition outcomes cannot be null");
        if (outcomes.size() != plan.getPartitionCount()) {
            throw new IllegalArgumentException(
                "Expected " + plan.getPartitionCount() + " partition outcomes but received " + outcomes.size());
        }

        List<PartitionOutcome<R>> snapshot = List.copyOf(outcomes);
        boolean succeeded = false;
        boolean unsuccessful = false;
        boolean failed = false;
        for (int i = 0; i < snapshot.size(); i++) {
            PartitionOutcome<R> outcome = Objects.requireNonNull(snapshot.get(i), "Partition outcome cannot be null");
            String expectedPartitionId = plan.getPartitions().get(i).getPartitionId();
            if (!expectedPartitionId.equals(outcome.getPartitionId())) {
                throw new IllegalArgumentException(
                    "Outcome at index " + i + " must match plan partition " + expectedPartitionId
                        + " but was " + outcome.getPartitionId());
            }
            if (outcome.getStatus() == PartitionOutcome.Status.SUCCEEDED) {
                succeeded = true;
            } else {
                unsuccessful = true;
                failed |= outcome.getStatus() == PartitionOutcome.Status.FAILED
                    || outcome.getStatus() == PartitionOutcome.Status.UNKNOWN;
            }
        }
        if (succeeded && unsuccessful) {
            status = Status.PARTIALLY_SUCCEEDED;
        } else if (succeeded) {
            status = Status.SUCCEEDED;
        } else if (failed) {
            status = Status.FAILED;
        } else {
            status = Status.CANCELLED;
        }
        this.planId = plan.getPlanId();
        this.semantics = plan.getSemantics();
        this.outcomes = snapshot;
    }

    /**
     * Returns the originating plan identifier.
     *
     * @return plan identifier
     */
    public String getPlanId() {
        return planId;
    }

    /**
     * Returns the read/write semantics requested by the originating plan.
     *
     * @return immutable work semantics
     */
    public WorkSemantics getSemantics() {
        return semantics;
    }

    /**
     * Returns the aggregate terminal state.
     *
     * @return aggregate status
     */
    public Status getStatus() {
        return status;
    }

    /**
     * Returns one outcome per plan partition in original plan order.
     *
     * @return unmodifiable ordered outcome list
     */
    public List<PartitionOutcome<R>> getOutcomes() {
        return outcomes;
    }
}
