/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ImmutableExecutionInputs;

/**
 * Worker-scoped immutable execution metadata and cancellation/resource capabilities.
 *
 * <p>Implementations must not expose or share the parent mutable variable context.
 * {@link #getInputs()} supplies explicit scalar inputs captured at partition start.</p>
 */
public interface PartitionContext {

    /**
     * Returns the stable plan identifier.
     *
     * @return plan identifier
     */
    String getPlanId();

    /**
     * Returns the stable partition identifier, distinct from the session owner.
     *
     * @return partition identifier
     */
    String getPartitionId();

    /**
     * Returns the canonical session owner shared by all partitions of this plan.
     *
     * @return immutable execution owner
     */
    ExecutionOwner getOwner();

    /**
     * Returns the owner-bound resource facade shared by partitions of this execution.
     *
     * <p>Concurrent partitions may call this facade concurrently; implementations used
     * for partition execution must support concurrent calls. Adapters must use unique
     * resource IDs. Use operation resources for partition-local lifetimes. Session
     * resources are owner-scoped and may be shared across partitions; an individual
     * partition must not treat them as partition-local or close them on its own exit.</p>
     *
     * @return owner-bound resource access facade
     */
    ExecutionResourceAccess getResourceAccess();

    /**
     * Returns immutable scalar inputs for this partition worker.
     *
     * @return non-null input snapshot; may be empty when no explicit inputs were captured
     */
    ImmutableExecutionInputs getInputs();

    /**
     * Returns whether cancellation or fail-fast termination has been requested.
     *
     * @return {@code true} when cooperative cancellation should be observed
     */
    boolean isCancellationRequested();

    /**
     * Checks cooperative cancellation.
     *
     * @throws InterruptedException when cancellation has been requested or the worker interrupted
     */
    void throwIfCancellationRequested() throws InterruptedException;
}