/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.registry;

/**
 * Raised when namespace-qualified dispatch admission refuses plugin construction.
 *
 * <p>Diagnostic code {@link #DIAGNOSTIC_CODE} matches
 * {@link org.webharvest.semantic.RuntimeAvailabilityStatus#QUALIFIED_DISPATCH_REJECTED}.</p>
 */
public final class QualifiedDispatchRejectedException extends IllegalArgumentException {

    /** Stable diagnostic code for session and structural validation surfaces. */
    public static final String DIAGNOSTIC_CODE = "QUALIFIED_DISPATCH_REJECTED";

    private static final long serialVersionUID = 1L;

    /**
     * @param message human-readable rejection detail (no secrets)
     */
    public QualifiedDispatchRejectedException(String message) {
        super(DIAGNOSTIC_CODE + ": " + message);
    }

    /**
     * @param message detail message
     * @param cause underlying admission failure
     */
    public QualifiedDispatchRejectedException(String message, Throwable cause) {
        super(DIAGNOSTIC_CODE + ": " + message, cause);
    }

    /**
     * @param failure argument exception from factory admission
     * @return true when {@code failure} or its cause is a qualified dispatch rejection
     */
    public static boolean isQualifiedDispatchRejection(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof QualifiedDispatchRejectedException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}