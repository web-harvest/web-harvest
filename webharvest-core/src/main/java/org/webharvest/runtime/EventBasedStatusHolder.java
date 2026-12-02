/*
 Copyright (c) 2006-2025 the original author or authors.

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

package org.webharvest.runtime;

import org.webharvest.Harvester;
import org.webharvest.events.HarvesterEvent;
import org.webharvest.events.ScraperExecutionContinuedEvent;
import org.webharvest.events.ScraperExecutionExitEvent;
import org.webharvest.events.ScraperExecutionPausedEvent;
import org.webharvest.events.ScraperExecutionStoppedEvent;
import org.webharvest.ioc.ExecutionScopeContext;

import java.util.concurrent.TimeUnit;

import com.google.common.eventbus.Subscribe;
import com.google.common.util.concurrent.Monitor;
import com.google.inject.Inject;

/**
 * {@link StatusHolder} that mirrors scraper lifecycle events into a monitored
 * {@link ScraperState}.
 *
 * <p>
 * Guice-scoped instances capture the current {@link Harvester} owner and
 * execution generation from {@link ExecutionScopeContext}. Event callbacks that
 * do not belong to that owner/generation are ignored. The one-argument
 * constructor retains a legacy unscoped mode (null owner) used by direct
 * construction and unit tests.
 * </p>
 *
 * <p>
 * Observed transitions:
 * </p>
 * <ul>
 * <li>{@link ScraperExecutionPausedEvent} &mdash; {@link ScraperState#RUNNING}
 * to {@link ScraperState#PAUSED}</li>
 * <li>{@link ScraperExecutionContinuedEvent} &mdash; {@link ScraperState#PAUSED}
 * to {@link ScraperState#RUNNING}</li>
 * <li>{@link ScraperExecutionStoppedEvent} &mdash; {@link ScraperState#STOPPED}</li>
 * <li>{@link ScraperExecutionExitEvent} &mdash; {@link ScraperState#EXIT}</li>
 * </ul>
 *
 * <p>
 * Pause and continue waits use Guava {@link Monitor} guards that also become
 * satisfied when the holder is retired or already terminal, so waiters are not
 * stranded after scope close or stop/exit.
 * </p>
 *
 * @author mczapiewski
 * @since 2.1-SNAPSHOT
 * @version %I%, %G%
 */
public class EventBasedStatusHolder implements StatusHolder, ExecutionScopeContext.ScopedSubscriber {

    private final Monitor monitor;
    private volatile Harvester executionOwner;
    private final long executionGeneration;
    private volatile boolean executionActive = true;

    private static final long CALLBACK_QUIESCENCE_TIMEOUT_NANOS =
        TimeUnit.SECONDS.toNanos(5);

    private final Object callbackLifecycleMonitor = new Object();
    private boolean callbackAdmissionOpen = true;
    private int callbacksInFlight;
    private final Monitor.Guard pauseGuard;
    private final Monitor.Guard continueGuard;

    // TODO: ScraperState#STATUS_READY should be default status, but currently
    // ScraperExecutionStartEvent is not handled here.
    private ScraperState status = ScraperState.RUNNING;

    /**
     * Creates an unscoped holder bound only to the supplied {@link Monitor}.
     *
     * <p>
     * The execution owner is left unset, so event filtering accepts any
     * harvester event while the holder remains active. Prefer the
     * {@linkplain #EventBasedStatusHolder(Monitor, ExecutionScopeContext)
     * Guice constructor} for execution-scoped runtime wiring.
     * </p>
     *
     * @param monitor
     *            monitor used for pause/continue guards; must not be {@code null}
     * @throws IllegalArgumentException
     *             if {@code monitor} is {@code null}
     */
    public EventBasedStatusHolder(final Monitor monitor) {
        this(monitor, null, -1L);
    }

