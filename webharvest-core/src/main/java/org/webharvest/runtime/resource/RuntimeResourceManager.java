/*
 * Copyright (c) 2006-2026 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.runtime.resource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Owns runtime-lifetime closeable resources shared by accepted executions.
 *
 * <p>The owning {@code WebHarvestService} closes this registry only after all
 * accepted workers, execution-resource drains and asynchronous abort callbacks
 * have quiesced. Resources are closed in reverse registration order. Provider
 * close actions should be bounded and must not wait for work owned by the runtime.
 * The synchronous {@link #close()} method waits for all actions; {@link #close(Duration)}
 * bounds the caller's wait while a daemon coordinator continues any close actions
 * that outlive that budget. Provider close actions are not forcibly cancellable.</p>
 */
public final class RuntimeResourceManager implements AutoCloseable {

    private final Map<String, AutoCloseable> resources = new LinkedHashMap<>();
    private final IdentityHashMap<AutoCloseable, String> resourceIds = new IdentityHashMap<>();
    private boolean closed;
    private final CountDownLatch closeCompleted = new CountDownLatch(1);
    private int activeCloseActions;
    private boolean closeCoordinatorFinished;
    private Throwable closeFailure;
    private final List<CloseFailureDiagnostic> closeFailures = new ArrayList<>();

    /**
     * Registers one runtime-owned resource.
     *
     * @param resourceId stable non-empty runtime-local identity
     * @param resource resource to close during runtime retirement
     * @throws IllegalArgumentException if resourceId is null or blank
     * @throws NullPointerException if resource is null
     * @throws IllegalStateException if the ID or resource instance is already registered,
     *         or if retirement has started (the supplied resource is closed immediately)
     */
    public void register(String resourceId, AutoCloseable resource) {
        if (resourceId == null || resourceId.trim().isEmpty()) {
            throw new IllegalArgumentException("Runtime resource ID cannot be null or empty");
        }
        Objects.requireNonNull(resource, "Runtime resource cannot be null");

        boolean closeImmediately;
        boolean trackLateClose;
        synchronized (this) {
            closeImmediately = closed;
            trackLateClose = closeImmediately && closeCompleted.getCount() != 0;
            if (!closeImmediately) {
                if (resources.containsKey(resourceId)) {
                    throw new IllegalStateException("Runtime resource ID is already registered: " + resourceId);
                }
                if (resourceIds.containsKey(resource)) {
                    throw new IllegalStateException("Runtime resource instance is already registered as: "
                        + resourceIds.get(resource));
                }
                resources.put(resourceId, resource);
                resourceIds.put(resource, resourceId);
            } else if (trackLateClose) {
                // A registration racing retirement is rejected, but its immediate
                // close still belongs to the in-progress retirement outcome.
                activeCloseActions++;
            }
        }

        if (closeImmediately) {
            Throwable failure = closeOne(resourceId, resource);
            if (isInterruptedCloseFailure(failure)) {
                Thread.currentThread().interrupt();
            }
            if (trackLateClose) {
                completeLateClose(resourceId, failure);
            }
            IllegalStateException rejected = new IllegalStateException(
                "Runtime resource manager is already closed: " + resourceId);
            if (failure != null) {
                rejected.addSuppressed(failure);
            }
            throw rejected;
        }
    }

    /**
     * Returns the number of resources still registered with this manager.
     *
     * <p>Resources are removed from the registry when retirement begins, even
     * while their close actions are still running.</p>
     *
     * @return number of resources awaiting retirement
     */
    public synchronized int getRegisteredCount() {
        return resources.size();
    }

    /**
     * Returns whether runtime-resource retirement has started.
     *
     * @return true once registration has been closed and the retirement snapshot taken
     */
    public synchronized boolean isClosed() {
        return closed;
    }

    /**
     * Closes every registered resource once, in reverse registration order.
     * All close actions are attempted even when an earlier resource fails.
     */
    @Override
    public void close() {
        List<Map.Entry<String, AutoCloseable>> snapshot = beginClose();
        if (snapshot != null) {
            performClose(snapshot);
        } else {
            awaitCloseCompletion();
        }
        throwCloseFailure(getCloseFailure());
    }

