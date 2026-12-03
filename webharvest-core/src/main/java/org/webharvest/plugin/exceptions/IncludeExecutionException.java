package org.webharvest.plugin.exceptions;

/**
 * Marks an Include failure that must abort the containing configuration.
 *
 * <p>The marker is intentionally distinct from ordinary plugin failures,
 * which retain the executor's historical log-and-continue behavior.</p>
 */
public final class IncludeExecutionException extends RuntimeException {
    /**
     * Creates an Include-failure marker with a detail message.
     *
     * @param message detail message identifying the failed Include operation
     */
    public IncludeExecutionException(final String message) {
        super(message);
    }

    /**
     * Creates an Include-failure marker with a detail message and original failure.
     *
     * @param message detail message identifying the failed Include operation
     * @param cause original failure
     */
    public IncludeExecutionException(final String message, final Throwable cause) {
        super(message, cause);
    }

    /**
     * Checks whether a failure is an Include failure, including wrappers added
     * by plugin lifecycle and execution layers.
     *
     * @param failure failure to inspect
     * @return true when the cause chain contains an Include failure
     */
    public static boolean isIncludeFailure(final Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof IncludeExecutionException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /**
     * Throws a new Include-failure marker when the supplied failure or its cause chain
     * contains an {@link IncludeExecutionException}; otherwise this method returns normally.
     * Container plugins use this guard to avoid handling fatal Include failures as
     * ordinary recoverable child failures.
     *
     * @param failure failure to inspect
     * @throws IncludeExecutionException when the failure chain contains an Include marker
     */
    public static void rethrowIfIncludeFailure(final Throwable failure) {
        if (isIncludeFailure(failure)) {
            throw new IncludeExecutionException("Fatal Include failure", failure);
        }
    }
}