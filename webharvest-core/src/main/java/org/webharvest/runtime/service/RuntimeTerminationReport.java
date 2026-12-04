/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.SessionResourceDiagnostic;

/**
 * Immutable point-in-time view of service shutdown across execution, registration,
 * execution-resource and runtime-resource scopes.
 *
 * <p>The report is a best-effort immutable snapshot assembled from independently
 * synchronized lifecycle owners, not an atomic transaction across those owners.
 * Call {@link RuntimeTerminationTracked#getTerminationReport()} again to observe
 * late worker exits, resource-drain completions or close failures.</p>
 */
public final class RuntimeTerminationReport {

    private final String runtimeId;
    private final boolean shutdownRequested;
    private final int pendingSubmissionCount;
    private final int activeTaskCount;
    private final boolean executorTerminated;
    private final boolean timeoutSchedulerTerminated;
    private final boolean resourceAbortExecutorTerminated;
    private final int registeredSessionCount;
    private final boolean executionAdmissionClosed;
    private final int retainedExecutionResourceCount;
    private final boolean executionRetirementPending;
    private final boolean executionResourcesRetired;
    private final boolean executionRetirementFailed;
    private final boolean runtimeRegistrationCloseRequested;
    private final int remainingRuntimeSubscriberRegistrations;
    private final int remainingScrapingAwareRegistrations;
    private final String runtimeRegistrationFailureType;
    private final boolean runtimeResourceRetirementComplete;
    private final List<RuntimeResourceManager.CloseFailureDiagnostic> runtimeResourceFailures;
    private final List<SessionSnapshot> sessions;
    private final boolean complete;
    private final boolean successful;

    RuntimeTerminationReport(String runtimeId, boolean shutdownRequested,
                             int pendingSubmissionCount, int activeTaskCount, boolean executorTerminated,
                             boolean timeoutSchedulerTerminated, boolean resourceAbortExecutorTerminated,
                             int registeredSessionCount, boolean executionAdmissionClosed,
                             int retainedExecutionResourceCount, boolean executionRetirementPending,
                             boolean executionResourcesRetired, boolean executionRetirementFailed,
                             boolean runtimeRegistrationCloseRequested,
                             int remainingRuntimeSubscriberRegistrations,
                             int remainingScrapingAwareRegistrations,
                             String runtimeRegistrationFailureType,
                             boolean runtimeResourceRetirementComplete,
                             List<RuntimeResourceManager.CloseFailureDiagnostic> runtimeResourceFailures,
                             List<SessionSnapshot> sessions, boolean complete, boolean successful) {
        this.runtimeId = runtimeId;
        this.shutdownRequested = shutdownRequested;
        this.pendingSubmissionCount = pendingSubmissionCount;
        this.activeTaskCount = activeTaskCount;
        this.executorTerminated = executorTerminated;
        this.timeoutSchedulerTerminated = timeoutSchedulerTerminated;
        this.resourceAbortExecutorTerminated = resourceAbortExecutorTerminated;
        this.registeredSessionCount = registeredSessionCount;
        this.executionAdmissionClosed = executionAdmissionClosed;
        this.retainedExecutionResourceCount = retainedExecutionResourceCount;
        this.executionRetirementPending = executionRetirementPending;
        this.executionResourcesRetired = executionResourcesRetired;
        this.executionRetirementFailed = executionRetirementFailed;
        this.runtimeRegistrationCloseRequested = runtimeRegistrationCloseRequested;
        this.remainingRuntimeSubscriberRegistrations = remainingRuntimeSubscriberRegistrations;
        this.remainingScrapingAwareRegistrations = remainingScrapingAwareRegistrations;
        this.runtimeRegistrationFailureType = runtimeRegistrationFailureType;
        this.runtimeResourceRetirementComplete = runtimeResourceRetirementComplete;
        this.runtimeResourceFailures = Collections.unmodifiableList(
            new ArrayList<>(runtimeResourceFailures));
        this.sessions = Collections.unmodifiableList(new ArrayList<>(sessions));
        this.complete = complete;
        this.successful = successful;
    }

    /**
     * Returns the identifier of the runtime represented by this report.
     *
     * @return runtime identifier
     */
    public String getRuntimeId() {
        return runtimeId;
    }

