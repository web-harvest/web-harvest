/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/**
 * Scheduling behavior after a partition fails. This policy applies only after
 * the complete plan has been admitted atomically.
 */
public enum WorkFailurePolicy {

    /**
     * Stop starting not-yet-started partitions after the first failure and report
     * them as {@link PartitionOutcome.Status#NOT_STARTED}. Already-running
     * partitions receive cooperative cancellation; their leases remain held
     * until physical worker exit.
     */
    FAIL_FAST,

    /**
     * Continue scheduling admitted partitions after an individual partition fails.
     * The final result records every partition outcome, including partial success.
     */
    CONTINUE
}
