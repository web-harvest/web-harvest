/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Immutable terminal outcome for one partition.
 *
 * @param <R> per-partition result type
 */
public final class PartitionOutcome<R> {

    /** Terminal state of one partition. */
    public enum Status {
        /** Partition completed successfully and may carry a result. */
        SUCCEEDED,
        /** Adapter reported a definitive partition failure. */
        FAILED,
        /** Partition was cancelled after it started. */
        CANCELLED,
        /** Partition was admitted but positively removed before it started. */
        NOT_STARTED,
        /** Partition started but its final external effect or completion is unknown. */
        UNKNOWN
    }

    private final String partitionId;
    private final Status status;
    private final R result;
    private final Throwable failure;

    /**
     * Creates a validated terminal outcome.
     *
     * @param partitionId stable non-blank partition identifier
     * @param status terminal partition state
     * @param result result value, permitted only for {@link Status#SUCCEEDED}
     * @param failure failure detail, required for {@link Status#FAILED} and optional for UNKNOWN
     * @throws IllegalArgumentException when identifier or result/failure combinations are invalid
     * @throws NullPointerException when status is {@code null}
     */
    public PartitionOutcome(final String partitionId, final Status status, final R result,
                            final Throwable failure) {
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
     * Returns the terminal partition state.
     *
     * @return partition status
     */
    public Status getStatus() {
        return status;
    }

    /**
     * Returns the successful result, or {@code null} for non-success outcomes.
     *
     * @return result value or {@code null}
     */
    public R getResult() {
        return result;
    }

    /**
     * Returns failure detail when available.
     *
     * @return failure, or {@code null} when no failure detail is available
     */
    public Throwable getFailure() {
        return failure;
    }
}
