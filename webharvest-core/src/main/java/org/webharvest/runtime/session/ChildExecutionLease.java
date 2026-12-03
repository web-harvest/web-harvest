/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lease proving that one child execution remains physically active under its owner.
 *
 * <p>The lease is acquired only at install/admission time and must be released in
 * {@code finally} after the child has stopped using its isolated scope. Future
 * cancellation or terminal session state alone is not physical-exit evidence.</p>
 */
public final class ChildExecutionLease implements AutoCloseable {

    private final ChildExecutionAdmission admission;
    private final ExecutionOwner owner;
    private final long leaseId;
    private final AtomicBoolean released = new AtomicBoolean();

    ChildExecutionLease(ChildExecutionAdmission admission, ExecutionOwner owner, long leaseId) {
        this.admission = Objects.requireNonNull(admission, "Admission cannot be null");
        this.owner = Objects.requireNonNull(owner, "Owner cannot be null");
        this.leaseId = leaseId;
    }

    /**
     * Returns the immutable owner that admitted this child.
     *
     * @return execution owner for this lease
     */
    public ExecutionOwner getOwner() {
        return owner;
    }

    /**
     * Returns the admission-scoped lease identifier.
     *
     * @return unique lease id within the admission coordinator
     */
    public long getLeaseId() {
        return leaseId;
    }

    /**
     * Returns whether {@link #close()} has already released this lease.
     *
     * @return {@code true} after the lease has been released
     */
    public boolean isReleased() {
        return released.get();
    }

    /**
     * Releases this lease exactly once and may complete owner quiescence when it
     * was the last outstanding child.
     */
    @Override
    public void close() {
        if (released.compareAndSet(false, true)) {
            admission.release(this);
        }
    }
}
