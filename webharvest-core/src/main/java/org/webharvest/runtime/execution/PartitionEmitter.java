/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Synchronous output capability for one partition.
 *
 * <p>Emission is backpressured by the output handler: the call does not return
 * until the handler has processed the item. Implementations preserve the order
 * emitted by one partition. Ordering between different partitions is unspecified,
 * and no unbounded intermediate output queue is permitted.</p>
 *
 * @param <T> streamed output item type
 */
@FunctionalInterface
public interface PartitionEmitter<T> {

    /**
     * Emits one item and waits for the serialized output handler to process it.
     *
     * @param item output item to deliver
     * @throws Exception when the output handler fails or the emission is cancelled
     */
    void emit(final T item) throws Exception;
}
