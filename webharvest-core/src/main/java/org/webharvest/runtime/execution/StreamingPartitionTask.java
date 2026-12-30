/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Adapter callback that streams output synchronously through a {@link PartitionEmitter}.
 *
 * @param <P> adapter-owned partition payload type
 * @param <T> streamed output item type
 * @param <R> partition result type
 */
@FunctionalInterface
public interface StreamingPartitionTask<P, T, R> {

    /**
     * Executes one partition and emits zero or more output items in order.
     *
     * @param partition admitted partition descriptor
     * @param context worker-scoped execution metadata
     * @param emitter synchronous output sink for this partition
     * @return partition result when successful
     * @throws Exception when the partition or output handler fails
     */
    R execute(WorkPartition<P> partition, PartitionContext context, PartitionEmitter<T> emitter)
        throws Exception;
}