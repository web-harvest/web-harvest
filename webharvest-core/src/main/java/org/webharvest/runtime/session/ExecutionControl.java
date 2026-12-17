package org.webharvest.runtime.session;

/**
 * Host-owned control for cooperative execution checkpoints.
 *
 * <p>Core invokes this contract only at safe plugin/iteration boundaries. A host may
 * block until execution is resumed or throw when the execution is stopped or interrupted.
 * The contract has no dependency on a particular IDE, scheduler or IoC container.</p>
 */
@FunctionalInterface
public interface ExecutionControl {

    /**
     * Waits until execution may continue at the current safe boundary.
     *
     * @throws InterruptedException when the host requests execution termination or the
     *         worker thread is interrupted
     */
    void checkpoint() throws InterruptedException;
}
