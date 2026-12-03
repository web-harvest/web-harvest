/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.resource;

import org.webharvest.runtime.session.ExecutionOwner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Owner-bound facade over the runtime's single ResourceLedger.
 *
 * <p>The facade admits registrations only while the execution is open. The
 * service coordinator alone can request session termination and establish
 * session quiescence. Operation handles may establish quiescence only for
 * their own operation-scoped registration.</p>
 */
public final class LedgerExecutionResourceContext implements ExecutionResourceAccess {

    private final ResourceLedger ledger;
    private final ExecutionOwner owner;
    private final Object gate = new Object();
    private final List<Handle> registrations = new ArrayList<>();
    private volatile Consumer<List<DrainReport>> diagnosticListener;
    private Lifecycle lifecycle = Lifecycle.OPEN;

    private enum Lifecycle {
        OPEN,
        CLOSE_REQUESTED,
        QUIESCENT
    }

    LedgerExecutionResourceContext(ResourceLedger ledger, ExecutionOwner owner) {
        this.ledger = Objects.requireNonNull(ledger, "Resource ledger cannot be null");
        this.owner = Objects.requireNonNull(owner, "Execution owner cannot be null");
        if (!ledger.getRuntimeId().equals(owner.getRuntimeId())) {
            throw new IllegalArgumentException("Execution owner belongs to another runtime");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ExecutionOwner getOwner() {
        return owner;
    }

    /**
     * Installs a host observer for immutable resource-drain snapshots. The
     * observer is called again when a late lease/abort/close completion changes
     * the resource state, not only when the initial bounded drain returns.
     *
     * @param listener host observer; receives immutable snapshots and must not be {@code null}
     * @throws NullPointerException if {@code listener} is {@code null}
     */
    public void setDiagnosticListener(Consumer<List<DrainReport>> listener) {
        diagnosticListener = Objects.requireNonNull(listener, "Diagnostic listener cannot be null");
        publishDiagnostics();
    }

    private void publishDiagnostics() {
        Consumer<List<DrainReport>> listener = diagnosticListener;
        if (listener == null) {
            return;
        }
        List<Handle> snapshot;
        synchronized (gate) {
            snapshot = new ArrayList<>(registrations);
        }
        List<DrainReport> reports = new ArrayList<>(snapshot.size());
        for (Handle handle : snapshot) {
            reports.add(handle.snapshot());
        }
        try {
            listener.accept(Collections.unmodifiableList(reports));
        } catch (RuntimeException observerFailure) {
            // Diagnostics must never interfere with lease release or provider cleanup.
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Registration is admitted only while this facade is still open for
     * new resources.</p>
     */
    @Override
    public ResourceHandle registerSessionResource(String resourceId,
                                                  AbortAction abortAction,
                                                  CloseAction closeAction) {
        return register(resourceId, ResourceLedger.Scope.SESSION, abortAction, closeAction);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Registration is admitted only while this facade is still open for
     * new resources.</p>
     */
    @Override
    public OperationResource registerOperationResource(String resourceId,
                                                        AbortAction abortAction,
                                                        CloseAction closeAction) {
        return (OperationHandle) register(resourceId, ResourceLedger.Scope.OPERATION,
            abortAction, closeAction);
    }

    private Handle register(String resourceId, ResourceLedger.Scope scope,
                            AbortAction abortAction, CloseAction closeAction) {
        synchronized (gate) {
            if (lifecycle != Lifecycle.OPEN) {
                throw new IllegalStateException("Execution no longer admits resource registration");
            }
            ResourceLedger.Registration registration = ledger.registerOwned(
                resourceId, scope, owner,
                abortAction == null ? null : abortAction::abort,
                closeAction == null ? null : closeAction::close);
            Handle handle = scope == ResourceLedger.Scope.OPERATION
                ? new OperationHandle(registration) : new Handle(registration);
            registrations.add(handle);
            return handle;
        }
    }

    /**
     * Host-coordinator operation. Stops registration and lease admission,
     * requests best-effort abort, and marks unresolved resources quarantined.
     * It does not declare the execution quiescent.
     */
    void requestTermination() {
        List<Handle> snapshot;
        synchronized (gate) {
            if (lifecycle != Lifecycle.OPEN) {
                return;
            }
            lifecycle = Lifecycle.CLOSE_REQUESTED;
            snapshot = new ArrayList<>(registrations);
        }
        Throwable firstFailure = null;
        for (Handle handle : snapshot) {
            try {
                handle.requestTermination();
            } catch (RuntimeException | Error failure) {
                if (firstFailure == null) {
                    firstFailure = failure;
                } else if (firstFailure != failure) {
                    if (failure instanceof Error && !(firstFailure instanceof Error)) {
                        failure.addSuppressed(firstFailure);
                        firstFailure = failure;
                    } else {
                        firstFailure.addSuppressed(failure);
                    }
                }
            }
        }
        publishDiagnostics();
        if (firstFailure instanceof Error) {
            throw (Error) firstFailure;
        }
        if (firstFailure instanceof RuntimeException) {
            throw (RuntimeException) firstFailure;
        }
    }

    /**
     * Host-coordinator operation. Call only after #354 has observed the task
     * exit (or confirmed removal before start). All registrations are marked
     * quiescent before a single shared drain budget is distributed.
     */
    List<DrainReport> markOwnerQuiescentAndDrain(Duration budget) throws DrainInterruptedException {
        Objects.requireNonNull(budget, "Drain budget cannot be null");
        if (budget.isNegative()) {
            throw new IllegalArgumentException("Drain budget cannot be negative");
        }
        // Validate and normalize the complete budget before changing lifecycle
        // state. Duration.toNanos() can overflow; a rejected budget must leave
        // the facade OPEN so a later valid drain can establish quiescence.
        final long budgetNanos;
        try {
            budgetNanos = budget.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Drain budget is too large", overflow);
        }

        final List<Handle> snapshot;
        synchronized (gate) {
            lifecycle = Lifecycle.QUIESCENT;
            snapshot = new ArrayList<>(registrations);
        }

        // Establish the ownership boundary for every registration before any
        // potentially blocking drain begins.
        for (Handle handle : snapshot) {
            handle.markOwnerQuiescent();
        }

        final long started = System.nanoTime();
        List<DrainReport> reports = new ArrayList<>();
        InterruptedException interruption = null;
        Throwable fatalFailure = null;
        for (Handle handle : snapshot) {
            long remaining = interruption == null
                ? Math.max(0L, budgetNanos - (System.nanoTime() - started)) : 0L;
            try {
                reports.add(handle.drain(Duration.ofNanos(remaining)));
            } catch (InterruptedException failure) {
                // Normalize this registration to a terminal diagnostic state
                // (CLOSED or QUARANTINED) before continuing with later handles.
                if (interruption == null) {
                    interruption = failure;
                } else {
                    interruption.addSuppressed(failure);
                }
                try {
                    reports.add(handle.drain(Duration.ZERO));
                } catch (Throwable retryFailure) {
                    if (fatalFailure == null) {
                        fatalFailure = retryFailure;
                    } else if (fatalFailure != retryFailure) {
                        fatalFailure.addSuppressed(retryFailure);
                    }
                }
            } catch (Throwable failure) {
                if (fatalFailure == null) {
                    fatalFailure = failure;
                } else if (fatalFailure != failure) {
                    fatalFailure.addSuppressed(failure);
                }
            }
        }

        if (fatalFailure != null) {
            if (interruption != null) {
                if (fatalFailure != interruption) {
                    fatalFailure.addSuppressed(interruption);
                }
                // A fatal cleanup failure takes precedence, but it must not
                // consume the caller's interruption signal.
                Thread.currentThread().interrupt();
            }
            if (fatalFailure instanceof Error) {
                throw (Error) fatalFailure;
            }
            if (fatalFailure instanceof RuntimeException) {
                throw (RuntimeException) fatalFailure;
            }
            throw new IllegalStateException("Resource drain failed", fatalFailure);
        }
        publishDiagnostics();
        if (interruption != null) {
            throw new DrainInterruptedException(interruption, reports);
        }
        return Collections.unmodifiableList(reports);
    }

    /**
     * Interruption outcome that preserves every per-resource report collected
     * during the drain attempt. Callers can expose partial cleanup diagnostics
     * without confusing interruption with a successful or empty drain.
     */
    public static final class DrainInterruptedException extends InterruptedException {
        private final List<DrainReport> reports;

        private DrainInterruptedException(InterruptedException cause, List<DrainReport> reports) {
            super(cause.getMessage());
            initCause(cause);
            this.reports = Collections.unmodifiableList(new ArrayList<>(reports));
        }

        /**
         * Returns the immutable per-resource reports collected before interruption.
         *
         * @return immutable snapshot of partial drain results
         */
        public List<DrainReport> getReports() {
            return reports;
        }
    }

    private void retryDrain(Handle handle) {
        Lifecycle current;
        synchronized (gate) {
            current = lifecycle;
        }
        if (current == Lifecycle.QUIESCENT || handle instanceof OperationHandle
            && ((OperationHandle) handle).isOperationComplete()) {
            try {
                handle.drain(Duration.ZERO);
            } catch (InterruptedException impossible) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Immutable snapshot of one resource's state and cleanup outcomes at drain time.
     *
     * <p>The outstanding-lease collection is copied and exposed as an unmodifiable list.
     * Failure values are the original throwable instances reported by the ledger.</p>
     */
    public static final class DrainReport {
        private final String resourceId;
        private final ResourceState state;
        private final int activeLeases;
        private final ResourceLedger.AbortState abortState;
        private final Throwable abortFailure;
        private final Throwable closeFailure;
        private final List<ResourceLedger.OutstandingLease> outstandingLeases;

        private DrainReport(String resourceId, ResourceState state, int activeLeases,
                            ResourceLedger.AbortState abortState,
                            Throwable abortFailure, Throwable closeFailure,
                            List<ResourceLedger.OutstandingLease> outstandingLeases) {
            this.resourceId = resourceId;
            this.state = state;
            this.activeLeases = activeLeases;
            this.abortState = abortState;
            this.abortFailure = abortFailure;
            this.closeFailure = closeFailure;
            this.outstandingLeases = Collections.unmodifiableList(new ArrayList<>(outstandingLeases));
        }

        /**
         * Returns the resource identifier.
         *
         * @return resource identifier
         */
        public String getResourceId() { return resourceId; }
        /**
         * Returns the resource state captured in this report.
         *
         * @return captured resource state
         */
        public ResourceState getState() { return state; }
        /**
         * Returns the number of active leases at snapshot time.
         *
         * @return active lease count
         */
        public int getActiveLeases() { return activeLeases; }
        /**
         * Returns the abort-action state captured in this report.
         *
         * @return captured abort state
         */
        public ResourceLedger.AbortState getAbortState() { return abortState; }
        /**
         * Returns the abort-action failure, if one was recorded.
         *
         * @return abort failure, or {@code null} when no abort failure was recorded
         */
        public Throwable getAbortFailure() { return abortFailure; }
        /**
         * Returns the close-action failure, if one was recorded.
         *
         * @return close failure, or {@code null} when no close failure was recorded
         */
        public Throwable getCloseFailure() { return closeFailure; }
        /**
         * Returns the immutable snapshot of outstanding leases.
         *
         * @return unmodifiable outstanding-lease snapshot
         */
        public List<ResourceLedger.OutstandingLease> getOutstandingLeases() { return outstandingLeases; }
    }

    private class Handle implements ResourceHandle {
        protected final ResourceLedger.Registration registration;

        private Handle(ResourceLedger.Registration registration) {
            this.registration = registration;
            // Abort completion is the missing continuation when the owner and all
            // leases became quiescent while the provider callback was still running.
            registration.setAbortCompletionListener(() -> {
                retryDrain(this);
                publishDiagnostics();
            });
            registration.setCloseCompletionListener(() -> {
                if (registration.getState() == ResourceLedger.State.CLOSED) {
                    registration.close();
                }
                publishDiagnostics();
            });
        }

        @Override
        public String getResourceId() {
            return registration.getResourceId();
        }

        @Override
        public Lease acquire() {
            synchronized (gate) {
                if (lifecycle != Lifecycle.OPEN) {
                    throw new IllegalStateException("Execution no longer admits resource leases");
                }
                return new LeaseHandle(this, registration.acquire(owner));
            }
        }

        @Override
        public ResourceState getState() {
            return ResourceState.valueOf(registration.getState().name());
        }

        @Override
        public int getActiveLeaseCount() {
            return registration.getActiveLeaseCount();
        }

        @Override
        public Throwable getAbortFailure() {
            return registration.getAbortFailure();
        }

        @Override
        public Throwable getCloseFailure() {
            return registration.getCloseFailure();
        }

        @Override
        public boolean isRetired() {
            return registration.isRetired();
        }

        private void requestTermination() {
            registration.requestClose();
            registration.abort();
            try {
                drain(Duration.ZERO);
            } catch (InterruptedException impossible) {
                Thread.currentThread().interrupt();
            }
        }

        private void markOwnerQuiescent() {
            if (registration.getScope() != ResourceLedger.Scope.GENERATION) {
                registration.requestClose();
                registration.markOwnerQuiescent();
            }
        }

        protected final DrainReport drain(Duration budget) throws InterruptedException {
            ResourceLedger.DrainResult result = registration.drainAndClose(budget);
            if (result.isClosed()) {
                registration.close();
            }
            DrainReport report = toReport(result);
            publishDiagnostics();
            return report;
        }

        private DrainReport snapshot() {
            return toReport(registration.snapshot());
        }

        private DrainReport toReport(ResourceLedger.DrainResult result) {
            ResourceState reportState = result.getState() == ResourceLedger.State.CLOSE_FAILED
                && result.getCloseFailure() instanceof Error
                ? ResourceState.DRAIN_FAILED : ResourceState.valueOf(result.getState().name());
            return new DrainReport(getResourceId(), reportState,
                result.getActiveLeases(), result.getAbortState(),
                result.getAbortFailure(), result.getCloseFailure(), result.getOutstandingLeases());
        }

        private void leaseReleased() {
            retryDrain(this);
            publishDiagnostics();
        }
    }

    private final class OperationHandle extends Handle implements OperationResource {
        private final AtomicBoolean operationComplete = new AtomicBoolean();

        private OperationHandle(ResourceLedger.Registration registration) {
            super(registration);
        }

        @Override
        public void close() {
            if (!operationComplete.compareAndSet(false, true)) {
                return;
            }
            registration.requestClose();
            registration.markOwnerQuiescent();
            try {
                drain(Duration.ZERO);
            } catch (InterruptedException impossible) {
                Thread.currentThread().interrupt();
            }
        }

        private boolean isOperationComplete() {
            return operationComplete.get();
        }
    }

    private final class LeaseHandle implements Lease {
        private final Handle handle;
        private final ResourceLedger.Lease lease;
        private final AtomicBoolean released = new AtomicBoolean();

        private LeaseHandle(Handle handle, ResourceLedger.Lease lease) {
            this.handle = handle;
            this.lease = lease;
        }

        @Override
        public void close() {
            if (released.compareAndSet(false, true)) {
                lease.close();
                handle.leaseReleased();
            }
        }
    }
}
