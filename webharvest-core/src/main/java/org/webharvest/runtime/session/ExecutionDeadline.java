/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable, owner-bound monotonic deadline shared by nested work in one execution.
 *
 * <p>The deadline is measured with {@link System#nanoTime()}, never wall-clock time.
 * An unbounded deadline is represented explicitly and does not expire. Passing the
 * same instance to nested plugins preserves one budget rather than resetting it.</p>
 */
public final class ExecutionDeadline {

    private final ExecutionOwner owner;
    private final boolean bounded;
    private final long deadlineNanos;

    private ExecutionDeadline(ExecutionOwner owner, boolean bounded, long deadlineNanos) {
        this.owner = Objects.requireNonNull(owner, "Execution owner cannot be null");
        this.bounded = bounded;
        this.deadlineNanos = deadlineNanos;
    }

    /** Creates an execution deadline with no time limit. */
    public static ExecutionDeadline unbounded(ExecutionOwner owner) {
        return new ExecutionDeadline(owner, false, 0L);
    }

    /** Creates a deadline relative to the current monotonic clock reading. */
    public static ExecutionDeadline after(ExecutionOwner owner, Duration timeout) {
        Objects.requireNonNull(timeout, "Timeout cannot be null");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout cannot be negative");
        }
        long timeoutNanos;
        try {
            timeoutNanos = timeout.toNanos();
        } catch (ArithmeticException overflow) {
            timeoutNanos = Long.MAX_VALUE;
        }
        return new ExecutionDeadline(owner, true, System.nanoTime() + timeoutNanos);
    }

    /** Returns the immutable owner to which this deadline belongs. */
    public ExecutionOwner getOwner() {
        return owner;
    }

    /** Returns whether this execution has a finite time budget. */
    public boolean isBounded() {
        return bounded;
    }

    /** Returns the remaining budget in nanoseconds, or Long.MAX_VALUE when unbounded. */
    public long remainingNanos() {
        if (!bounded) {
            return Long.MAX_VALUE;
        }
        return Math.max(0L, deadlineNanos - System.nanoTime());
    }

    /** Returns the remaining duration, or an empty value for an unbounded execution. */
    public Optional<Duration> remainingDuration() {
        return bounded ? Optional.of(Duration.ofNanos(remainingNanos())) : Optional.empty();
    }

    /** Returns true when the finite monotonic budget has elapsed. */
    public boolean isExpired() {
        return bounded && remainingNanos() == 0L;
    }

    /**
     * Caps a provider-specific timeout by the remaining execution budget.
     * The supplied maximum must be non-negative.
     */
    public Duration cap(Duration maximum) {
        Objects.requireNonNull(maximum, "Maximum timeout cannot be null");
        if (maximum.isNegative()) {
            throw new IllegalArgumentException("Maximum timeout cannot be negative");
        }
        if (!bounded) {
            return maximum;
        }
        long maximumNanos;
        try {
            maximumNanos = maximum.toNanos();
        } catch (ArithmeticException overflow) {
            maximumNanos = Long.MAX_VALUE;
        }
        return Duration.ofNanos(Math.min(maximumNanos, remainingNanos()));
    }

    /** Fails closed when a deadline is accidentally reused by another execution. */
    public void requireOwner(ExecutionOwner expectedOwner) {
        if (!owner.equals(expectedOwner)) {
            throw new IllegalArgumentException("Execution deadline owner does not match execution context");
        }
    }
}
