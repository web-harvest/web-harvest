package org.webharvest.runtime;

/**
 * Host-supplied cooperative control for a managed scraper execution.
 *
 * <p>Core invokes checkpoints at safe plugin boundaries. A host may block a
 * checkpoint while execution is paused and must throw {@link InterruptedException}
 * when the execution is cancelled or interrupted. The contract does not promise
 * preemption of an operation that is already in progress.</p>
 *
 * <p>Contexts without a host controller use {@link #NO_OP}, preserving the
 * behavior of standalone and legacy applications.</p>
 */
@FunctionalInterface
public interface ExecutionControl {

    /** No-op control used by standalone and legacy execution contexts. */
    ExecutionControl NO_OP = () -> { };

    /**
     * Reaches a cooperative execution boundary.
     *
     * @throws InterruptedException when the execution is cancelled or interrupted
     */
    void checkpoint() throws InterruptedException;
}
