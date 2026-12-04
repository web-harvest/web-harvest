/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Immutable hard limits for finite partitioned-work admission.
 *
 * <p>Outstanding capacity includes both queued and running partitions. A service
 * implementation must evaluate these limits and reserve the complete plan under
 * the same admission lock before scheduling any partition. This value object is
 * a deterministic policy check; it does not reserve capacity or create workers.</p>
 */
public final class WorkAdmissionLimits {

    private final int maxPartitionsPerPlan;
    private final int maxOutstandingPartitionsPerRuntime;
    private final int maxOutstandingPartitionsPerSession;
    private final int maxConcurrentPartitionsPerRuntime;
    private final int maxConcurrentPartitionsPerSession;

    /**
     * Creates finite runtime and per-session admission limits.
     *
     * @param maxPartitionsPerPlan hard maximum number of partitions in one plan
     * @param maxOutstandingPartitionsPerRuntime hard runtime-wide queued plus running limit
     * @param maxOutstandingPartitionsPerSession hard per-session queued plus running limit
     * @param maxConcurrentPartitionsPerRuntime hard runtime-wide active worker limit
     * @param maxConcurrentPartitionsPerSession hard per-session active worker limit
     * @throws IllegalArgumentException when limits are non-positive or inconsistent
     */
    public WorkAdmissionLimits(final int maxPartitionsPerPlan,
                               final int maxOutstandingPartitionsPerRuntime,
                               final int maxOutstandingPartitionsPerSession,
                               final int maxConcurrentPartitionsPerRuntime,
                               final int maxConcurrentPartitionsPerSession) {
        requirePositive(maxPartitionsPerPlan, "Maximum partitions per plan");
        requirePositive(maxOutstandingPartitionsPerRuntime, "Maximum runtime outstanding partitions");
        requirePositive(maxOutstandingPartitionsPerSession, "Maximum session outstanding partitions");
        requirePositive(maxConcurrentPartitionsPerRuntime, "Maximum runtime concurrency");
        requirePositive(maxConcurrentPartitionsPerSession, "Maximum session concurrency");
        if (maxOutstandingPartitionsPerSession < maxPartitionsPerPlan) {
            throw new IllegalArgumentException(
                "Session outstanding capacity must fit at least one maximum-size plan");
        }
        if (maxOutstandingPartitionsPerRuntime < maxOutstandingPartitionsPerSession) {
            throw new IllegalArgumentException(
                "Runtime outstanding capacity must be at least the per-session capacity");
        }
        if (maxConcurrentPartitionsPerSession > maxOutstandingPartitionsPerSession
            || maxConcurrentPartitionsPerRuntime > maxOutstandingPartitionsPerRuntime) {
            throw new IllegalArgumentException("Concurrency limits cannot exceed outstanding capacity");
        }
        if (maxConcurrentPartitionsPerRuntime < maxConcurrentPartitionsPerSession) {
            throw new IllegalArgumentException(
                "Runtime concurrency must be at least the per-session concurrency");
        }
        this.maxPartitionsPerPlan = maxPartitionsPerPlan;
        this.maxOutstandingPartitionsPerRuntime = maxOutstandingPartitionsPerRuntime;
        this.maxOutstandingPartitionsPerSession = maxOutstandingPartitionsPerSession;
        this.maxConcurrentPartitionsPerRuntime = maxConcurrentPartitionsPerRuntime;
        this.maxConcurrentPartitionsPerSession = maxConcurrentPartitionsPerSession;
    }

    /**
     * Validates whether a complete plan can be reserved and returns its effective
     * concurrency ceiling.
     *
     * <p>The caller must invoke this method while holding the same reservation
     * boundary used to update runtime and session outstanding counts. The caller
     * must reserve all plan partitions before any worker is submitted. The returned
     * concurrency is the minimum of caller request and runtime/session ceilings.</p>
     *
     * @param plan finite immutable work plan
     * @param policy caller-requested execution policy
     * @param runtimeOutstandingPartitions currently reserved runtime-wide queued plus running count
     * @param sessionOutstandingPartitions currently reserved owner-session queued plus running count
     * @return effective maximum concurrent partition count for this plan
     * @throws WorkAdmissionException when plan-size, runtime or session capacity is exceeded
     * @throws IllegalArgumentException when outstanding counts are negative
     * @throws NullPointerException when plan or policy is {@code null}
     */
    public int validateAdmission(final WorkPlan<?> plan, final WorkExecutionPolicy policy,
                                 final int runtimeOutstandingPartitions,
                                 final int sessionOutstandingPartitions) {
        Objects.requireNonNull(plan, "Work plan cannot be null");
        Objects.requireNonNull(policy, "Work execution policy cannot be null");
        if (runtimeOutstandingPartitions < 0 || sessionOutstandingPartitions < 0) {
            throw new IllegalArgumentException("Outstanding partition counts cannot be negative");
        }

        int requested = plan.getPartitionCount();
        if (requested > maxPartitionsPerPlan) {
            throw new WorkAdmissionException(
                WorkAdmissionException.Reason.PLAN_LIMIT, requested, maxPartitionsPerPlan);
        }
        int runtimeAvailable = maxOutstandingPartitionsPerRuntime - runtimeOutstandingPartitions;
        if ((long) runtimeOutstandingPartitions + requested > maxOutstandingPartitionsPerRuntime) {
            throw new WorkAdmissionException(
                WorkAdmissionException.Reason.RUNTIME_CAPACITY, requested, Math.max(0, runtimeAvailable));
        }
        int sessionAvailable = maxOutstandingPartitionsPerSession - sessionOutstandingPartitions;
        if ((long) sessionOutstandingPartitions + requested > maxOutstandingPartitionsPerSession) {
            throw new WorkAdmissionException(
                WorkAdmissionException.Reason.SESSION_CAPACITY, requested, Math.max(0, sessionAvailable));
        }

        return Math.min(plan.getPartitionCount(), Math.min(policy.getMaxConcurrentPartitions(),
            Math.min(maxConcurrentPartitionsPerRuntime, maxConcurrentPartitionsPerSession)));
    }

    /**
     * Returns the hard maximum partition count for one plan.
     *
     * @return maximum plan partition count
     */
    public int getMaxPartitionsPerPlan() {
        return maxPartitionsPerPlan;
    }

    /**
     * Returns the runtime-wide queued plus running partition capacity.
     *
     * @return maximum outstanding runtime partition count
     */
    public int getMaxOutstandingPartitionsPerRuntime() {
        return maxOutstandingPartitionsPerRuntime;
    }

    /**
     * Returns the per-session queued plus running partition capacity.
     *
     * @return maximum outstanding session partition count
     */
    public int getMaxOutstandingPartitionsPerSession() {
        return maxOutstandingPartitionsPerSession;
    }

    /**
     * Returns the runtime-wide active worker ceiling.
     *
     * @return maximum concurrent runtime partitions
     */
    public int getMaxConcurrentPartitionsPerRuntime() {
        return maxConcurrentPartitionsPerRuntime;
    }

    /**
     * Returns the per-session active worker ceiling.
     *
     * @return maximum concurrent session partitions
     */
    public int getMaxConcurrentPartitionsPerSession() {
        return maxConcurrentPartitionsPerSession;
    }

    private static void requirePositive(final int value, final String label) {
        if (value < 1) {
            throw new IllegalArgumentException(label + " must be positive");
        }
    }
}