    /**
     * Reports whether shutdown has been requested; this does not imply that shutdown is complete.
     *
     * @return {@code true} after shutdown admission has been requested
     */
    public boolean isShutdownRequested() {
        return shutdownRequested;
    }

    /**
     * Returns the number of submissions still pending admission or dispatch settlement.
     *
     * @return pending submission count at snapshot time
     */
    public int getPendingSubmissionCount() {
        return pendingSubmissionCount;
    }

    /**
     * Returns the number of execution tasks still retained by the service.
     *
     * @return service-tracked task count at snapshot time
     */
    public int getActiveTaskCount() {
        return activeTaskCount;
    }

    /**
     * Reports whether the service's execution executor has terminated.
     *
     * @return {@code true} when the execution executor has terminated
     */
    public boolean isExecutorTerminated() {
        return executorTerminated;
    }

    /**
     * Reports whether the service-owned timeout and escalation scheduler has terminated.
     *
     * @return {@code true} when the timeout scheduler has terminated
     */
    public boolean isTimeoutSchedulerTerminated() {
        return timeoutSchedulerTerminated;
    }

    /**
     * Reports whether the service-owned resource-abort dispatcher has terminated.
     *
     * @return {@code true} when the resource-abort dispatcher has terminated
     */
    public boolean isResourceAbortExecutorTerminated() {
        return resourceAbortExecutorTerminated;
    }

    /**
     * Returns the number of sessions present in the registry when this report was assembled.
     *
     * @return registered session count at snapshot time
     */
    public int getRegisteredSessionCount() {
        return registeredSessionCount;
    }

    /**
     * Reports whether admission of new execution-scoped resource registrations is closed.
     *
     * @return {@code true} when execution-resource admission is closed
     */
    public boolean isExecutionAdmissionClosed() {
        return executionAdmissionClosed;
    }

    /**
     * Returns the number of execution-scoped resource registrations still retained by the resource ledger.
     *
     * @return retained execution-resource registration count
     */
    public int getRetainedExecutionResourceCount() {
        return retainedExecutionResourceCount;
    }

    /**
     * Reports whether execution-resource retirement has not yet reached a terminal outcome.
     *
     * @return {@code true} while the retirement result is incomplete
     */
    public boolean isExecutionRetirementPending() {
        return executionRetirementPending;
    }

    /**
     * Reports whether execution-resource retirement completed successfully.
     *
     * @return {@code true} only when the retirement result completed with success
     */
    public boolean isExecutionResourcesRetired() {
        return executionResourcesRetired;
    }

    /**
     * Reports whether execution-resource retirement reached a failed terminal outcome.
     *
     * @return {@code true} when the retirement result completed unsuccessfully
     */
    public boolean isExecutionRetirementFailed() {
        return executionRetirementFailed;
    }

    /**
     * Reports whether runtime registration shutdown has been requested from the registration coordinator.
     *
     * @return {@code true} after registration close has been requested
     */
    public boolean isRuntimeRegistrationCloseRequested() {
        return runtimeRegistrationCloseRequested;
    }

    /**
     * Returns the number of runtime event-subscriber registrations that remain.
     *
     * @return remaining subscriber registration count
     */
    public int getRemainingRuntimeSubscriberRegistrations() {
        return remainingRuntimeSubscriberRegistrations;
    }

    /**
     * Returns the number of scraping-aware registrations that remain.
     *
     * @return remaining scraping-aware registration count
     */
    public int getRemainingScrapingAwareRegistrations() {
        return remainingScrapingAwareRegistrations;
    }

    /**
     * Returns the class name of the runtime registration close failure, when one was recorded.
     *
     * @return fully qualified failure class name, or {@code null} when no failure was recorded
     */
    public String getRuntimeRegistrationFailureType() {
        return runtimeRegistrationFailureType;
    }

    /**
     * Reports whether runtime-scoped resource retirement reached a terminal outcome.
     *
     * @return {@code true} when the runtime resource close result is complete
     */
    public boolean isRuntimeResourceRetirementComplete() {
        return runtimeResourceRetirementComplete;
    }

    /**
     * Returns diagnostics for runtime-scoped provider resources that failed to close.
     *
     * @return immutable list of close-failure diagnostics
     */
    public List<RuntimeResourceManager.CloseFailureDiagnostic> getRuntimeResourceFailures() {
        return runtimeResourceFailures;
    }

