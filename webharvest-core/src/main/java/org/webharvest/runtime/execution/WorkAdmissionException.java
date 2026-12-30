/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

/** Indicates atomic rejection of a plan before any of its partitions starts. */
public class WorkAdmissionException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an admission rejection with a message.
     *
     * @param message human-readable rejection detail
     */
    public WorkAdmissionException(String message) {
        super(message);
    }

    /**
     * Creates an admission rejection with a message and cause.
     *
     * @param message human-readable rejection detail
     * @param cause underlying failure
     */
    public WorkAdmissionException(String message, Throwable cause) {
        super(message, cause);
    }
}