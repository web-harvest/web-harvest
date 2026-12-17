package org.webharvest.plugin.spi;

/**
 * Cooperative cancellation signal for one invocation.
 *
 * <p>Cancellation is distinct from an ordinary plugin failure. The default
 * helper also observes the Java thread interrupt flag without clearing it.</p>
 */
@FunctionalInterface
public interface CancellationToken {

    /** A token that is never cancelled. */
    CancellationToken NONE = () -> false;

    /**
     * Indicates whether the host has requested cancellation.
     *
     * @return {@code true} when cancellation has been requested
     */
    boolean isCancellationRequested();

    /**
     * Throws when cancellation or thread interruption is observed.
     *
     * @throws InterruptedException when cancellation or interruption is set
     */
    default void throwIfCancellationRequested() throws InterruptedException {
        if (Thread.currentThread().isInterrupted() || isCancellationRequested()) {
            throw new InterruptedException("Plugin invocation cancelled");
        }
    }
}