    /**
     * Returns the session-level snapshots captured while this report was assembled.
     *
     * @return immutable list of session snapshots
     */
    public List<SessionSnapshot> getSessions() {
        return sessions;
    }

    /**
     * Reports whether every shutdown stage reached a terminal outcome, whether successful or failed.
     *
     * @return {@code true} when all shutdown stages are terminal
     */
    public boolean isComplete() {
        return complete;
    }

    /**
     * Reports whether shutdown completed and every retirement stage succeeded.
     *
     * @return {@code true} only when shutdown is complete and no retirement or registration failure remains
     */
    public boolean isSuccessful() {
        return successful;
    }

    /**
     * Immutable session-level execution and resource-drain snapshot captured by a
     * {@link RuntimeTerminationReport}.
     */
    public static final class SessionSnapshot {
        private final String sessionId;
        private final String status;
        private final boolean executionTracked;
        private final ExecutionOwner executionOwner;
        private final String executionState;
        private final String terminationDisposition;
        private final boolean workerExited;
        private final boolean resourceDrainTracked;
        private final boolean resourceDrainComplete;
        private final List<SessionResourceDiagnostic> resourceDiagnostics;

        SessionSnapshot(String sessionId, String status, boolean executionTracked,
                        ExecutionOwner executionOwner, String executionState,
                        String terminationDisposition, boolean workerExited,
                        boolean resourceDrainTracked, boolean resourceDrainComplete,
                        List<SessionResourceDiagnostic> resourceDiagnostics) {
            this.sessionId = sessionId;
            this.status = status;
            this.executionTracked = executionTracked;
            this.executionOwner = executionOwner;
            this.executionState = executionState;
            this.terminationDisposition = terminationDisposition;
            this.workerExited = workerExited;
            this.resourceDrainTracked = resourceDrainTracked;
            this.resourceDrainComplete = resourceDrainComplete;
            this.resourceDiagnostics = Collections.unmodifiableList(
                new ArrayList<>(resourceDiagnostics));
        }

        /**
         * Returns the identifier of the session represented by this snapshot.
         *
         * @return session identifier
         */
        public String getSessionId() {
            return sessionId;
        }

        /**
         * Returns the session status name captured when the report was assembled.
         *
         * @return session status name
         */
        public String getStatus() {
            return status;
        }

        /**
         * Reports whether the session was backed by an execution-tracked session implementation.
         *
         * @return {@code true} when execution lifecycle details are available
         */
        public boolean isExecutionTracked() {
            return executionTracked;
        }

        /**
         * Returns the owner assigned to the session execution, when execution tracking is available.
         *
         * @return execution owner, or {@code null} when execution is not tracked
         */
        public ExecutionOwner getExecutionOwner() {
            return executionOwner;
        }

        /**
         * Returns the execution state name captured for the session.
         *
         * @return execution state name, or {@code null} when execution is not tracked
         */
        public String getExecutionState() {
            return executionState;
        }

        /**
         * Returns the termination disposition name captured for the session.
         *
         * @return termination disposition name, or {@code null} when execution is not tracked
         */
        public String getTerminationDisposition() {
            return terminationDisposition;
        }

        /**
         * Reports whether the tracked execution worker reached the {@code EXITED} state.
         *
         * @return {@code true} when the execution state is {@code EXITED}
         */
        public boolean isWorkerExited() {
            return workerExited;
        }

        /**
         * Reports whether the session exposes resource-drain lifecycle tracking.
         *
         * @return {@code true} when resource-drain tracking is available
         */
        public boolean isResourceDrainTracked() {
            return resourceDrainTracked;
        }

        /**
         * Reports whether the session's tracked resource drain has completed.
         *
         * @return {@code true} when the tracked resource drain is complete
         */
        public boolean isResourceDrainComplete() {
            return resourceDrainComplete;
        }

        /**
         * Returns resource diagnostics captured for the session execution.
         *
         * @return immutable list of resource diagnostics; empty when execution is not tracked
         */
        public List<SessionResourceDiagnostic> getResourceDiagnostics() {
            return resourceDiagnostics;
        }
    }
}
