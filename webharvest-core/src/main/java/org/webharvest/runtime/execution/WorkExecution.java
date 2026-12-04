/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.concurrent.CompletionStage;

/**
 * Handle for an admitted plan. A cancellation request is distinct from physical
 * worker exit and from resource cleanup.
 */
public interface WorkExecution<R> {

    /**
     * Requests cancellation of this plan.
     *
     * @return {@code true} when this call initiated cancellation; {@code false}
     *         when already terminal or cancellation is already in progress
     */
    boolean requestCancellation();

    /**
     * Returns the admitted concurrency ceiling after runtime and session limits are applied.
     *
     * @return effective maximum concurrent partition count; active workers may be fewer
     */
    int getEffectiveMaxConcurrentPartitions();

    /**
     * Returns the terminal result stage.
     *
     * <p>The stage completes only after every admitted worker has physically exited
     * and every queued partition has either started or been positively removed before
     * start. Partition-scoped worker leases are released only after worker exit.
     * Completion does not imply that owner/session resource close succeeded.</p>
     *
     * @return stage completed with exactly one terminal outcome per plan partition
     */
    CompletionStage<WorkResult<R>> completion();
}
