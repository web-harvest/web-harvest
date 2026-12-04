/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Indicates that a complete finite work plan was rejected before any partition started.
 */
public class WorkAdmissionException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Reason the plan could not be admitted atomically. */
    public enum Reason {
        /** The plan contains more partitions than the configured per-plan maximum. */
        PLAN_LIMIT,
        /** Runtime-wide outstanding partition capacity is exhausted. */
        RUNTIME_CAPACITY,
        /** The owning session's outstanding partition capacity is exhausted. */
        SESSION_CAPACITY
    }

    private final Reason reason;
    private final int requestedPartitions;
    private final int availableCapacity;

    /**
     * Creates a structured admission rejection.
     *
     * @param reason rejection reason
     * @param requestedPartitions number of partitions in the rejected plan
     * @param availableCapacity maximum number of partitions that could be admitted
     * @throws IllegalArgumentException when counts are negative
     * @throws NullPointerException when reason is {@code null}
     */
    public WorkAdmissionException(final Reason reason, final int requestedPartitions,
                                  final int availableCapacity) {
        super(buildMessage(reason, requestedPartitions, availableCapacity));
        if (requestedPartitions < 0 || availableCapacity < 0) {
            throw new IllegalArgumentException("Admission counts cannot be negative");
        }
        this.reason = java.util.Objects.requireNonNull(reason, "Admission reason cannot be null");
        this.requestedPartitions = requestedPartitions;
        this.availableCapacity = availableCapacity;
    }

    /**
     * Returns the reason the plan was rejected.
     *
     * @return structured rejection reason
     */
    public Reason getReason() {
        return reason;
    }

    /**
     * Returns the number of partitions requested by the rejected plan.
     *
     * @return requested partition count
     */
    public int getRequestedPartitions() {
        return requestedPartitions;
    }

    /**
     * Returns the available capacity at the time of the atomic admission check.
     *
     * @return available partition capacity
     */
    public int getAvailableCapacity() {
        return availableCapacity;
    }

    private static String buildMessage(final Reason reason, final int requestedPartitions,
                                       final int availableCapacity) {
        return "Work plan admission rejected (" + reason + "): requested "
            + requestedPartitions + " partitions, available capacity " + availableCapacity;
    }
}
