/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.ioc;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.webharvest.Harvester;

import com.google.common.eventbus.EventBus;
import com.google.inject.Inject;

/**
 * Owner and registration lifetime for one intercepted scraping execution.
 *
 * <p>The context is scoped by {@link ScraperScope}. Registrations are removed
 * before the scope is exited. A subscriber must still check event ownership:
 * Guava may already have captured a subscriber in an in-flight dispatch when
 * it is unregistered.</p>
 */
public final class ExecutionScopeContext implements AutoCloseable {

    /** Marker for subscribers whose lifetime is exactly one scraping scope. */
    public interface ScopedSubscriber {
        /** Stops accepting already-dispatched callbacks before unregistration. */
        void onScopeClosed();
    }

    private final Map<Object, Boolean> subscribers =
        new IdentityHashMap<Object, Boolean>();
    private boolean closeInProgress;
    private Harvester harvester;
    private long executionGeneration;
    private boolean active;
    private boolean closed;

    /**
     * Creates an execution-scope context before it is bound to a Harvester.
     */
    @Inject
    public ExecutionScopeContext() {
    }

    /**
     * Binds this scope to its exact Harvester before scoped objects are injected.
     *
     * @param owner Harvester whose execution owns this scope
     * @throws IllegalArgumentException if owner is null
     * @throws IllegalStateException if this context has already begun or has been closed
     */
    public synchronized void begin(final Harvester owner) {
        if (owner == null) {
            throw new IllegalArgumentException("Harvester is required");
        }
        if (active || closed) {
            throw new IllegalStateException("Execution scope context cannot be reused");
        }
        harvester = owner;
        executionGeneration = owner.getExecutionGeneration();
        active = true;
    }

    /**
     * Returns the Harvester that owns this active execution scope.
     *
     * @return owning Harvester
     * @throws IllegalStateException if this scope has not begun or has been closed
     */
    public synchronized Harvester getHarvester() {
        if (!active || closed) {
            throw new IllegalStateException("Execution scope is not active");
        }
        return harvester;
    }

    /**
     * Returns the execution generation captured when this scope began.
     *
     * @return generation assigned to the owning Harvester for this execution
     * @throws IllegalStateException if this scope has not begun or has been closed
     */
    public synchronized long getExecutionGeneration() {
        if (!active || closed) {
            throw new IllegalStateException("Execution scope is not active");
        }
        return executionGeneration;
    }

    /**
     * Registers a subscriber once by object identity and owns its unregistration.
     * Synchronization makes registration atomic with scope closure. Registering
     * the same subscriber instance again is a no-op.
     *
     * @param eventBus event bus on which the subscriber receives events
     * @param subscriber subscriber instance to register for this scope
     * @throws IllegalArgumentException if eventBus or subscriber is null, or the
     *                                  subscriber has no valid event handler
     * @throws IllegalStateException if this scope is not active or no longer
     *                               accepts subscribers
     */
    public synchronized void register(final EventBus eventBus, final Object subscriber) {
        if (eventBus == null || subscriber == null) {
            throw new IllegalArgumentException("EventBus and subscriber are required");
        }
        if (!active || closed) {
            throw new IllegalStateException("Execution scope is not accepting subscribers");
        }
        if (subscribers.containsKey(subscriber)) {
            return;
        }
        eventBus.register(subscriber);
        subscribers.put(subscriber, Boolean.TRUE);
        eventBuses.put(subscriber, eventBus);
    }

    /**
     * Retires every subscriber before the owning Guice scope is exited.
     *
     * <p>Scoped subscribers are first told to stop accepting callbacks, then
     * unregistered from their original event buses. Failed unregistrations are
     * retained so a later close call can retry them; callback failures alone
     * do not retain an already-unregistered subscriber.</p>
     *
     * @throws IllegalStateException if one or more subscriber callbacks or
     *                               unregistrations fail without a fatal error
     * @throws Error if a subscriber callback or unregistration raises an error
     */
    @Override
    public void close() {
        List<Object> snapshot;
        synchronized (this) {
            // A concurrent or reentrant close observes retirement in progress and
            // returns rather than waiting while a subscriber callback is executing.
            if (closeInProgress || closed && subscribers.isEmpty()) {
                return;
            }
            closeInProgress = true;
            closed = true;
            active = false;
            snapshot = new ArrayList<Object>(subscribers.keySet());
        }

        Throwable firstFailure = null;
        try {
            for (Object subscriber : snapshot) {
                try {
                    if (subscriber instanceof ScopedSubscriber) {
                        ((ScopedSubscriber) subscriber).onScopeClosed();
                    }
                } catch (Throwable failure) {
                    firstFailure = combineFailures(firstFailure, failure);
                }

                boolean unregistered = false;
                try {
                    unregister(subscriber);
                    unregistered = true;
                } catch (Throwable failure) {
                    firstFailure = combineFailures(firstFailure, failure);
                }

                // Retain failed unregistrations for a later close() retry.
                // A callback failure alone must not retain an unregistered subscriber.
                if (unregistered) {
                    synchronized (this) {
                        subscribers.remove(subscriber);
                        eventBuses.remove(subscriber);
                    }
                }
            }
        } finally {
            synchronized (this) {
                closeInProgress = false;
                notifyAll();
            }
        }

        if (firstFailure instanceof Error) {
            throw (Error) firstFailure;
        }
        if (firstFailure != null) {
            throw new IllegalStateException(
                "Execution subscribers could not be retired", firstFailure);
        }
    }

    private static Throwable combineFailures(final Throwable first, final Throwable next) {
        if (first == null) {
            return next;
        }
        if (next instanceof Error && !(first instanceof Error)) {
            next.addSuppressed(first);
            return next;
        }
        if (first != next) {
            first.addSuppressed(next);
        }
        return first;
    }

    private void unregister(final Object subscriber) {
        EventBus eventBus = eventBusFor(subscriber);
        eventBus.unregister(subscriber);
    }

    private EventBus eventBusFor(final Object subscriber) {
        return eventBuses.get(subscriber);
    }

    private final Map<Object, EventBus> eventBuses =
        new IdentityHashMap<Object, EventBus>();
}