    /**
     * Creates an execution-scoped holder that filters events to the current
     * harvester owner and generation.
     *
     * <p>
     * When {@code executionScope} is non-null, the holder captures
     * {@link ExecutionScopeContext#getHarvester()} and
     * {@link ExecutionScopeContext#getExecutionGeneration()}. A null scope
     * falls back to the unscoped legacy mode (null owner, generation
     * {@code -1}).
     * </p>
     *
     * @param monitor
     *            monitor used for pause/continue guards; must not be {@code null}
     * @param executionScope
     *            current execution scope, or {@code null} for unscoped mode
     * @throws IllegalArgumentException
     *             if {@code monitor} is {@code null}
     */
    @Inject
    public EventBasedStatusHolder(final Monitor monitor,
                                  final ExecutionScopeContext executionScope) {
        this(monitor,
            executionScope == null ? null : executionScope.getHarvester(),
            executionScope == null ? -1L : executionScope.getExecutionGeneration());
    }

    private EventBasedStatusHolder(final Monitor monitor, final Harvester executionOwner,
                                   final long executionGeneration) {
        if (monitor == null) {
            throw new IllegalArgumentException("Monitor is mandatory.");
        }
        this.monitor = monitor;
        this.executionOwner = executionOwner;
        this.executionGeneration = executionGeneration;
        this.pauseGuard = new Monitor.Guard(monitor) {
            @Override
            public boolean isSatisfied() {
                return status == ScraperState.RUNNING || isTerminalOrRetired();
            }
        };
        this.continueGuard = new Monitor.Guard(monitor) {

            @Override
            public boolean isSatisfied() {
                return status == ScraperState.PAUSED || isTerminalOrRetired();
            }
        };
    }

    /**
     * Changes status from {@link ScraperState#RUNNING} to
     * {@link ScraperState#PAUSED} when a matching pause event is received.
     *
     * <p>
     * Events for a different owner/generation, or callbacks admitted after
     * {@link #onScopeClosed()}, are ignored. The interrupt flag is restored
     * before rethrowing if Guava clears it while waiting on the pause guard.
     * </p>
     *
     * @param event
     *            pause event from the scraper event bus
     * @throws InterruptedException
     *             if waiting for the pause guard is interrupted
     */
    @Subscribe
    public void pause(final ScraperExecutionPausedEvent event)
            throws InterruptedException {
        if (!beginCallback()) {
            return;
        }
        try {
            if (!belongsToExecution(event)) {
                return;
            }
            boolean acquired = false;
            try {
                monitor.enterWhen(pauseGuard);
                acquired = true;
                if (belongsToExecution(event) && status == ScraperState.RUNNING) {
                    status = ScraperState.PAUSED;
                }
            } catch (InterruptedException interrupted) {
                // Guava Monitor clears the interrupt flag when enterWhen is interrupted.
                // EventBus isolates subscriber exceptions, so restore the flag here
                // before allowing the InterruptedException to leave this callback.
                Thread.currentThread().interrupt();
                throw interrupted;
            } finally {
                if (acquired) {
                    monitor.leave();
                }
            }
        } finally {
            endCallback();
        }
    }

    /**
     * Changes status from {@link ScraperState#PAUSED} to
     * {@link ScraperState#RUNNING} when a matching continue event is received.
     *
     * <p>
     * Events for a different owner/generation, or callbacks admitted after
     * {@link #onScopeClosed()}, are ignored. The interrupt flag is restored
     * before rethrowing if Guava clears it while waiting on the continue guard.
     * </p>
     *
     * @param event
     *            continue event from the scraper event bus
     * @throws InterruptedException
     *             if waiting for the continue guard is interrupted
     */
    @Subscribe
    public void resume(final ScraperExecutionContinuedEvent event)
            throws InterruptedException {
        if (!beginCallback()) {
            return;
        }
        try {
            if (!belongsToExecution(event)) {
                return;
            }
            boolean acquired = false;
            try {
                monitor.enterWhen(continueGuard);
                acquired = true;
                if (belongsToExecution(event) && status == ScraperState.PAUSED) {
                    status = ScraperState.RUNNING;
                }
            } catch (InterruptedException interrupted) {
                // Guava Monitor clears the interrupt flag when enterWhen is interrupted.
                // EventBus isolates subscriber exceptions, so restore the flag here
                // before allowing the InterruptedException to leave this callback.
                Thread.currentThread().interrupt();
                throw interrupted;
            } finally {
                if (acquired) {
                    monitor.leave();
                }
            }
        } finally {
            endCallback();
        }
    }

