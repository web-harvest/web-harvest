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

    /**
     * Creates a resource snapshot without drain-failure or outstanding-lease details.
     *
     * @param resourceId stable identifier of the resource
     * @param state resource state after owner drain
     * @param activeLeaseCount number of leases active at capture time
     * @param abortState outcome of the abort attempt
     * @param abortFailureType class name of any abort failure, or {@code null}
     * @param closeFailureType class name of any close failure, or {@code null}
     * @throws IllegalArgumentException if a required identity or state value is {@code null}
     */
    public SessionResourceDiagnostic(String resourceId, String state, int activeLeaseCount,
                                      String abortState, String abortFailureType,
                                      String closeFailureType) {
        this(resourceId, state, activeLeaseCount, abortState, abortFailureType, closeFailureType, null);
    }

    /**
     * Creates a resource snapshot with drain-failure details and no outstanding leases.
     *
     * @param resourceId stable identifier of the resource
     * @param state resource state after owner drain
     * @param activeLeaseCount number of leases active at capture time
     * @param abortState outcome of the abort attempt
     * @param abortFailureType class name of any abort failure, or {@code null}
     * @param closeFailureType class name of any close failure, or {@code null}
     * @param drainFailureType class name of any drain failure, or {@code null}
     * @throws IllegalArgumentException if a required identity or state value is {@code null}
     */
    public SessionResourceDiagnostic(String resourceId, String state, int activeLeaseCount,
                                      String abortState, String abortFailureType,
                                      String closeFailureType, String drainFailureType) {
        this(resourceId, state, activeLeaseCount, abortState, abortFailureType,
            closeFailureType, drainFailureType, Collections.emptyList());
    }

    /**
     * Creates a resource snapshot including the outstanding leases captured during drain.
     * The supplied lease list is defensively copied; a {@code null} list is treated as empty.
     *
     * @param resourceId stable identifier of the resource
     * @param state resource state after owner drain
     * @param activeLeaseCount number of leases active at capture time
     * @param abortState outcome of the abort attempt
     * @param abortFailureType class name of any abort failure, or {@code null}
     * @param closeFailureType class name of any close failure, or {@code null}
     * @param drainFailureType class name of any drain failure, or {@code null}
     * @param outstandingLeases leases still held when the snapshot is captured
     * @throws IllegalArgumentException if a required identity or state value is {@code null}
     */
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

    /**
     * Returns the stable identifier of the resource.
     *
     * @return resource identifier
     */
    public String getResourceId() {
        return resourceId;
    }

    /**
     * Returns the resource state recorded after owner drain.
     *
     * @return resource state
     */
    public String getState() {
        return state;
    }

    /**
     * Returns the number of active leases recorded in the snapshot.
     *
     * @return active lease count at capture time
     */
    public int getActiveLeaseCount() {
        return activeLeaseCount;
    }

    /**
     * Returns the outcome of the resource abort attempt.
     *
     * @return abort state
     */
    public String getAbortState() {
        return abortState;
    }

    /**
     * Returns the class name of the abort failure, if one was recorded.
     *
     * @return abort failure class name, or {@code null} when no failure was recorded
     */
    public String getAbortFailureType() {
        return abortFailureType;
    }

    /**
     * Returns the class name of the close failure, if one was recorded.
     *
     * @return close failure class name, or {@code null} when no failure was recorded
     */
    public String getCloseFailureType() {
        return closeFailureType;
    }

    /**
     * Returns the class name of the drain failure, if one was recorded.
     *
     * @return drain failure class name, or {@code null} when no failure was recorded
     */
    public String getDrainFailureType() {
        return drainFailureType;
    }

    /**
     * Returns the exact leases still held when the drain snapshot was captured.
     * Owner identity is immutable and includes runtime, session and execution generation.
     *
     * @return immutable list of outstanding lease diagnostics
     */
    public List<OutstandingLeaseDiagnostic> getOutstandingLeases() {
        return outstandingLeases;
    }

    /**
     * Immutable diagnostic view of one outstanding resource lease and its execution owner.
     */
    public static final class OutstandingLeaseDiagnostic {
        private final long leaseId;
        private final ExecutionOwner owner;

        /**
         * Creates an outstanding-lease diagnostic.
         *
         * @param leaseId positive lease identifier
         * @param owner execution owner that still holds the lease
         * @throws IllegalArgumentException if {@code leaseId} is less than one or {@code owner} is {@code null}
         */
        public OutstandingLeaseDiagnostic(long leaseId, ExecutionOwner owner) {
            if (leaseId < 1 || owner == null) {
                throw new IllegalArgumentException("Lease identity and owner are required");
            }
            this.leaseId = leaseId;
            this.owner = owner;
        }

        /**
         * Returns the identifier of the outstanding lease.
         *
         * @return positive lease identifier
         */
        public long getLeaseId() {
            return leaseId;
        }

        /**
         * Returns the immutable execution owner associated with the lease.
         *
         * @return execution owner
         */
        public ExecutionOwner getOwner() {
            return owner;
        }
    }
}
