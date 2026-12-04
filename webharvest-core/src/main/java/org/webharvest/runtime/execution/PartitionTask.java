/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Adapter callback executed for one admitted partition.
 *
 * @param <P> adapter-owned partition payload type
 * @param <R> per-partition result type
 */
@FunctionalInterface
public interface PartitionTask<P, R> {

    /**
     * Executes one partition.
     *
     * @param partition immutable partition descriptor
     * @param context worker-scoped execution metadata and capabilities
     * @return partition result
     * @throws Exception when the partition fails or is interrupted
     */
    R execute(final WorkPartition<P> partition, final PartitionContext context) throws Exception;
}
