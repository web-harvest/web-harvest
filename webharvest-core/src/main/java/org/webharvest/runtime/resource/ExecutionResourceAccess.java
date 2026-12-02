/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.resource;

import org.webharvest.runtime.session.ExecutionOwner;

/**
 * Execution-bound access to resources whose lifetime must be coordinated with
 * the owning execution. Implementations capture one immutable owner; callers
 * cannot substitute an owner or declare session quiescence.
 */
public interface ExecutionResourceAccess {

    /**
     * Returns the immutable execution identity captured by this resource access.
     *
     * @return owner to which all resources and leases registered through this
     *         access are bound
     */
    ExecutionOwner getOwner();

    /**
     * Registers a resource whose lifetime is owned by this execution session.
     *
     * <p>The resource is closed by the execution coordinator after worker exit
     * has been observed and all leases have drained. Callers must not use this
     * handle to declare session quiescence.</p>
     *
     * @param resourceId non-blank identifier unique within this owner's session scope
     * @param abortAction optional best-effort action that attempts to interrupt
     *                    resource I/O during termination, or null when no abort
     *                    callback is available
     * @param closeAction optional action that releases the underlying resource,
     *                    or null when no provider close callback is required
     * @return handle for observing resource state and acquiring attributed leases
     * @throws IllegalArgumentException if resourceId is null or blank
     * @throws IllegalStateException if this execution no longer admits registrations
     *                               or the identifier is already registered for this owner
     */
    ResourceHandle registerSessionResource(String resourceId,
                                            AbortAction abortAction,
                                            CloseAction closeAction);

    /**
     * Registers a resource whose ownership is limited to one operation within
     * this execution.
     *
     * <p>The returned operation handle may declare only its own operation
     * quiescent. Closing it initiates a non-blocking drain; outstanding leases
     * can keep the resource in a non-terminal state after the call returns.</p>
     *
     * @param resourceId non-blank identifier unique within this owner's operation scope
     * @param abortAction optional best-effort action that attempts to interrupt
     *                    resource I/O during operation termination, or null when
     *                    no abort callback is available
     * @param closeAction optional action that releases the underlying resource,
     *                    or null when no provider close callback is required
     * @return operation-scoped handle for observing and closing this resource
     * @throws IllegalArgumentException if resourceId is null or blank
     * @throws IllegalStateException if this execution no longer admits registrations
     *                               or the identifier is already registered for this owner
     */
    OperationResource registerOperationResource(String resourceId,
                                                AbortAction abortAction,
                                                CloseAction closeAction);

    /**
     * Best-effort callback used to interrupt or abort active resource I/O.
     *
     * <p>The ledger invokes a registered action at most once, asynchronously
     * after close has been requested. Abort and close are separate lifecycle
     * actions; successful abort does not imply that the resource is closed.</p>
     */
    @FunctionalInterface
    interface AbortAction {
        /**
         * Attempts to interrupt the operation using the underlying resource.
         *
         * @throws Exception if the provider cannot perform the abort action
         */
        void abort() throws Exception;
    }

    /**
     * Callback that releases the underlying provider resource after its owner
     * is quiescent and all active leases have drained.
     */
    @FunctionalInterface
    interface CloseAction {
        /**
         * Releases the underlying provider resource.
         *
         * @throws Exception if the provider cannot close the resource
         */
        void close() throws Exception;
    }

    /**
     * Handle for observing a registered resource and acquiring uses attributed
     * to the execution owner captured by this access.
     *
     * <p>A handle does not grant authority to declare its session owner
     * quiescent. Session resources are retired by the execution coordinator.</p>
     */
    interface ResourceHandle {
        /**
         * Returns the identifier assigned when the resource was registered.
         *
         * @return non-blank resource identifier
         */
        String getResourceId();

        /**
         * Acquires a lease for one use of this resource by the owning execution.
         *
         * @return lease that must be closed when the use ends
         * @throws IllegalStateException if the execution or resource no longer
         *                               admits new leases
         */
        Lease acquire();

        /**
         * Returns the current resource lifecycle state.
         *
         * @return current state, including non-terminal draining or quarantine states
         */
        ResourceState getState();

        /**
         * Returns the number of leases that have not yet been released.
         *
         * @return active lease count
         */
        int getActiveLeaseCount();

        /**
         * Returns the failure recorded while attempting the best-effort abort.
         *
         * @return abort failure, or null if abort has not failed
         */
        Throwable getAbortFailure();

        /**
         * Returns the failure recorded while attempting to close the provider resource.
         *
         * @return close failure, or null if close has not failed
         */
        Throwable getCloseFailure();

        /**
         * Returns whether the ownership token has been removed from its ledger.
         * Implementations with no separate retirement phase may use CLOSED as
         * their compatibility default.
         *
         * @return true when the registration token has been removed from the ledger
         */
        default boolean isRetired() {
            return getState() == ResourceState.CLOSED;
        }
    }

    /**
     * Resource handle with authority to close only its own operation-scoped
     * registration.
     */
    interface OperationResource extends ResourceHandle, AutoCloseable {
        /**
         * Marks this operation's owner quiescent and initiates a zero-wait drain.
         *
         * <p>The call is idempotent and does not wait for outstanding leases or
         * an asynchronous provider close action. The resource may therefore
         * remain quarantined or draining after this method returns.</p>
         */
        @Override
        void close();
    }

    /**
     * Token representing one active use of a registered resource.
     */
    interface Lease extends AutoCloseable {
        /**
         * Releases this use exactly once and may allow a deferred resource drain
         * to continue.
         *
         * <p>Repeated calls have no additional effect.</p>
         */
        @Override
        void close();
    }

    /**
     * Observable lifecycle states of an execution-owned resource.
     */
    enum ResourceState {
        /** Resource is open and admits new leases. */
        OPEN,
        /** New leases are no longer admitted; abort and drain may still be pending. */
        CLOSE_REQUESTED,
        /** The provider close action has been dispatched and has not completed. */
        DRAINING,
        /** The provider close action completed successfully. */
        CLOSED,
        /** The provider close action failed; the failure remains observable. */
        CLOSE_FAILED,
        /** The drain budget expired before close dispatch; the resource is retained. */
        QUARANTINED,
        /**
         * Diagnostic-only state synthesized when a close failure is a fatal
         * {@link Error}; the underlying ledger state remains CLOSE_FAILED.
         */
        DRAIN_FAILED
    }
}
