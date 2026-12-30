/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Processes streamed output from one admitted plan.
 *
 * <p>Callbacks are serialized per plan and execute on the producing worker. A slow handler
 * provides synchronous backpressure. The handler must not block waiting for
 * {@link WorkExecution#completion()} of the same plan.</p>
 *
 * @param <T> streamed output item type
 */
@FunctionalInterface
public interface PartitionOutputHandler<T> {

    /**
     * Handles one output item from a partition worker.
     *
     * @param partitionId stable identifier of the emitting partition
     * @param item output item in per-partition emission order
     * @throws Exception when the consumer fails and the emitting partition should fail
     */
    void onOutput(String partitionId, T item) throws Exception;
}