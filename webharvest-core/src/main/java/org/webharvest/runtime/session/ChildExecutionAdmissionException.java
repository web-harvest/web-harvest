/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

/**
 * Signals that a child execution could not be admitted or installed.
 *
 * <p>Install failures are raised before user code runs. Capture itself never
 * throws this exception for lifecycle reasons because capture is inert.</p>
 */
public final class ChildExecutionAdmissionException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    /** Why child admission or installation was rejected. */
    public enum Reason {
        /** The owner has closed admission and no longer accepts child work. */
        ADMISSION_CLOSED,
        /** The token owner does not match the admission coordinator. */
        STALE_OWNER,
        /** The captured monotonic deadline expired before install. */
        DEADLINE_EXPIRED,
        /** No child-execution admission coordinator is available. */
        MISSING_ADMISSION
    }

    private final Reason reason;
    private final ExecutionOwner owner;

    /**
     * Creates a rejection for the given owner and reason.
     *
     * @param reason rejection cause
     * @param owner execution owner associated with the attempt, or {@code null}
     * @param message human-readable description
     */
    public ChildExecutionAdmissionException(Reason reason, ExecutionOwner owner, String message) {
        super(message);
        this.reason = reason == null ? Reason.ADMISSION_CLOSED : reason;
        this.owner = owner;
    }

    /**
     * Returns the structured rejection reason.
     *
     * @return rejection reason code
     */
    public Reason getReason() {
        return reason;
    }

    /**
     * Returns the owner that failed admission, when known.
     *
     * @return execution owner, or {@code null} when unknown
     */
    public ExecutionOwner getOwner() {
        return owner;
    }
}
