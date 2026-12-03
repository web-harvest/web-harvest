/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.resource;

import org.webharvest.runtime.session.ExecutionOwner;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Host-side lifecycle controller for one execution's resource access facade.
 *
 * <p>The service retains this controller. Plugins receive only the narrower
 * {@link ExecutionResourceAccess} view and cannot declare owner quiescence.</p>
 */
public final class LedgerExecutionResourceCoordinator {

    private final LedgerExecutionResourceContext context;

    /**
     * Creates the host-side coordinator for one ledger and execution owner.
     *
     * @param ledger resource ledger used for registrations and cleanup
     * @param owner execution owner whose resources this coordinator controls
     * @throws NullPointerException if either argument is {@code null}
     * @throws IllegalArgumentException if the owner belongs to another runtime
     */
    public LedgerExecutionResourceCoordinator(ResourceLedger ledger, ExecutionOwner owner) {
        this.context = new LedgerExecutionResourceContext(
            Objects.requireNonNull(ledger, "Resource ledger cannot be null"),
            Objects.requireNonNull(owner, "Execution owner cannot be null"));
    }

    /**
     * Returns the plugin-facing capability without lifecycle authority.
     *
     * @return access facade bound to this execution owner
     */
    public ExecutionResourceAccess getAccess() {
        return context;
    }

    /**
     * Installs a host observer for initial and late resource-drain snapshots.
     *
     * @param listener observer receiving immutable report snapshots
     * @throws NullPointerException if {@code listener} is {@code null}
     */
    public void setDiagnosticListener(
            java.util.function.Consumer<List<LedgerExecutionResourceContext.DrainReport>> listener) {
        context.setDiagnosticListener(listener);
    }

    /**
     * Stops admission and requests best-effort abort without asserting quiescence.
     *
     * @throws RuntimeException if a resource abort callback fails
     * @throws Error if a fatal resource abort callback failure occurs
     */
    public void requestTermination() {
        context.requestTermination();
    }

    /**
     * Establishes owner quiescence after observed task exit and drains resources
     * using one shared budget. The budget is distributed across all registered resources,
     * rather than applied independently to each resource.
     *
     * @param budget non-negative total drain budget
     * @return immutable reports for the resources observed during the drain
     * @throws IllegalArgumentException if the budget is negative or cannot be represented in nanoseconds
     * @throws LedgerExecutionResourceContext.DrainInterruptedException if the drain is interrupted;
     *         the exception retains reports collected before interruption
     * @throws RuntimeException if a non-fatal cleanup failure prevents the drain from completing
     * @throws Error if a fatal cleanup failure occurs
     */
    public List<LedgerExecutionResourceContext.DrainReport> markOwnerQuiescentAndDrain(
        Duration budget) throws LedgerExecutionResourceContext.DrainInterruptedException {
        return context.markOwnerQuiescentAndDrain(budget);
    }
}