    /**
     * Sets status to {@link ScraperState#STOPPED} when a matching stop event
     * is received.
     *
     * @param event
     *            stop event from the scraper event bus
     */
    @Subscribe
    public void stop(final ScraperExecutionStoppedEvent event) {
        if (!beginCallback()) {
            return;
        }
        try {
            if (!belongsToExecution(event)) {
                return;
            }
            monitor.enter();
            try {
                if (belongsToExecution(event)) {
                    status = ScraperState.STOPPED;
                }
            } finally {
                monitor.leave();
            }
        } finally {
            endCallback();
        }
    }

    /**
     * Sets status to {@link ScraperState#EXIT} when a matching exit event is
     * received.
     *
     * @param event
     *            exit event from the scraper event bus
     */
    @Subscribe
    public void exit(final ScraperExecutionExitEvent event) {
        if (!beginCallback()) {
            return;
        }
        try {
            if (!belongsToExecution(event)) {
                return;
            }
            monitor.enter();
            try {
                if (belongsToExecution(event)) {
                    status = ScraperState.EXIT;
                }
            } finally {
                monitor.leave();
            }
        } finally {
            endCallback();
        }
    }

    private boolean beginCallback() {
        synchronized (callbackLifecycleMonitor) {
            if (!callbackAdmissionOpen) {
                return false;
            }
            callbacksInFlight++;
            return true;
        }
    }

    private void endCallback() {
        synchronized (callbackLifecycleMonitor) {
            callbacksInFlight--;
            callbackLifecycleMonitor.notifyAll();
        }
    }

    private void awaitCallbackQuiescence() {
        long deadline = System.nanoTime() + CALLBACK_QUIESCENCE_TIMEOUT_NANOS;
        synchronized (callbackLifecycleMonitor) {
            while (callbacksInFlight > 0) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    throw new IllegalStateException(
                        "Timed out waiting for execution status callbacks to quiesce: "
                            + callbacksInFlight + " callback(s) remain");
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(callbackLifecycleMonitor, remaining);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(
                        "Interrupted while waiting for execution status callbacks to quiesce",
                        interrupted);
                }
            }
        }
    }

    private boolean belongsToExecution(final HarvesterEvent event) {
        // The one-argument constructor is retained for direct legacy use and
        // unit tests. Guice-created scoped holders always capture an owner.
        return executionActive && (executionOwner == null
            || (event != null && event.getHarvester() == executionOwner
                && (event.getExecutionGeneration() < 0L
                    ? executionGeneration == 0L
                    : event.getExecutionGeneration() == executionGeneration)));
    }

    /**
     * Retires this holder when its execution scope closes.
     *
     * <p>
     * Stops admitting new event callbacks, clears the active owner flag under
     * the monitor (waking pause/continue waiters via terminal/retired guards),
     * then waits for in-flight callbacks to finish. Subclasses that override
     * this method must preserve that admission shut-off and quiescence handshake
     * or waiters and EventBus callbacks may observe a half-closed holder.
     * </p>
     *
     * @throws IllegalStateException
     *             if in-flight callbacks do not finish within the quiescence
     *             timeout, or the wait is interrupted
     */
    @Override
    public void onScopeClosed() {
        synchronized (callbackLifecycleMonitor) {
            callbackAdmissionOpen = false;
        }
        monitor.enter();
        try {
            executionActive = false;
            executionOwner = null;
        } finally {
            monitor.leave();
        }
        awaitCallbackQuiescence();
    }

    /**
     * {@inheritDoc}
     *
     * @return current scraper processing status under the monitor lock
     */
    public ScraperState getStatus() {
        monitor.enter();
        try {
            return status;
        } finally {
            monitor.leave();
        }
    }

    /** Must be evaluated while the Monitor is held by a guard. */
    private boolean isTerminalOrRetired() {
        return !executionActive || status == ScraperState.FINISHED
            || status == ScraperState.ERROR || status == ScraperState.STOPPED
            || status == ScraperState.EXIT;
    }

}
