/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Immutable finite admission ceilings enforced by a runtime coordinator before any
 * partition of a plan starts.
 *
 * <p>Admission is atomic: the entire plan is rejected when any limit cannot be reserved.
 * Implementations must not enqueue one unbounded task per partition merely because active
 * concurrency is capped.</p>
 */
public final class WorkAdmissionLimits {

    private final int maxPartitionsPerPlan;
    private final int maxOutstandingPartitionsPerRuntime;
    private final int maxOutstandingPartitionsPerSession;
    private final int maxActiveConcurrentPartitions;

    public WorkAdmissionLimits(int maxPartitionsPerPlan,
                               int maxOutstandingPartitionsPerRuntime,
                               int maxOutstandingPartitionsPerSession,
                               int maxActiveConcurrentPartitions) {
        if (maxPartitionsPerPlan < 1) {
            throw new IllegalArgumentException("Maximum partitions per plan must be positive");
        }
        if (maxOutstandingPartitionsPerRuntime < 1) {
            throw new IllegalArgumentException("Maximum outstanding partitions per runtime must be positive");
        }
        if (maxOutstandingPartitionsPerSession < 1) {
            throw new IllegalArgumentException("Maximum outstanding partitions per session must be positive");
        }
        if (maxActiveConcurrentPartitions < 1) {
            throw new IllegalArgumentException("Maximum active concurrent partitions must be positive");
        }
        this.maxPartitionsPerPlan = maxPartitionsPerPlan;
        this.maxOutstandingPartitionsPerRuntime = maxOutstandingPartitionsPerRuntime;
        this.maxOutstandingPartitionsPerSession = maxOutstandingPartitionsPerSession;
        this.maxActiveConcurrentPartitions = maxActiveConcurrentPartitions;
    }

    public int getMaxPartitionsPerPlan() {
        return maxPartitionsPerPlan;
    }

    public int getMaxOutstandingPartitionsPerRuntime() {
        return maxOutstandingPartitionsPerRuntime;
    }

    public int getMaxOutstandingPartitionsPerSession() {
        return maxOutstandingPartitionsPerSession;
    }

    public int getMaxActiveConcurrentPartitions() {
        return maxActiveConcurrentPartitions;
    }

    /**
     * Validates that a plan with the given partition count can be admitted under current
     * outstanding counters and returns the effective concurrency ceiling for the plan.
     *
     * @param planPartitionCount partitions in the admitted plan
     * @param runtimeOutstandingPartitions partitions already admitted but not yet complete
     * @param sessionOutstandingPartitions session-local partitions already admitted but not complete
     * @param requestedMaxConcurrentPartitions caller-requested concurrency from the policy
     * @return effective admitted concurrency ceiling after runtime and policy limits
     * @throws WorkAdmissionException when any admission ceiling would be exceeded
     */
    public int validateAndEffectiveConcurrency(int planPartitionCount,
                                               int runtimeOutstandingPartitions,
                                               int sessionOutstandingPartitions,
                                               int requestedMaxConcurrentPartitions) {
        if (planPartitionCount < 1) {
            throw new IllegalArgumentException("Plan partition count must be positive");
        }
        if (requestedMaxConcurrentPartitions < 1) {
            throw new IllegalArgumentException("Requested maximum concurrent partitions must be positive");
        }
        if (runtimeOutstandingPartitions < 0 || sessionOutstandingPartitions < 0) {
            throw new IllegalArgumentException("Outstanding partition counters cannot be negative");
        }
        if (planPartitionCount > maxPartitionsPerPlan) {
            throw new WorkAdmissionException(
                "Plan partition count " + planPartitionCount + " exceeds limit " + maxPartitionsPerPlan);
        }
        if (runtimeOutstandingPartitions + planPartitionCount > maxOutstandingPartitionsPerRuntime) {
            throw new WorkAdmissionException(
                "Runtime outstanding partition capacity exceeded: "
                    + (runtimeOutstandingPartitions + planPartitionCount) + " > "
                    + maxOutstandingPartitionsPerRuntime);
        }
        if (sessionOutstandingPartitions + planPartitionCount > maxOutstandingPartitionsPerSession) {
            throw new WorkAdmissionException(
                "Session outstanding partition capacity exceeded: "
                    + (sessionOutstandingPartitions + planPartitionCount) + " > "
                    + maxOutstandingPartitionsPerSession);
        }
        int effective = Math.min(requestedMaxConcurrentPartitions, maxActiveConcurrentPartitions);
        return Math.min(effective, planPartitionCount);
    }
}