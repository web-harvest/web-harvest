/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Receives streamed partition output. Runtime callbacks are serialized and
 * execute on the producing worker, providing synchronous backpressure.
 *
 * @param <T> streamed output item type
 */
@FunctionalInterface
public interface PartitionOutputHandler<T> {

    /**
     * Handles one output item from a partition.
     *
     * @param partitionId stable identifier of the emitting partition
     * @param item emitted output item
     * @throws Exception when the output handler cannot process the item
     */
    void onOutput(final String partitionId, final T item) throws Exception;
}
