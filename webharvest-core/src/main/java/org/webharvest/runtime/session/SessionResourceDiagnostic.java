/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */

package org.webharvest.runtime.session;

/**
 * Immutable, host-visible snapshot of one session resource after owner drain.
 *
 * <p>Failure class names are exposed instead of exception messages so provider
 * diagnostics cannot accidentally disclose credentials or request contents.</p>
 */
public final class SessionResourceDiagnostic {

    private final String resourceId;
    private final String state;
    private final int activeLeaseCount;
    private final String abortState;
    private final String abortFailureType;
    private final String closeFailureType;

    public SessionResourceDiagnostic(String resourceId, String state, int activeLeaseCount,
                                      String abortState, String abortFailureType,
                                      String closeFailureType) {
        if (resourceId == null || state == null || abortState == null) {
            throw new IllegalArgumentException("Resource diagnostic identity and state are required");
        }
        this.resourceId = resourceId;
        this.state = state;
        this.activeLeaseCount = activeLeaseCount;
        this.abortState = abortState;
        this.abortFailureType = abortFailureType;
        this.closeFailureType = closeFailureType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public String getState() {
        return state;
    }

    public int getActiveLeaseCount() {
        return activeLeaseCount;
    }

    public String getAbortState() {
        return abortState;
    }

    public String getAbortFailureType() {
        return abortFailureType;
    }

    public String getCloseFailureType() {
        return closeFailureType;
    }
}
