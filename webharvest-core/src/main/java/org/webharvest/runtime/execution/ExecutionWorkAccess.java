/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import org.webharvest.runtime.session.ExecutionOwner;

/**
 * Optional capability for submitting finite partitioned work within one
 * service-managed execution. It does not expose an executor, thread factory or
 * direct worker lifecycle controls.
 *
 * <p>Implementations must reserve the complete plan atomically against
 * {@link WorkAdmissionLimits} before scheduling any partition. A rejected plan
 * starts no partition. Admission accounting includes queued and running work
 * and is scoped to both the runtime and the owning session.</p>
 */
public interface ExecutionWorkAccess {

    /**
     * Returns the immutable session owner to which all submitted child work belongs.
     *
     * @return canonical execution owner
     */
    ExecutionOwner getOwner();

    /**
     * Atomically admits the complete finite plan or rejects it before any partition starts.
     *
     * <p>After admission, the scheduler may start partitions incrementally within
     * the effective concurrency limit. FAIL_FAST stops starting not-yet-started
     * partitions after the first failure; those partitions are reported as
     * NOT_STARTED. It does not mean partially admitting a plan.</p>
     *
     * @param <P> immutable adapter-owned partition payload type
     * @param <R> per-partition result type
     * @param plan finite immutable work plan
     * @param policy caller-requested concurrency and failure behavior
     * @param task adapter callback invoked for each admitted partition
     * @return handle for cancellation, effective concurrency and terminal result
     * @throws WorkAdmissionException when runtime, session or plan admission limits are reached
     * @throws NullPointerException when plan, policy or task is {@code null}
     */
    <P, R> WorkExecution<R> submit(
        final WorkPlan<P> plan,
        final WorkExecutionPolicy policy,
        final PartitionTask<P, R> task);

    /**
     * Atomically admits a finite streaming plan or rejects it before any partition starts.
     *
     * <p>Output callbacks are serialized and execute on the producing worker. A slow
     * callback provides synchronous backpressure; no unbounded intermediate result
     * queue is permitted. Each partition's emission order is preserved, while order
     * between partitions follows worker completion and is unspecified. If the handler
     * throws, that exception fails the emitting partition and is reflected in its
     * terminal outcome.</p>
     *
     * @param <P> immutable adapter-owned partition payload type
     * @param <T> streamed output item type
     * @param <R> per-partition summary result type
     * @param plan finite immutable work plan
     * @param policy caller-requested concurrency and failure behavior
     * @param task adapter callback that emits output synchronously
     * @param outputHandler serialized consumer of emitted items
     * @return handle for cancellation, effective concurrency and terminal result
     * @throws WorkAdmissionException when runtime, session or plan admission limits are reached
     * @throws NullPointerException when any argument is {@code null}
     */
    <P, T, R> WorkExecution<R> submitStreaming(
        final WorkPlan<P> plan,
        final WorkExecutionPolicy policy,
        final StreamingPartitionTask<P, T, R> task,
        final PartitionOutputHandler<T> outputHandler);
}
