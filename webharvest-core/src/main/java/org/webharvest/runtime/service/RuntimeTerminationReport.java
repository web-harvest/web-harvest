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

    public String getRuntimeId() {
        return runtimeId;
    }

    public boolean isShutdownRequested() {
        return shutdownRequested;
    }

    public int getPendingSubmissionCount() {
        return pendingSubmissionCount;
    }

    public int getActiveTaskCount() {
        return activeTaskCount;
    }

    public boolean isExecutorTerminated() {
        return executorTerminated;
    }

    /** True when the service-owned timeout and escalation scheduler has terminated. */
    public boolean isTimeoutSchedulerTerminated() {
        return timeoutSchedulerTerminated;
    }

    /** True when the service-owned resource-abort dispatcher has terminated. */
    public boolean isResourceAbortExecutorTerminated() {
        return resourceAbortExecutorTerminated;
    }

    public int getRegisteredSessionCount() {
        return registeredSessionCount;
    }

    public boolean isExecutionAdmissionClosed() {
        return executionAdmissionClosed;
    }

    public int getRetainedExecutionResourceCount() {
        return retainedExecutionResourceCount;
    }

    public boolean isExecutionRetirementPending() {
        return executionRetirementPending;
    }

    public boolean isExecutionResourcesRetired() {
        return executionResourcesRetired;
    }

    public boolean isExecutionRetirementFailed() {
        return executionRetirementFailed;
    }

    public boolean isRuntimeRegistrationCloseRequested() {
        return runtimeRegistrationCloseRequested;
    }

    public int getRemainingRuntimeSubscriberRegistrations() {
        return remainingRuntimeSubscriberRegistrations;
    }

    public int getRemainingScrapingAwareRegistrations() {
        return remainingScrapingAwareRegistrations;
    }

    public String getRuntimeRegistrationFailureType() {
        return runtimeRegistrationFailureType;
    }

    public boolean isRuntimeResourceRetirementComplete() {
        return runtimeResourceRetirementComplete;
    }

    public List<RuntimeResourceManager.CloseFailureDiagnostic> getRuntimeResourceFailures() {
        return runtimeResourceFailures;
    }

    public List<SessionSnapshot> getSessions() {
        return sessions;
    }

    /** True when every shutdown stage reached a terminal outcome, successful or failed. */
    public boolean isComplete() {
        return complete;
    }

    /** True only when shutdown completed and every retirement stage succeeded. */
    public boolean isSuccessful() {
        return successful;
    }

    /** Immutable session-level execution and resource-drain snapshot. */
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

        public String getSessionId() {
            return sessionId;
        }

        public String getStatus() {
            return status;
        }

        public boolean isExecutionTracked() {
            return executionTracked;
        }

        public ExecutionOwner getExecutionOwner() {
            return executionOwner;
        }

        public String getExecutionState() {
            return executionState;
        }

        public String getTerminationDisposition() {
            return terminationDisposition;
        }

        public boolean isWorkerExited() {
            return workerExited;
        }

        public boolean isResourceDrainTracked() {
            return resourceDrainTracked;
        }

        public boolean isResourceDrainComplete() {
            return resourceDrainComplete;
        }

        public List<SessionResourceDiagnostic> getResourceDiagnostics() {
            return resourceDiagnostics;
        }
    }
}
