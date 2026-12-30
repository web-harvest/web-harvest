/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.concurrent.CompletionStage;

/**
 * Handle for an admitted plan; cancellation request is distinct from worker exit.
 *
 * @param <R> per-partition result type aggregated into {@link WorkResult}
 */
public interface WorkExecution<R> {

    /**
     * Requests cancellation of this plan.
     *
     * @return {@code true} if this call initiated cancellation; {@code false} when already
     *         terminal or cancelling
     */
    boolean requestCancellation();

    /**
     * Returns the admitted concurrency ceiling after runtime and session limits are applied.
     *
     * <p>The number of workers actively running may be lower at any moment.</p>
     *
     * @return effective maximum concurrent partitions for this admission
     */
    int getEffectiveMaxConcurrentPartitions();

    /**
     * Returns a stage that completes after every admitted worker has exited or work queued
     * for a not-yet-started partition has been positively removed.
     *
     * <p>Completion does not mean every resource close succeeded.</p>
     *
     * @return completion stage for the immutable aggregate {@link WorkResult}
     */
    CompletionStage<WorkResult<R>> completion();
}