    /**
     * Starts runtime-resource retirement if necessary and waits no longer than
     * the supplied budget. A timeout does not cancel a close action already in
     * progress: the manager remains closed to registration while the daemon
     * retirement thread finishes the remaining actions and publishes failures.
     *
     * @param timeout maximum time this caller waits for retirement
     * @return the observed completion state and any failure published so far
     * @throws IllegalArgumentException if timeout is negative or cannot be represented
     *         as a nanosecond duration
     * @throws NullPointerException if timeout is null
     * @throws InterruptedException if this caller is interrupted while waiting;
     *         retirement continues independently
     */
    public CloseResult close(Duration timeout) throws InterruptedException {
        Objects.requireNonNull(timeout, "Timeout cannot be null");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout cannot be negative");
        }
        final long timeoutNanos;
        try {
            timeoutNanos = timeout.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Timeout is too large", overflow);
        }

        List<Map.Entry<String, AutoCloseable>> snapshot = beginClose();
        if (snapshot != null) {
            if (snapshot.isEmpty()) {
                performClose(snapshot);
            } else {
                Thread retirement = new Thread(() -> performClose(snapshot),
                    "webharvest-runtime-resource-retirement");
                retirement.setDaemon(true);
                retirement.start();
            }
        }

        boolean completed = closeCompleted.await(timeoutNanos, TimeUnit.NANOSECONDS);
        return new CloseResult(completed, getCloseFailure(), getCloseFailures());
    }

    /**
     * Returns a snapshot of the current retirement outcome without waiting.
     *
     * @return current completion state, aggregate failure and per-resource diagnostics
     */
    public CloseResult getCloseResult() {
        return new CloseResult(closeCompleted.getCount() == 0, getCloseFailure(), getCloseFailures());
    }

    /**
     * Returns whether every close action has returned and its outcome is published.
     *
     * @return true only after the retirement coordinator and all late close actions finish
     */
    public boolean isCloseCompleted() {
        return closeCompleted.getCount() == 0;
    }

    private List<Map.Entry<String, AutoCloseable>> beginClose() {
        synchronized (this) {
            if (closed) {
                return null;
            }
            closed = true;
            List<Map.Entry<String, AutoCloseable>> snapshot = new ArrayList<>(resources.entrySet());
            activeCloseActions += snapshot.size();
            resources.clear();
            resourceIds.clear();
            return snapshot;
        }
    }

    private void performClose(List<Map.Entry<String, AutoCloseable>> snapshot) {
        // Keep later provider close actions runnable after one provider reports
        // interruption; restore the signal once the complete retirement batch ends.
        boolean interrupted = Thread.interrupted();
        try {
            for (int i = snapshot.size() - 1; i >= 0; i--) {
                Map.Entry<String, AutoCloseable> entry = snapshot.get(i);
                Throwable closeError = closeOne(entry.getKey(), entry.getValue());
                boolean interruptedClose = isInterruptedCloseFailure(closeError);
                boolean interruptFlag = Thread.interrupted();
                if (interruptedClose || interruptFlag) {
                    interrupted = true;
                }
                synchronized (this) {
                    if (closeError != null) {
                        closeFailures.add(new CloseFailureDiagnostic(entry.getKey(), closeError));
                        closeFailure = mergeCloseFailure(closeFailure, closeError);
                    }
                    activeCloseActions--;
                }
            }
        } finally {
            if (Thread.interrupted()) {
                interrupted = true;
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            synchronized (this) {
                closeCoordinatorFinished = true;
                completeRetirementIfReady();
            }
        }
    }

    private void completeLateClose(String resourceId, Throwable failure) {
        synchronized (this) {
            if (failure != null) {
                closeFailures.add(new CloseFailureDiagnostic(resourceId, failure));
                closeFailure = mergeCloseFailure(closeFailure, failure);
            }
            activeCloseActions--;
            completeRetirementIfReady();
        }
    }

    private void completeRetirementIfReady() {
        if (closeCoordinatorFinished && activeCloseActions == 0) {
            closeCompleted.countDown();
        }
    }

    private Throwable getCloseFailure() {
        synchronized (this) {
            return closeFailure;
        }
    }

    private List<CloseFailureDiagnostic> getCloseFailures() {
        synchronized (this) {
            return Collections.unmodifiableList(new ArrayList<>(closeFailures));
        }
    }

    /** Immutable identity and sanitized failure classification for one runtime resource. */
    public static final class CloseFailureDiagnostic {
        private final String resourceId;
        private final String failureType;
        private final String causeType;

        private CloseFailureDiagnostic(String resourceId, Throwable failure) {
            this.resourceId = resourceId;
            this.failureType = failure.getClass().getName();
            this.causeType = failure.getCause() == null ? null : failure.getCause().getClass().getName();
        }

        /**
         * Returns the runtime-local identifier assigned when the resource was registered.
         *
         * @return stable resource identifier
         */
        public String getResourceId() {
            return resourceId;
        }

        /**
         * Returns the fully qualified class name of the close failure.
         *
         * @return close failure type name
         */
        public String getFailureType() {
            return failureType;
        }

        /**
         * Returns the fully qualified class name of the close failure's immediate cause.
         *
         * @return cause type name, or null when the failure has no cause
         */
        public String getCauseType() {
            return causeType;
        }
    }

    /** Immutable snapshot of runtime-resource retirement. */
    public static final class CloseResult {
        private final boolean complete;
        private final Throwable failure;
        private final List<CloseFailureDiagnostic> failures;

        private CloseResult(boolean complete, Throwable failure, List<CloseFailureDiagnostic> failures) {
            this.complete = complete;
            this.failure = failure;
            this.failures = Collections.unmodifiableList(new ArrayList<>(failures));
        }

        /**
         * Returns whether all retirement close actions have completed.
         *
         * @return true when retirement is complete
         */
        public boolean isComplete() {
            return complete;
        }

        /**
         * Returns the aggregate failure observed while closing runtime resources.
         *
         * @return aggregate close failure, or null when no close failure has been recorded
         */
        public Throwable getFailure() {
            return failure;
        }

        /**
         * Returns one sanitized failure record for every runtime resource whose
         * close action failed, including rejected late registrations racing retirement.
         */
        /**
         * Returns the immutable per-resource failure diagnostics captured in this snapshot.
         *
         * @return immutable list of close failure diagnostics
         */
        public List<CloseFailureDiagnostic> getFailures() {
            return failures;
        }
    }

    private void awaitCloseCompletion() {
        boolean interrupted = false;
        while (true) {
            try {
                closeCompleted.await();
                break;
            } catch (InterruptedException interruption) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static Throwable mergeCloseFailure(Throwable current, Throwable next) {
        if (current == null) {
            if (next instanceof Error) {
                return next;
            }
            RuntimeException aggregate =
                new IllegalStateException("One or more runtime resources failed to close");
            aggregate.addSuppressed(next);
            return aggregate;
        }
        // A fatal close failure remains the primary outcome for every caller,
        // even when an ordinary close failure happened earlier in the sequence.
        if (next instanceof Error && !(current instanceof Error)) {
            next.addSuppressed(current);
            return next;
        }
        if (current != next) {
            current.addSuppressed(next);
        }
        return current;
    }

    private static void throwCloseFailure(Throwable failure) {
        if (failure == null) {
            return;
        }
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        if (failure instanceof RuntimeException) {
            throw (RuntimeException) failure;
        }
        throw new IllegalStateException("One or more runtime resources failed to close", failure);
    }

    private static boolean isInterruptedCloseFailure(Throwable failure) {
        return failure != null && failure.getCause() instanceof InterruptedException;
    }

    private Throwable closeOne(String resourceId, AutoCloseable resource) {
        try {
            resource.close();
            return null;
        } catch (Error fatalFailure) {
            return fatalFailure;
        } catch (InterruptedException interrupted) {
            // The caller restores the interrupt after the relevant close boundary;
            // the batch coordinator defers restoration until all resources were tried.
            return new IllegalStateException("Failed to close runtime resource: " + resourceId, interrupted);
        } catch (Exception failure) {
            return new IllegalStateException("Failed to close runtime resource: " + resourceId, failure);
        }
    }
}
