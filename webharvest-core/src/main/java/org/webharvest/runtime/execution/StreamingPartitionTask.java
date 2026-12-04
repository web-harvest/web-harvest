/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Adapter callback for a partition that emits a synchronous, backpressured stream.
 *
 * @param <P> adapter-owned partition payload type
 * @param <T> streamed output item type
 * @param <R> per-partition summary result type
 */
@FunctionalInterface
public interface StreamingPartitionTask<P, T, R> {

    /**
     * Executes one partition and emits zero or more output items.
     *
     * @param partition immutable partition descriptor
     * @param context worker-scoped execution metadata and capabilities
     * @param output synchronous output emitter with handler-driven backpressure
     * @return partition summary result
     * @throws Exception when partition execution or output emission fails
     */
    R execute(final WorkPartition<P> partition, final PartitionContext context,
              final PartitionEmitter<T> output) throws Exception;
}
