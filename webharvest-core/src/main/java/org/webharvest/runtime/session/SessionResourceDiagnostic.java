/*
 * Copyright (c) 2006-2026 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.runtime.session;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
    private final String drainFailureType;
    private final List<OutstandingLeaseDiagnostic> outstandingLeases;

    public SessionResourceDiagnostic(String resourceId, String state, int activeLeaseCount,
                                      String abortState, String abortFailureType,
                                      String closeFailureType) {
        this(resourceId, state, activeLeaseCount, abortState, abortFailureType, closeFailureType, null);
    }

    public SessionResourceDiagnostic(String resourceId, String state, int activeLeaseCount,
                                      String abortState, String abortFailureType,
                                      String closeFailureType, String drainFailureType) {
        this(resourceId, state, activeLeaseCount, abortState, abortFailureType,
            closeFailureType, drainFailureType, Collections.emptyList());
    }

    public SessionResourceDiagnostic(String resourceId, String state, int activeLeaseCount,
                                      String abortState, String abortFailureType,
                                      String closeFailureType, String drainFailureType,
                                      List<OutstandingLeaseDiagnostic> outstandingLeases) {
        if (resourceId == null || state == null || abortState == null) {
            throw new IllegalArgumentException("Resource diagnostic identity and state are required");
        }
        this.resourceId = resourceId;
        this.state = state;
        this.activeLeaseCount = activeLeaseCount;
        this.abortState = abortState;
        this.abortFailureType = abortFailureType;
        this.closeFailureType = closeFailureType;
        this.drainFailureType = drainFailureType;
        this.outstandingLeases = Collections.unmodifiableList(
            new ArrayList<>(outstandingLeases == null ? Collections.emptyList() : outstandingLeases));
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

    public String getDrainFailureType() {
        return drainFailureType;
    }

    /**
     * Returns the exact leases still held when the drain snapshot was captured.
     * Owner identity is immutable and includes runtime, session and execution generation.
     */
    public List<OutstandingLeaseDiagnostic> getOutstandingLeases() {
        return outstandingLeases;
    }

    public static final class OutstandingLeaseDiagnostic {
        private final long leaseId;
        private final ExecutionOwner owner;

        public OutstandingLeaseDiagnostic(long leaseId, ExecutionOwner owner) {
            if (leaseId < 1 || owner == null) {
                throw new IllegalArgumentException("Lease identity and owner are required");
            }
            this.leaseId = leaseId;
            this.owner = owner;
        }

        public long getLeaseId() {
            return leaseId;
        }

        public ExecutionOwner getOwner() {
            return owner;
        }
    }
}
