/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Immutable terminal outcome for one partition.
 *
 * @param <R> partition result type when {@link Status#SUCCEEDED}
 */
public final class PartitionOutcome<R> {

    /**
     * Terminal partition execution status.
     */
    public enum Status {
        /** Partition completed successfully. */
        SUCCEEDED,
        /** Partition failed with a recorded failure. */
        FAILED,
        /** Partition was cancelled before or during execution. */
        CANCELLED,
        /** Partition was never started, for example after {@link WorkFailurePolicy#FAIL_FAST}. */
        NOT_STARTED,
        /** Partition outcome is unknown and not retry-safe without adapter proof. */
        UNKNOWN
    }

    private final String partitionId;
    private final Status status;
    private final R result;
    private final Throwable failure;

    /**
     * Creates one immutable terminal outcome.
     *
     * @param partitionId stable partition identifier
     * @param status terminal status
     * @param result successful result, or {@code null} when not successful
     * @param failure failure detail for {@link Status#FAILED} or optional for
     *        {@link Status#UNKNOWN}
     * @throws IllegalArgumentException when identifiers or status/result combinations are invalid
     * @throws NullPointerException when {@code status} is null
     */
    public PartitionOutcome(String partitionId, Status status, R result, Throwable failure) {
        if (partitionId == null || partitionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Partition ID cannot be null or empty");
        }
        this.partitionId = partitionId;
        this.status = Objects.requireNonNull(status, "Partition status cannot be null");
        if (status == Status.FAILED && failure == null) {
            throw new IllegalArgumentException("A failed partition must include its failure");
        }
        if (status != Status.FAILED && status != Status.UNKNOWN && failure != null) {
            throw new IllegalArgumentException("Only failed or unknown outcomes may include a failure");
        }
        if (status != Status.SUCCEEDED && result != null) {
            throw new IllegalArgumentException("Only successful outcomes may include a result");
        }
        this.result = result;
        this.failure = failure;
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
     * Returns the terminal status for this partition.
     *
     * @return partition status
     */
    public Status getStatus() {
        return status;
    }

    /**
     * Returns the successful result when {@link #getStatus()} is {@link Status#SUCCEEDED}.
     *
     * @return partition result, or {@code null} otherwise
     */
    public R getResult() {
        return result;
    }

    /**
     * Returns failure detail for failed or unknown outcomes.
     *
     * @return failure cause, or {@code null} when absent
     */
    public Throwable getFailure() {
        return failure;
    }
}