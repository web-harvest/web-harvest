/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Adapter callback executed for one admitted partition.
 *
 * @param <P> adapter-owned partition payload type
 * @param <R> partition result type
 */
@FunctionalInterface
public interface PartitionTask<P, R> {

    /**
     * Executes one partition with worker-scoped metadata and resource access.
     *
     * @param partition admitted partition descriptor
     * @param context worker-scoped execution metadata
     * @return partition result when successful
     * @throws Exception when the partition fails
     */
    R execute(WorkPartition<P> partition, PartitionContext context) throws Exception;
}