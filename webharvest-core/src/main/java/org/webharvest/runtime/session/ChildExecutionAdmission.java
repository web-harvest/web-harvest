/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Per-owner coordinator that admits child executions and tracks their physical lifetime.
 *
 * <p>This is intentionally separate from {@code ResourceLedger} resource leases.
 * Capture of an async token does not interact with this coordinator; admission occurs
 * only when a child is installed or a wrapped task actually starts.</p>
 *
 * <p>Lifecycle: {@code OPEN -> CLOSING -> CLOSED}. Closing rejects new admissions while
 * already-admitted children remain visible until each lease is released.</p>
 */
public final class ChildExecutionAdmission {

    private enum State {
        OPEN,
        CLOSING,
        CLOSED
    }

    private final ExecutionOwner owner;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition quiesced = lock.newCondition();
    private final Map<Long, ChildExecutionLease> activeLeases = new HashMap<>();
    private long nextLeaseId = 1L;
    private State state = State.OPEN;

    /**
     * Creates an open admission coordinator for one immutable execution owner.
     *
     * @param owner owner whose generation is validated on every admit
     */
    public ChildExecutionAdmission(ExecutionOwner owner) {
        this.owner = Objects.requireNonNull(owner, "Execution owner cannot be null");
    }

    /**
     * Returns the immutable owner governed by this coordinator.
     *
     * @return execution owner for this admission coordinator
     */
    public ExecutionOwner getOwner() {
        return owner;
    }

    /**
     * Returns whether new child executions may still be admitted.
     *
     * @return {@code true} when admission is still open
     */
    public boolean isAdmissionOpen() {
        lock.lock();
        try {
            return state == State.OPEN;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns the number of currently admitted, not-yet-exited child leases.
     *
     * @return count of outstanding child execution leases
     */
    public int getActiveLeaseCount() {
        lock.lock();
        try {
            return activeLeases.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Attempts to admit one child execution for the exact owner generation.
     *
     * @param expectedOwner owner captured by the inert token
     * @return an unreleased lease that must be closed after physical child exit
     * @throws ChildExecutionAdmissionException when admission is closed or the owner is stale
     */
    public ChildExecutionLease tryAdmit(ExecutionOwner expectedOwner) {
        Objects.requireNonNull(expectedOwner, "Expected owner cannot be null");
        lock.lock();
        try {
            if (!owner.equals(expectedOwner)) {
                throw new ChildExecutionAdmissionException(
                    ChildExecutionAdmissionException.Reason.STALE_OWNER,
                    expectedOwner,
                    "Child execution owner does not match admission coordinator");
            }
            if (state != State.OPEN) {
                throw new ChildExecutionAdmissionException(
                    ChildExecutionAdmissionException.Reason.ADMISSION_CLOSED,
                    owner,
                    "Child execution admission is closed for " + owner);
            }
            long leaseId = nextLeaseId++;
            ChildExecutionLease lease = new ChildExecutionLease(this, owner, leaseId);
            activeLeases.put(leaseId, lease);
            return lease;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Stops admitting new children. Already-admitted leases remain active until
     * released. Idempotent.
     */
    public void closeAdmission() {
        lock.lock();
        try {
            if (state == State.OPEN) {
                state = activeLeases.isEmpty() ? State.CLOSED : State.CLOSING;
                if (state == State.CLOSED) {
                    quiesced.signalAll();
                }
            } else if (state == State.CLOSING && activeLeases.isEmpty()) {
                state = State.CLOSED;
                quiesced.signalAll();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Waits until admission is closed and every child lease has been released.
     *
     * @param timeout maximum wait; {@link Duration#ZERO} polls once without waiting
     * @return {@code true} when quiescent, {@code false} on timeout
     * @throws IllegalArgumentException if {@code timeout} is null or negative
     * @throws InterruptedException when the waiting thread is interrupted
     */
    public boolean awaitQuiescence(Duration timeout) throws InterruptedException {
        Objects.requireNonNull(timeout, "Timeout cannot be null");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout cannot be negative");
        }
        long deadlineNanos = timeout.isZero()
            ? 0L
            : System.nanoTime() + nanosOrMax(timeout);
        lock.lock();
        try {
            while (!(state == State.CLOSED || (state == State.CLOSING && activeLeases.isEmpty()))) {
                if (state == State.OPEN) {
                    return false;
                }
                if (timeout.isZero()) {
                    return false;
                }
                long remaining = deadlineNanos - System.nanoTime();
                if (remaining <= 0L) {
                    return false;
                }
                quiesced.await(remaining, TimeUnit.NANOSECONDS);
            }
            if (state == State.CLOSING && activeLeases.isEmpty()) {
                state = State.CLOSED;
            }
            return state == State.CLOSED;
        } finally {
            lock.unlock();
        }
    }

    void release(ChildExecutionLease lease) {
        lock.lock();
        try {
            ChildExecutionLease removed = activeLeases.remove(lease.getLeaseId());
            if (removed == null) {
                return;
            }
            if (state == State.CLOSING && activeLeases.isEmpty()) {
                state = State.CLOSED;
                quiesced.signalAll();
            }
        } finally {
            lock.unlock();
        }
    }

    private static long nanosOrMax(Duration timeout) {
        try {
            return timeout.toNanos();
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }
}
