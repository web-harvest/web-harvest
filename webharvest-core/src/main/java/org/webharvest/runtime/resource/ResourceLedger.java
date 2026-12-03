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

package org.webharvest.runtime.resource;

import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.session.ExecutionOwner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime-owned registry for resources whose closure must be coordinated with
 * execution quiescence and active-use leases.
 *
 * <p>A registration is not a lease. Registration establishes ownership;
 * {@link Registration#acquire(ExecutionOwner)} grants one attributed bounded use.
 * Generation resources additionally require a {@link GenerationPin} that spans
 * the complete execution lifetime. Generation retirement stops new pins and
 * drains every existing pin before any generation resource may close.</p>
 *
 * <p>{@link Scope#RUNTIME} resources are owned by the ledger runtime.
 * {@link Scope#GENERATION} resources are owned by a distinct
 * {@link RegistryGenerationId}; their leases are attributed to sessions pinned
 * to that exact generation. {@link Scope#SESSION} and {@link Scope#OPERATION}
 * resources require an {@link ExecutionOwner} belonging to this runtime.</p>
 *
 * <p>This class does not infer worker exit from cancellation, interruption,
 * EventBus delivery or a terminal business status. The caller must release a
 * {@link GenerationPin} or invoke {@link Registration#markOwnerQuiescent()}
 * only after the execution coordinator has observed the worker's actual exit.</p>
 *
 * <p>Abort is independent from close: {@link Registration#abort()} may run at
 * most once after close admission has stopped, records its outcome in
 * {@link AbortState}, and never substitutes for provider {@link CloseAction}
 * dispatch. Interrupted abort or close callbacks restore the interrupt flag and
 * surface the failure on the registration; they do not retire the resource.</p>
 *
 * <p>Only a successfully {@link State#CLOSED} registration may be retired from
 * the ledger. {@link State#QUARANTINED} and {@link State#CLOSE_FAILED}
 * registrations remain retained so hosts cannot close runtime dependencies while
 * unresolved leases or failed provider closes are still observable.</p>
 */
public final class ResourceLedger {

    /**
     * Ownership boundary that selects which identity owns a registration and
     * which admission rules apply to leases and retirement.
     */
    public enum Scope {
        /** Owned by this ledger's runtime identity; leases report every consumer. */
        RUNTIME,
        /** Owned by an immutable {@link RegistryGenerationId}; requires pinning. */
        GENERATION,
        /** Owned by one {@link ExecutionOwner} for session-scoped cleanup. */
        SESSION,
        /** Owned by one {@link ExecutionOwner} for operation-scoped cleanup. */
        OPERATION
    }

    /**
     * Observable progress of a best-effort abort request for one registration.
     */
    public enum AbortState {
        /** No abort has been requested for this registration. */
        NOT_REQUESTED,
        /** Abort was accepted and queued on the abort executor. */
        QUEUED,
        /** The abort callback is currently executing. */
        RUNNING,
        /** The abort callback completed without throwing. */
        SUCCEEDED,
        /** The abort callback threw; the failure is retained on the registration. */
        FAILED,
        /** Abort dispatch was rejected or failed before the callback ran. */
        REJECTED
    }

    /**
     * Lifecycle state of one retained registration token.
     */
    public enum State {
        /** Admits new leases (subject to scope-specific pin and ownership rules). */
        OPEN,
        /** Close admission stopped; existing leases and pins may still drain. */
        CLOSE_REQUESTED,
        /** Provider close has been dispatched and has not yet reached a terminal outcome. */
        DRAINING,
        /** Provider close succeeded; the token may be retired from the ledger. */
        CLOSED,
        /** Provider close failed permanently; the registration remains retained. */
        CLOSE_FAILED,
        /** Drain budget expired before close dispatch; outstanding use remains. */
        QUARANTINED
    }

    /**
     * Best-effort interruption callback for active resource I/O.
     */
    @FunctionalInterface
    public interface AbortAction {
        /**
         * Attempts to interrupt in-flight use of the registered resource.
         *
         * @throws Exception when abort fails; the ledger records the failure and
         *         restores the interrupt flag when the cause is interruption
         */
        void abort() throws Exception;
    }

    /**
     * Provider close callback invoked at most once after ownership and leases
     * have drained for a registration.
     */
    @FunctionalInterface
    public interface CloseAction {
        /**
         * Releases the underlying provider resource.
         *
         * @throws Exception when close fails; the ledger retains the registration
         *         in {@link State#CLOSE_FAILED} and restores the interrupt flag
         *         when the cause is interruption
         */
        void close() throws Exception;
    }

    private final String runtimeId;
    private final Executor abortExecutor;
    private final ThreadPoolExecutor closeExecutor;
    private final ConcurrentHashMap<RegistrationKey, Entry> entries = new ConcurrentHashMap<>();
    // Retired entries remain as tombstones so a stale generation ID can never be re-pinned.
    private final ConcurrentHashMap<RegistryGenerationId, GenerationEntry> generations =
        new ConcurrentHashMap<>();
    private final Object executionResourceRetirementMonitor = new Object();
    private final CompletableFuture<Boolean> executionResourcesRetirement = new CompletableFuture<>();
    private boolean executionAdmissionClosed;

    /**
     * Creates a ledger that dispatches abort callbacks on the calling thread.
     * Close actions still run on the ledger's bounded close executor.
     *
     * @param runtimeId non-empty runtime identity that owns this ledger
     * @throws IllegalArgumentException if {@code runtimeId} is {@code null} or blank
     */
    public ResourceLedger(String runtimeId) {
        this(runtimeId, Runnable::run);
    }

    /**
     * Creates a ledger whose abort callbacks are dispatched on the supplied
     * executor. The caller owns that executor and its shutdown lifecycle; the
     * ledger owns a separate bounded close executor.
     *
     * @param runtimeId non-empty runtime identity that owns this ledger
     * @param abortExecutor non-null executor used to run abort callbacks
     * @throws IllegalArgumentException if {@code runtimeId} is {@code null} or blank
     * @throws NullPointerException if {@code abortExecutor} is {@code null}
     */
    public ResourceLedger(String runtimeId, Executor abortExecutor) {
        if (runtimeId == null || runtimeId.trim().isEmpty()) {
            throw new IllegalArgumentException("Runtime ID cannot be null or empty");
        }
        this.runtimeId = runtimeId;
        this.abortExecutor = Objects.requireNonNull(abortExecutor, "Abort executor cannot be null");
        AtomicInteger closeThreadSequence = new AtomicInteger();
        this.closeExecutor = new ThreadPoolExecutor(2, 2, 30L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), runnable -> {
                Thread thread = new Thread(runnable,
                    "webharvest-resource-close-" + closeThreadSequence.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());
        this.closeExecutor.allowCoreThreadTimeOut(true);
    }

    /**
     * Returns the immutable runtime identity that owns this ledger.
     *
     * @return non-empty runtime ID supplied at construction
     */
    public String getRuntimeId() {
        return runtimeId;
    }

    /**
     * Registers a runtime-scoped resource. The runtime ID is its owner identity.
     *
     * @param resourceId non-empty local resource identity within this runtime scope
     * @param abortAction optional abort callback; {@code null} means abort succeeds immediately
     * @param closeAction optional close callback; {@code null} means close succeeds immediately
     * @return registration token for the newly retained resource
     * @throws IllegalArgumentException if {@code resourceId} is {@code null} or blank
     * @throws IllegalStateException if the same resource identity is already registered
     *         for this runtime scope
     */
    public Registration registerRuntime(String resourceId, AbortAction abortAction,
                                         CloseAction closeAction) {
        return register(resourceId, Scope.RUNTIME, null, null, abortAction, closeAction);
    }

    /**
     * Registers a generation-scoped resource against the exact immutable
     * registry generation. The generation belongs to this ledger's runtime.
     *
     * @param resourceId non-empty local resource identity within the generation
     * @param generationId immutable registry generation that owns the resource
     * @param abortAction optional abort callback; {@code null} means abort succeeds immediately
     * @param closeAction optional close callback; {@code null} means close succeeds immediately
     * @return registration token for the newly retained resource
     * @throws NullPointerException if {@code generationId} is {@code null}
     * @throws IllegalArgumentException if {@code resourceId} is blank, the generation belongs
     *         to another runtime, or an execution owner is incorrectly supplied
     * @throws IllegalStateException if the generation is retiring or the resource identity
     *         is already registered for that generation
     */
    public Registration registerGeneration(String resourceId, RegistryGenerationId generationId,
                                           AbortAction abortAction, CloseAction closeAction) {
        return register(resourceId, Scope.GENERATION, null, generationId, abortAction, closeAction);
    }

    /**
     * Registers a session- or operation-scoped resource against an immutable
     * execution owner. Runtime mismatches fail closed.
     *
     * @param resourceId non-empty local resource identity within the owner scope
     * @param scope {@link Scope#SESSION} or {@link Scope#OPERATION}
     * @param owner immutable execution owner belonging to this runtime
     * @param abortAction optional abort callback; {@code null} means abort succeeds immediately
     * @param closeAction optional close callback; {@code null} means close succeeds immediately
     * @return registration token for the newly retained resource
     * @throws NullPointerException if {@code scope} or {@code owner} is {@code null}
     * @throws IllegalArgumentException if {@code scope} is {@link Scope#RUNTIME} or
     *         {@link Scope#GENERATION}, {@code resourceId} is blank, or the owner belongs
     *         to another runtime
     * @throws IllegalStateException if execution admission is closed or the resource
     *         identity is already registered for this owner and scope
     */
    public Registration registerOwned(String resourceId, Scope scope, ExecutionOwner owner,
                                       AbortAction abortAction, CloseAction closeAction) {
        if (scope == Scope.RUNTIME || scope == Scope.GENERATION) {
            throw new IllegalArgumentException("Use the scope-specific registration method");
        }
        return register(resourceId, scope, owner, null, abortAction, closeAction);
    }

    private Registration register(String resourceId, Scope scope, ExecutionOwner owner,
                                  RegistryGenerationId generationId,
                                  AbortAction abortAction, CloseAction closeAction) {
        if (resourceId == null || resourceId.trim().isEmpty()) {
            throw new IllegalArgumentException("Resource ID cannot be null or empty");
        }
        Objects.requireNonNull(scope, "Scope cannot be null");
        if (scope == Scope.RUNTIME) {
            if (owner != null || generationId != null) {
                throw new IllegalArgumentException("Runtime resources use the ledger runtime owner");
            }
        } else if (scope == Scope.GENERATION) {
            Objects.requireNonNull(generationId, "Registry generation ID cannot be null");
            if (!runtimeId.equals(generationId.getRuntimeId())) {
                throw new IllegalArgumentException("Registry generation belongs to another runtime");
            }
            if (owner != null) {
                throw new IllegalArgumentException("Generation resources cannot use an execution owner");
            }
        } else {
            Objects.requireNonNull(owner, "Execution owner cannot be null");
            if (!runtimeId.equals(owner.getRuntimeId())) {
                throw new IllegalArgumentException("Execution owner belongs to another runtime");
            }
            if (generationId != null) {
                throw new IllegalArgumentException("Session and operation resources cannot own a generation ID");
            }
        }

        RegistrationKey key = new RegistrationKey(resourceId, scope, owner, generationId);
        Entry entry = new Entry(key, resourceId, scope, owner, generationId, abortAction, closeAction);
        Entry existing;
        if (scope == Scope.GENERATION) {
            GenerationEntry generation = generationEntry(generationId);
            synchronized (generation) {
                if (generation.retiring) {
                    throw new IllegalStateException("Registry generation is retiring: " + generationId);
                }
                existing = entries.putIfAbsent(key, entry);
            }
        } else if (scope == Scope.SESSION || scope == Scope.OPERATION) {
            synchronized (executionResourceRetirementMonitor) {
                if (executionAdmissionClosed) {
                    throw new IllegalStateException("Runtime no longer admits execution-scoped resources");
                }
                existing = entries.putIfAbsent(key, entry);
            }
        } else {
            existing = entries.putIfAbsent(key, entry);
        }
        if (existing != null) {
            throw new IllegalStateException("Resource ID is already registered for this owner: "
                + resourceId + " (" + scope + ')');
        }
        return new Registration(this, entry);
    }

    /**
     * Pins a generation for the full lifetime of one execution. Release the
     * returned pin only after the execution coordinator has observed worker exit.
     *
     * @param owner execution that requires access to the generation's resources
     * @param generationId immutable registry generation to pin
     * @return pin token that must be closed after physical worker exit
     * @throws NullPointerException if {@code owner} or {@code generationId} is {@code null}
     * @throws IllegalArgumentException if the owner or generation belongs to another runtime
     * @throws IllegalStateException if the generation is retiring or the owner already
     *         holds an active pin for it
     */
    public GenerationPin pinGeneration(ExecutionOwner owner, RegistryGenerationId generationId) {
        Objects.requireNonNull(owner, "Execution owner cannot be null");
        Objects.requireNonNull(generationId, "Registry generation ID cannot be null");
        validateGenerationOwner(owner, generationId);
        GenerationEntry generation = generationEntry(generationId);
        synchronized (generation) {
            if (generation.retiring) {
                throw new IllegalStateException("Registry generation no longer admits pins: " + generationId);
            }
            if (generation.activePins.containsKey(owner)) {
                throw new IllegalStateException("Execution owner already pins this generation: " + owner);
            }
            long pinId = generation.nextPinId.incrementAndGet();
            generation.activePins.put(owner, pinId);
            generation.activePinCount = generation.activePins.size();
            return new GenerationPin(this, generationId, pinId, owner);
        }
    }

    /**
     * Stops new pins atomically; existing executions retain access until their
     * pins are released. Also rejects new generation-scoped registrations while
     * the generation remains marked retiring.
     *
     * @param generationId immutable registry generation that begins retirement
     * @throws NullPointerException if {@code generationId} is {@code null}
     * @throws IllegalArgumentException if the generation belongs to another runtime
     */
    public void beginGenerationRetirement(RegistryGenerationId generationId) {
        Objects.requireNonNull(generationId, "Registry generation ID cannot be null");
        GenerationEntry generation = generationEntry(generationId);
        synchronized (generation) {
            generation.retiring = true;
            generation.notifyAll();
        }
    }

    /**
     * Returns the number of currently active generation pins.
     *
     * @param generationId immutable registry generation to inspect
     * @return count of pins that have not yet been released
     * @throws IllegalArgumentException if the generation belongs to another runtime
     */
    public int getActiveGenerationPinCount(RegistryGenerationId generationId) {
        GenerationEntry generation = generationEntry(generationId);
        return generation.activePinCount;
    }

    private void validateGenerationOwner(ExecutionOwner owner, RegistryGenerationId generationId) {
        if (!runtimeId.equals(owner.getRuntimeId())
            || !runtimeId.equals(generationId.getRuntimeId())) {
            throw new IllegalArgumentException("Execution owner and generation must belong to this runtime");
        }
    }

    private GenerationEntry generationEntry(RegistryGenerationId generationId) {
        if (!runtimeId.equals(generationId.getRuntimeId())) {
            throw new IllegalArgumentException("Registry generation belongs to another runtime");
        }
        return generations.computeIfAbsent(generationId, ignored -> new GenerationEntry());
    }

    private boolean isGenerationRetiring(RegistryGenerationId generationId) {
        GenerationEntry generation = generationEntry(generationId);
        synchronized (generation) {
            return generation.retiring;
        }
    }

    private boolean awaitGenerationPins(RegistryGenerationId generationId, long timeoutNanos,
                                        long started) throws InterruptedException {
        GenerationEntry generation = generationEntry(generationId);
        synchronized (generation) {
            while (!generation.activePins.isEmpty()) {
                long remaining = timeoutNanos - (System.nanoTime() - started);
                if (remaining <= 0) {
                    return false;
                }
                TimeUnit.NANOSECONDS.timedWait(generation, remaining);
            }
            return true;
        }
    }

    private void releaseGenerationPin(RegistryGenerationId generationId, long pinId,
                                      ExecutionOwner owner) {
        GenerationEntry generation = generationEntry(generationId);
        synchronized (generation) {
            if (!generation.activePins.remove(owner, pinId)) {
                throw new IllegalStateException("Generation pin is not registered: " + pinId);
            }
            generation.activePinCount = generation.activePins.size();
            generation.notifyAll();
        }
    }

    /**
     * Waits until every SESSION and OPERATION registration has been successfully
     * closed and retired. Call only after runtime admission is closed and all
     * accepted execution cleanup coordinators have published their drain results.
     * A quarantined lease or a failed provider close keeps runtime resources alive.
     *
     * @param timeout maximum wait for execution-scoped resource retirement
     * @return {@code true} only when no SESSION or OPERATION registrations remain;
     *         {@code false} on timeout or a terminal provider close failure
     * @throws NullPointerException if {@code timeout} is {@code null}
     * @throws IllegalArgumentException if {@code timeout} is negative or overflows
     *         nanosecond conversion
     * @throws InterruptedException if this waiter is interrupted
     */
    public boolean awaitExecutionResourcesRetired(Duration timeout) throws InterruptedException {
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
        final long started = System.nanoTime();
        synchronized (executionResourceRetirementMonitor) {
            while (hasExecutionScopedRegistrations()) {
                if (hasExecutionScopedCloseFailure()) {
                    return false;
                }
                long remaining = timeoutNanos - (System.nanoTime() - started);
                if (remaining <= 0) {
                    return false;
                }
                TimeUnit.NANOSECONDS.timedWait(executionResourceRetirementMonitor, remaining);
            }
            return true;
        }
    }

    /**
     * Waits without a deadline for all execution-scoped registrations to retire.
     * Intended only for the daemon finalizer after worker and abort dispatch have
     * terminated; unresolved leases deliberately keep runtime resources alive.
     *
     * @throws InterruptedException if this waiter is interrupted
     */
    public void awaitExecutionResourcesRetired() throws InterruptedException {
        synchronized (executionResourceRetirementMonitor) {
            while (hasExecutionScopedRegistrations()) {
                executionResourceRetirementMonitor.wait();
            }
        }
    }

    /**
     * Returns the completion outcome without initiating execution-resource retirement.
     * The returned stage cannot be used to complete or cancel the ledger's internal future.
     *
     * @return minimal completion stage that observes the internal retirement outcome
     */
    public CompletionStage<Boolean> getExecutionResourcesRetirementResult() {
        return executionResourcesRetirement.minimalCompletionStage();
    }

    /**
     * Returns whether the runtime has stopped admitting SESSION and OPERATION registrations.
     *
     * @return {@code true} after {@link #closeExecutionAdmission()} has been invoked
     */
    public boolean isExecutionAdmissionClosed() {
        synchronized (executionResourceRetirementMonitor) {
            return executionAdmissionClosed;
        }
    }

    /**
     * Returns the current number of retained SESSION and OPERATION registrations.
     *
     * @return count of execution-scoped registrations still present in the ledger
     */
    public int getExecutionScopedRegistrationCount() {
        synchronized (executionResourceRetirementMonitor) {
            int count = 0;
            for (RegistrationKey key : entries.keySet()) {
                if (key.scope == Scope.SESSION || key.scope == Scope.OPERATION) {
                    count++;
                }
            }
            return count;
        }
    }

    /**
     * Returns whether any SESSION or OPERATION registration is still retained.
     * Retained registrations include quarantined leases and failed close actions;
     * callers must not close runtime-scoped dependencies while this is true.
     *
     * @return {@code true} when at least one execution-scoped registration remains
     */
    public boolean hasExecutionResourcesAwaitingRetirement() {
        return getExecutionScopedRegistrationCount() > 0;
    }

    /**
     * Closes admission for SESSION and OPERATION registrations and returns a
     * completion stage for their eventual retirement. The stage completes with
     * {@code true} only after every execution-scoped token is successfully retired;
     * it completes with {@code false} on a terminal provider close failure.
     *
     * <p>This method is non-blocking. An unresolved lease keeps the stage pending
     * without requiring a thread to wait for it. A later successful lease release
     * and close completes the stage.</p>
     *
     * @return minimal completion stage observing execution-scoped retirement
     */
    public CompletionStage<Boolean> closeExecutionAdmission() {
        synchronized (executionResourceRetirementMonitor) {
            executionAdmissionClosed = true;
        }
        publishExecutionResourcesRetirementIfReady();
        return executionResourcesRetirement.minimalCompletionStage();
    }

    private void publishExecutionResourcesRetirementIfReady() {
        Boolean outcome = null;
        synchronized (executionResourceRetirementMonitor) {
            if (!executionAdmissionClosed || executionResourcesRetirement.isDone()) {
                return;
            }
            if (hasExecutionScopedCloseFailure()) {
                outcome = Boolean.FALSE;
            } else if (!hasExecutionScopedRegistrations()) {
                outcome = Boolean.TRUE;
            }
        }
        if (outcome != null) {
            executionResourcesRetirement.complete(outcome);
        }
    }

    /**
     * Waits for execution-scoped resources to retire, but stops waiting when a
     * provider close has failed permanently. A failed resource remains retained
     * and must continue to block runtime-scoped resource closure.
     *
     * @return {@code true} when all execution-scoped registrations retired;
     *         {@code false} when at least one provider close failed
     * @throws InterruptedException if this waiter is interrupted
     */
    public boolean awaitExecutionResourcesRetiredOrFailed() throws InterruptedException {
        synchronized (executionResourceRetirementMonitor) {
            while (hasExecutionScopedRegistrations()) {
                if (hasExecutionScopedCloseFailure()) {
                    return false;
                }
                executionResourceRetirementMonitor.wait();
            }
            return true;
        }
    }

    private boolean hasExecutionScopedCloseFailure() {
        for (Entry entry : entries.values()) {
            if (entry.scope == Scope.SESSION || entry.scope == Scope.OPERATION) {
                synchronized (entry) {
                    if (entry.state == State.CLOSE_FAILED) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean hasExecutionScopedRegistrations() {
        for (RegistrationKey key : entries.keySet()) {
            if (key.scope == Scope.SESSION || key.scope == Scope.OPERATION) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the number of retained registrations, including quarantined and failed closes.
     *
     * @return current registration count across all scopes
     */
    public int size() {
        return entries.size();
    }

    private void retire(Entry entry) {
        synchronized (executionResourceRetirementMonitor) {
            synchronized (entry) {
                if (entry.state != State.CLOSED) {
                    throw new IllegalStateException(
                        "Only successfully closed resources may be retired: " + entry.resourceId
                            + " (" + entry.state + ')');
                }
                if (entry.registrationRetired) {
                    return;
                }
                entries.remove(entry.key, entry);
                entry.registrationRetired = true;
            }
            executionResourceRetirementMonitor.notifyAll();
        }
        publishExecutionResourcesRetirementIfReady();
    }

    /** Composite ownership key; the same local resource ID may exist in different owners/generations. */
    private static final class RegistrationKey {
        private final String resourceId;
        private final Scope scope;
        private final ExecutionOwner owner;
        private final RegistryGenerationId generationId;

        private RegistrationKey(String resourceId, Scope scope, ExecutionOwner owner,
                                RegistryGenerationId generationId) {
            this.resourceId = resourceId;
            this.scope = scope;
            this.owner = owner;
            this.generationId = generationId;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof RegistrationKey)) {
                return false;
            }
            RegistrationKey that = (RegistrationKey) other;
            return resourceId.equals(that.resourceId) && scope == that.scope
                && Objects.equals(owner, that.owner) && Objects.equals(generationId, that.generationId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(resourceId, scope, owner, generationId);
        }
    }

    private static final class GenerationEntry {
        private final Map<ExecutionOwner, Long> activePins = new HashMap<>();
        private final AtomicLong nextPinId = new AtomicLong();
        private volatile int activePinCount;
        private boolean retiring;
    }

    private static final class Entry {
        private final RegistrationKey key;
        private final String resourceId;
        private final Scope scope;
        private final ExecutionOwner owner;
        private final RegistryGenerationId generationId;
        private final AbortAction abortAction;
        private final CloseAction closeAction;
        private State state = State.OPEN;
        private final Map<Long, ExecutionOwner> activeLeases = new HashMap<>();
        private final AtomicLong nextLeaseId = new AtomicLong();
        private boolean ownerQuiescent;
        private AbortState abortState = AbortState.NOT_REQUESTED;
        private boolean abortInProgress;
        private boolean registrationRetired;
        private Throwable abortFailure;
        private Throwable closeFailure;
        private Runnable abortCompletionListener;
        private boolean abortCompletionNotified;
        private Runnable closeCompletionListener;
        private boolean closeCompletionNotified;

        private Entry(RegistrationKey key, String resourceId, Scope scope, ExecutionOwner owner,
                      RegistryGenerationId generationId, AbortAction abortAction, CloseAction closeAction) {
            this.key = key;
            this.resourceId = resourceId;
            this.scope = scope;
            this.owner = owner;
            this.generationId = generationId;
            this.abortAction = abortAction;
            this.closeAction = closeAction;
        }
    }

    /**
     * Opaque ownership token for one retained resource registration.
     *
     * <p>Closing this token retires it from the ledger only after the resource
     * has reached {@link State#CLOSED}. Quarantined or close-failed registrations
     * remain retained for diagnostics and continue to block runtime retirement.</p>
     */
    public static final class Registration implements AutoCloseable {
        private final ResourceLedger ledger;
        private final Entry entry;

        private Registration(ResourceLedger ledger, Entry entry) {
            this.ledger = ledger;
            this.entry = entry;
        }

        /**
         * Returns the local resource identity supplied at registration.
         *
         * @return non-empty resource ID
         */
        public String getResourceId() {
            return entry.resourceId;
        }

        /**
         * Returns the runtime identity of the owning ledger.
         *
         * @return non-empty runtime ID
         */
        public String getRuntimeId() {
            return ledger.runtimeId;
        }

        /**
         * Returns the ownership scope of this registration.
         *
         * @return non-null scope selected at registration
         */
        public Scope getScope() {
            return entry.scope;
        }

        /**
         * Returns the owning execution for SESSION or OPERATION resources.
         *
         * @return owner for SESSION/OPERATION scope; otherwise {@code null}
         */
        public ExecutionOwner getExecutionOwner() {
            return entry.owner;
        }

        /**
         * Returns the owning registry generation for GENERATION resources.
         *
         * @return generation ID for GENERATION scope; otherwise {@code null}
         */
        public RegistryGenerationId getRegistryGenerationId() {
            return entry.generationId;
        }

        /**
         * Returns the current lifecycle state of this registration.
         *
         * @return non-null point-in-time state
         */
        public State getState() {
            synchronized (entry) {
                return entry.state;
            }
        }

        /**
         * Returns whether this exact registration token has been removed from the ledger.
         *
         * @return {@code true} after a successful {@link #close()} retirement
         */
        public boolean isRetired() {
            synchronized (entry) {
                return entry.registrationRetired;
            }
        }

        /**
         * Returns the number of outstanding use leases.
         *
         * @return count of leases that have not yet been released
         */
        public int getActiveLeaseCount() {
            synchronized (entry) {
                return entry.activeLeases.size();
            }
        }

        /**
         * Returns whether owner quiescence has been recorded for this registration.
         * Generation resources establish quiescence through pin release instead.
         *
         * @return {@code true} after {@link #markOwnerQuiescent()} for non-generation scopes
         */
        public boolean isOwnerQuiescent() {
            synchronized (entry) {
                return entry.ownerQuiescent;
            }
        }

        /**
         * Returns the retained abort failure, if any.
         *
         * @return abort throwable, or {@code null} when abort has not failed
         */
        public Throwable getAbortFailure() {
            synchronized (entry) {
                return entry.abortFailure;
            }
        }

        /**
         * Returns the current abort progress state.
         *
         * @return non-null abort state
         */
        public AbortState getAbortState() {
            synchronized (entry) {
                return entry.abortState;
            }
        }

        /**
         * Returns the retained provider-close failure, if any.
         *
         * @return close throwable, or {@code null} when close has not failed
         */
        public Throwable getCloseFailure() {
            synchronized (entry) {
                return entry.closeFailure;
            }
        }

        /**
         * Returns an immutable point-in-time snapshot of this exact registration.
         *
         * @return drain diagnostic snapshot including outstanding leases and failures
         */
        public DrainResult snapshot() {
            synchronized (entry) {
                return snapshot(entry);
            }
        }

        /**
         * Acquires a use lease attributed to the actual execution owner.
         * Every scope requires explicit attribution; a session-scoped
         * registration must not silently attribute a foreign caller to its owner.
         * Runtime-scoped resources use this overload to report every consumer.
         * The state check and lease insertion share the close-admission monitor,
         * so no lease can escape {@link State#CLOSE_REQUESTED}.
         *
         * @param useOwner execution that will use the resource
         * @return lease that must be closed after the use ends
         * @throws NullPointerException if {@code useOwner} is {@code null}
         * @throws IllegalStateException if this is a generation resource, or the
         *         registration no longer admits use
         * @throws IllegalArgumentException if the owner belongs to another runtime or
         *         does not match a SESSION/OPERATION registration owner
         */
        public Lease acquire(ExecutionOwner useOwner) {
            Objects.requireNonNull(useOwner, "Lease execution owner cannot be null");
            if (entry.scope == Scope.GENERATION) {
                throw new IllegalStateException("Generation resource requires an explicit generation pin");
            }
            validateRuntimeOwner(useOwner);
            if (entry.scope != Scope.RUNTIME && !entry.owner.equals(useOwner)) {
                throw new IllegalArgumentException("Lease owner does not match resource owner");
            }
            return acquireValidated(useOwner);
        }

        /**
         * Acquires a generation-resource lease only when the execution is pinned
         * to the exact generation that owns the resource.
         *
         * @param useOwner execution that holds the generation pin
         * @param pinnedGeneration generation currently pinned by that execution
         * @return lease that must be closed after the use ends
         * @throws NullPointerException if {@code useOwner} or {@code pinnedGeneration}
         *         is {@code null}
         * @throws IllegalStateException if this is not a generation resource, the
         *         owner has no active pin, or the resource no longer admits pinned use
         * @throws IllegalArgumentException if the owner belongs to another runtime or
         *         the pinned generation differs from this registration
         */
        public Lease acquire(ExecutionOwner useOwner, RegistryGenerationId pinnedGeneration) {
            Objects.requireNonNull(useOwner, "Lease execution owner cannot be null");
            Objects.requireNonNull(pinnedGeneration, "Pinned registry generation cannot be null");
            if (entry.scope != Scope.GENERATION) {
                throw new IllegalStateException("Explicit generation pin is valid only for GENERATION resources");
            }
            validateRuntimeOwner(useOwner);
            if (!entry.generationId.equals(pinnedGeneration)) {
                throw new IllegalArgumentException("Execution is pinned to a different registry generation");
            }
            return acquireGenerationValidated(useOwner);
        }

        private Lease acquireGenerationValidated(ExecutionOwner useOwner) {
            GenerationEntry generation = ledger.generationEntry(entry.generationId);
            synchronized (generation) {
                if (!generation.activePins.containsKey(useOwner)) {
                    throw new IllegalStateException(
                        "Execution owner has no active pin for generation: " + useOwner);
                }
                synchronized (entry) {
                    if (entry.state != State.OPEN && entry.state != State.CLOSE_REQUESTED
                        && entry.state != State.QUARANTINED) {
                        throw new IllegalStateException(
                            "Generation resource no longer admits pinned use: " + entry.resourceId
                                + " (" + entry.state + ')');
                    }
                    long leaseId = entry.nextLeaseId.incrementAndGet();
                    entry.activeLeases.put(leaseId, useOwner);
                    return new Lease(entry, leaseId, useOwner);
                }
            }
        }

        private void validateRuntimeOwner(ExecutionOwner useOwner) {
            if (!ledger.runtimeId.equals(useOwner.getRuntimeId())) {
                throw new IllegalArgumentException("Lease owner belongs to another runtime");
            }
        }

        private Lease acquireValidated(ExecutionOwner useOwner) {
            synchronized (entry) {
                if (entry.state != State.OPEN) {
                    throw new IllegalStateException(
                        "Resource no longer admits use: " + entry.resourceId + " (" + entry.state + ')');
                }
                long leaseId = entry.nextLeaseId.incrementAndGet();
                entry.activeLeases.put(leaseId, useOwner);
                return new Lease(entry, leaseId, useOwner);
            }
        }

        /**
         * Stops new ownership admission without aborting or closing the resource.
         * For GENERATION scope this retires the generation (rejecting new pins)
         * while allowing already-pinned executions to continue acquiring leases.
         * For other scopes, transitions {@link State#OPEN} to
         * {@link State#CLOSE_REQUESTED} and rejects later {@link #acquire(ExecutionOwner)}.
         */
        public void requestClose() {
            if (entry.scope == Scope.GENERATION) {
                ledger.beginGenerationRetirement(entry.generationId);
                synchronized (entry) {
                    if (entry.state == State.OPEN) {
                        entry.state = State.CLOSE_REQUESTED;
                    }
                    entry.notifyAll();
                }
                return;
            }
            synchronized (entry) {
                if (entry.state == State.OPEN) {
                    entry.state = State.CLOSE_REQUESTED;
                }
                entry.notifyAll();
            }
        }

        /**
         * Registers the owner continuation invoked after an asynchronous abort
         * reaches a terminal state. The callback runs outside the entry monitor.
         * If abort already completed, the callback is invoked immediately.
         *
         * @param listener owner continuation to invoke after abort completion
         * @throws NullPointerException if {@code listener} is {@code null}
         * @throws IllegalStateException if an abort completion listener is already registered
         */
        public void setAbortCompletionListener(Runnable listener) {
            Objects.requireNonNull(listener, "Abort completion listener cannot be null");
            boolean notifyImmediately;
            synchronized (entry) {
                if (entry.abortCompletionListener != null) {
                    throw new IllegalStateException("Abort completion listener is already registered");
                }
                entry.abortCompletionListener = listener;
                notifyImmediately = isAbortTerminal(entry.abortState) && !entry.abortInProgress
                    && !entry.abortCompletionNotified;
                if (notifyImmediately) {
                    entry.abortCompletionNotified = true;
                }
            }
            if (notifyImmediately) {
                listener.run();
            }
        }

        /**
         * Registers an owner continuation to run after provider close reaches a
         * terminal state, whether {@link State#CLOSED} or {@link State#CLOSE_FAILED}.
         * The callback runs outside the entry monitor and is invoked immediately
         * when the resource has already reached either terminal state.
         *
         * @param listener owner continuation to invoke after terminal close outcome
         * @throws NullPointerException if {@code listener} is {@code null}
         * @throws IllegalStateException if a close completion listener is already registered
         */
        public void setCloseCompletionListener(Runnable listener) {
            Objects.requireNonNull(listener, "Close completion listener cannot be null");
            boolean notifyImmediately;
            synchronized (entry) {
                if (entry.closeCompletionListener != null) {
                    throw new IllegalStateException("Close completion listener is already registered");
                }
                entry.closeCompletionListener = listener;
                notifyImmediately = (entry.state == State.CLOSED || entry.state == State.CLOSE_FAILED)
                    && !entry.closeCompletionNotified;
                if (notifyImmediately) {
                    entry.closeCompletionNotified = true;
                }
            }
            if (notifyImmediately) {
                listener.run();
            }
        }

        private void notifyCloseCompletion() {
            Runnable listener;
            synchronized (entry) {
                if ((entry.state != State.CLOSED && entry.state != State.CLOSE_FAILED)
                    || entry.closeCompletionNotified || entry.closeCompletionListener == null) {
                    return;
                }
                entry.closeCompletionNotified = true;
                listener = entry.closeCompletionListener;
            }
            listener.run();
        }

        private boolean isAbortTerminal(AbortState state) {
            return state == AbortState.SUCCEEDED || state == AbortState.FAILED
                || state == AbortState.REJECTED;
        }

        private void notifyAbortCompletion() {
            Runnable listener;
            synchronized (entry) {
                if (!isAbortTerminal(entry.abortState) || entry.abortInProgress
                    || entry.abortCompletionNotified || entry.abortCompletionListener == null) {
                    return;
                }
                entry.abortCompletionNotified = true;
                listener = entry.abortCompletionListener;
            }
            listener.run();
        }

        /**
         * Requests best-effort interruption of active I/O. Abort is independent
         * from close and is invoked at most once; its failure remains observable
         * through {@link #getAbortFailure()} and {@link DrainResult#getAbortFailure()}.
         *
         * <p>For non-generation resources, close must already have been requested.
         * For generation resources, abort is also admitted once generation
         * retirement has begun. Repeated calls are no-ops after the first request
         * or after close has already reached a terminal or draining state.</p>
         *
         * <p>If an {@link AbortAction} is present, it is dispatched asynchronously
         * on the ledger abort executor. Dispatch rejection records
         * {@link AbortState#REJECTED}. An {@link InterruptedException} from the
         * callback restores the interrupt flag and records
         * {@link AbortState#FAILED}.</p>
         *
         * @throws IllegalStateException if close has not been requested and the
         *         generation is not retiring
         * @throws RuntimeException if abort dispatch itself throws a runtime failure
         *         after recording {@link AbortState#REJECTED}
         * @throws Error if abort dispatch itself throws an error after recording
         *         {@link AbortState#REJECTED}
         */
        public void abort() {
            AbortAction action;
            boolean generationRetiring = entry.scope == Scope.GENERATION
                && ledger.isGenerationRetiring(entry.generationId);
            boolean noAction = false;
            synchronized (entry) {
                if (entry.state == State.OPEN && !generationRetiring) {
                    throw new IllegalStateException(
                        "Resource close must be requested before abort: " + entry.resourceId);
                }
                if (entry.abortState != AbortState.NOT_REQUESTED || entry.state == State.DRAINING
                    || entry.state == State.CLOSED || entry.state == State.CLOSE_FAILED) {
                    return;
                }
                action = entry.abortAction;
                if (action == null) {
                    entry.abortState = AbortState.SUCCEEDED;
                    entry.notifyAll();
                    noAction = true;
                } else {
                    entry.abortState = AbortState.QUEUED;
                    entry.abortInProgress = true;
                }
            }
            if (noAction) {
                notifyAbortCompletion();
                return;
            }
            try {
                ledger.abortExecutor.execute(() -> runAbort(action));
            } catch (RejectedExecutionException rejected) {
                synchronized (entry) {
                    if (entry.abortState == AbortState.QUEUED) {
                        entry.abortState = AbortState.REJECTED;
                        entry.abortFailure = rejected;
                        entry.abortInProgress = false;
                        entry.notifyAll();
                    }
                }
                notifyAbortCompletion();
            } catch (RuntimeException dispatchFailure) {
                synchronized (entry) {
                    if (entry.abortState == AbortState.QUEUED) {
                        entry.abortState = AbortState.REJECTED;
                        entry.abortFailure = dispatchFailure;
                        entry.abortInProgress = false;
                        entry.notifyAll();
                    }
                }
                notifyAbortCompletion();
                throw dispatchFailure;
            } catch (Error dispatchFailure) {
                synchronized (entry) {
                    if (entry.abortState == AbortState.QUEUED) {
                        entry.abortState = AbortState.REJECTED;
                        entry.abortFailure = dispatchFailure;
                        entry.abortInProgress = false;
                        entry.notifyAll();
                    }
                }
                notifyAbortCompletion();
                throw dispatchFailure;
            }
        }

        private void runAbort(AbortAction action) {
            synchronized (entry) {
                if (entry.abortState != AbortState.QUEUED) {
                    return;
                }
                entry.abortState = AbortState.RUNNING;
            }
            Throwable failure = null;
            try {
                action.abort();
            } catch (Throwable thrown) {
                failure = thrown;
                if (thrown instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
            } finally {
                synchronized (entry) {
                    entry.abortFailure = failure;
                    entry.abortState = failure == null ? AbortState.SUCCEEDED : AbortState.FAILED;
                    entry.abortInProgress = false;
                    entry.notifyAll();
                }
                notifyAbortCompletion();
            }
            if (failure instanceof Error) {
                throw (Error) failure;
            }
        }

        /**
         * Records externally observed quiescence for RUNTIME, SESSION or OPERATION
         * ownership and closes lease admission if it is still open. GENERATION
         * resources use generation-wide pins instead. This must not be called merely
         * because cancellation was requested or business status is terminal.
         *
         * @throws IllegalStateException if invoked for a GENERATION registration
         */
        public void markOwnerQuiescent() {
            if (entry.scope == Scope.GENERATION) {
                throw new IllegalStateException(
                    "Generation quiescence is established by releasing all generation pins");
            }
            synchronized (entry) {
                if (entry.state == State.OPEN) {
                    entry.state = State.CLOSE_REQUESTED;
                }
                entry.ownerQuiescent = true;
                entry.notifyAll();
            }
        }

        /**
         * Stops admission, waits up to the supplied budget for the appropriate
         * ownership boundary (owner quiescence or all generation pins) and lease
         * drain, then dispatches close exactly once.
         *
         * <p>Timeout before close dispatch retains the resource in
         * {@link State#QUARANTINED}. If the provider close action has started,
         * timeout leaves the resource in {@link State#DRAINING}; a later call
         * waits for that same attempt and never dispatches a duplicate close.</p>
         *
         * @param timeout maximum wait for quiescence, lease drain, abort completion
         *        and provider close
         * @return immutable snapshot of the registration after this wait attempt
         * @throws NullPointerException if {@code timeout} is {@code null}
         * @throws IllegalArgumentException if {@code timeout} is negative or overflows
         *         nanosecond conversion
         * @throws InterruptedException if this waiter is interrupted
         * @throws Error if a previously retained close failure was an {@link Error}
         */
        public DrainResult drainAndClose(Duration timeout) throws InterruptedException {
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

            long started = System.nanoTime();
            if (entry.scope == Scope.GENERATION) {
                requestClose();
                if (!ledger.awaitGenerationPins(entry.generationId, timeoutNanos, started)) {
                    synchronized (entry) {
                        if (entry.state == State.OPEN || entry.state == State.CLOSE_REQUESTED) {
                            entry.state = State.QUARANTINED;
                        }
                        return snapshot(entry);
                    }
                }
                synchronized (entry) {
                    if (entry.state == State.OPEN || entry.state == State.QUARANTINED) {
                        entry.state = State.CLOSE_REQUESTED;
                    }
                }
            } else {
                requestClose();
            }

            boolean performClose = false;
            synchronized (entry) {
                if (entry.state == State.CLOSED) {
                    return snapshot(entry);
                }
                if (entry.state == State.CLOSE_FAILED) {
                    if (entry.closeFailure instanceof Error) {
                        throw (Error) entry.closeFailure;
                    }
                    return snapshot(entry);
                }
                while (entry.state != State.DRAINING
                    && ((entry.scope != Scope.GENERATION && !entry.ownerQuiescent)
                        || !entry.activeLeases.isEmpty() || entry.abortInProgress)) {
                    long remaining = timeoutNanos - (System.nanoTime() - started);
                    if (remaining <= 0) {
                        entry.state = State.QUARANTINED;
                        return snapshot(entry);
                    }
                    TimeUnit.NANOSECONDS.timedWait(entry, remaining);
                    if (entry.state == State.CLOSED || entry.state == State.CLOSE_FAILED) {
                        return snapshot(entry);
                    }
                }
                if (entry.state != State.DRAINING) {
                    entry.state = State.DRAINING;
                    performClose = true;
                }
            }

            if (performClose) {
                startCloseAction();
            }

            synchronized (entry) {
                while (entry.state == State.DRAINING) {
                    long remaining = timeoutNanos - (System.nanoTime() - started);
                    if (remaining <= 0) {
                        return snapshot(entry);
                    }
                    TimeUnit.NANOSECONDS.timedWait(entry, remaining);
                }
                if (entry.state == State.CLOSE_FAILED && entry.closeFailure instanceof Error) {
                    throw (Error) entry.closeFailure;
                }
                return snapshot(entry);
            }
        }

        /**
         * Runs provider close outside the caller's bounded drain wait. A timeout
         * leaves the entry DRAINING; later drain calls observe the same close
         * attempt and never dispatch a duplicate close action.
         */
        private void startCloseAction() {
            if (entry.closeAction == null) {
                completeClose(null);
                return;
            }
            try {
                ledger.closeExecutor.execute(() -> {
                    Throwable failure = null;
                    try {
                        entry.closeAction.close();
                    } catch (Throwable closeFailure) {
                        failure = closeFailure;
                    }
                    completeClose(failure);
                });
            } catch (RejectedExecutionException dispatchFailure) {
                completeClose(dispatchFailure);
            } catch (RuntimeException | Error dispatchFailure) {
                completeClose(dispatchFailure);
            }
        }

        private void completeClose(Throwable failure) {
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            synchronized (entry) {
                if (failure == null) {
                    entry.state = State.CLOSED;
                } else {
                    entry.closeFailure = failure;
                    entry.state = State.CLOSE_FAILED;
                }
                entry.notifyAll();
            }
            synchronized (ledger.executionResourceRetirementMonitor) {
                ledger.executionResourceRetirementMonitor.notifyAll();
            }
            // Publish both successful and failed terminal outcomes. Hosts need
            // the final CLOSE_FAILED snapshot just as much as CLOSED; a failed
            // registration remains retained and is never retired.
            notifyCloseCompletion();
            ledger.publishExecutionResourcesRetirementIfReady();
        }

        private DrainResult snapshot(Entry entry) {
            List<OutstandingLease> outstanding = new ArrayList<>();
            for (Map.Entry<Long, ExecutionOwner> lease : entry.activeLeases.entrySet()) {
                outstanding.add(new OutstandingLease(lease.getKey(), lease.getValue()));
            }
            int activeGenerationPins = entry.scope == Scope.GENERATION
                ? ledger.getActiveGenerationPinCount(entry.generationId) : 0;
            boolean ownerQuiescent = entry.scope == Scope.GENERATION
                ? activeGenerationPins == 0 : entry.ownerQuiescent;
            return new DrainResult(entry.state, outstanding, ownerQuiescent,
                activeGenerationPins, entry.abortInProgress, entry.abortState,
                entry.abortFailure, entry.closeFailure);
        }

        /**
         * Retires this exact registration token after a successful provider close.
         * A resource that is merely close-requested, quarantined or close-failed
         * remains retained and cannot be removed by this method.
         *
         * @throws IllegalStateException if the registration is not
         *         {@link State#CLOSED}
         */
        @Override
        public void close() {
            ledger.retire(entry);
        }
    }

    /**
     * First-class execution ownership of one immutable registry generation.
     * Closing this token declares that the owning worker has actually exited.
     */
    public static final class GenerationPin implements AutoCloseable {
        private final ResourceLedger ledger;
        private final RegistryGenerationId generationId;
        private final long pinId;
        private final ExecutionOwner owner;
        private final AtomicBoolean released = new AtomicBoolean();

        private GenerationPin(ResourceLedger ledger, RegistryGenerationId generationId,
                              long pinId, ExecutionOwner owner) {
            this.ledger = ledger;
            this.generationId = generationId;
            this.pinId = pinId;
            this.owner = owner;
        }

        /**
         * Returns the pinned registry generation.
         *
         * @return non-null generation identity
         */
        public RegistryGenerationId getRegistryGenerationId() {
            return generationId;
        }

        /**
         * Returns the execution that holds this pin.
         *
         * @return non-null execution owner
         */
        public ExecutionOwner getOwner() {
            return owner;
        }

        /**
         * Returns whether this pin has already been released.
         *
         * @return {@code true} after a successful {@link #close()}
         */
        public boolean isReleased() {
            return released.get();
        }

        /**
         * Releases this pin idempotently after worker exit has been observed.
         * A failed release restores the unreleased state so the caller can retry.
         *
         * @throws IllegalStateException if the pin identity is no longer registered
         */
        @Override
        public void close() {
            if (!released.compareAndSet(false, true)) {
                return;
            }
            try {
                ledger.releaseGenerationPin(generationId, pinId, owner);
            } catch (RuntimeException failure) {
                released.set(false);
                throw failure;
            }
        }
    }

    /**
     * Bounded attributed use of one registered resource. Closing the lease
     * removes it from the outstanding set and may unblock drain.
     */
    public static final class Lease implements AutoCloseable {
        private final Entry entry;
        private final long leaseId;
        private final ExecutionOwner owner;
        private final AtomicBoolean released = new AtomicBoolean();

        private Lease(Entry entry, long leaseId, ExecutionOwner owner) {
            this.entry = entry;
            this.leaseId = leaseId;
            this.owner = owner;
        }

        /**
         * Returns the ledger-assigned lease identity.
         *
         * @return positive lease identifier unique within the registration
         */
        public long getLeaseId() {
            return leaseId;
        }

        /**
         * Returns the execution attributed to this lease.
         *
         * @return non-null lease owner
         */
        public ExecutionOwner getOwner() {
            return owner;
        }

        /**
         * Releases this lease idempotently. A second close is a no-op; a missing
         * registration entry fails closed.
         *
         * @throws IllegalStateException if the lease identity is not registered
         */
        @Override
        public void close() {
            if (!released.compareAndSet(false, true)) {
                return;
            }
            synchronized (entry) {
                if (entry.activeLeases.remove(leaseId) == null) {
                    throw new IllegalStateException("Resource lease is not registered: " + leaseId);
                }
                entry.notifyAll();
            }
        }
    }

    /**
     * Immutable diagnostic identity for a lease still using a resource.
     */
    public static final class OutstandingLease {
        private final long leaseId;
        private final ExecutionOwner owner;

        private OutstandingLease(long leaseId, ExecutionOwner owner) {
            this.leaseId = leaseId;
            this.owner = owner;
        }

        /**
         * Returns the outstanding lease identity.
         *
         * @return lease identifier present in the snapshot
         */
        public long getLeaseId() {
            return leaseId;
        }

        /**
         * Returns the execution still holding the lease.
         *
         * @return non-null lease owner
         */
        public ExecutionOwner getOwner() {
            return owner;
        }
    }

    /**
     * Immutable point-in-time drain diagnostic for one registration.
     */
    public static final class DrainResult {
        private final State state;
        private final List<OutstandingLease> outstandingLeases;
        private final boolean ownerQuiescent;
        private final int activeGenerationPins;
        private final boolean abortInProgress;
        private final AbortState abortState;
        private final Throwable abortFailure;
        private final Throwable closeFailure;

        private DrainResult(State state, List<OutstandingLease> outstandingLeases,
                            boolean ownerQuiescent, int activeGenerationPins,
                            boolean abortInProgress, AbortState abortState,
                            Throwable abortFailure, Throwable closeFailure) {
            this.state = state;
            this.outstandingLeases = Collections.unmodifiableList(new ArrayList<>(outstandingLeases));
            this.ownerQuiescent = ownerQuiescent;
            this.activeGenerationPins = activeGenerationPins;
            this.abortInProgress = abortInProgress;
            this.abortState = abortState;
            this.abortFailure = abortFailure;
            this.closeFailure = closeFailure;
        }

        /**
         * Returns the registration lifecycle state captured by this snapshot.
         *
         * @return non-null state
         */
        public State getState() {
            return state;
        }

        /**
         * Returns the number of outstanding leases in this snapshot.
         *
         * @return size of {@link #getOutstandingLeases()}
         */
        public int getActiveLeases() {
            return outstandingLeases.size();
        }

        /**
         * Returns the immutable list of outstanding lease identities.
         *
         * @return unmodifiable snapshot list; never {@code null}
         */
        public List<OutstandingLease> getOutstandingLeases() {
            return outstandingLeases;
        }

        /**
         * Returns whether ownership quiescence was satisfied at snapshot time.
         * For generation resources this is {@code true} only when no pins remain.
         *
         * @return {@code true} when drain may proceed past the ownership boundary
         */
        public boolean isOwnerQuiescent() {
            return ownerQuiescent;
        }

        /**
         * Returns the number of execution-wide pins still protecting this generation.
         *
         * @return active pin count for generation resources; otherwise {@code 0}
         */
        public int getActiveGenerationPins() {
            return activeGenerationPins;
        }

        /**
         * Returns whether an abort callback is still queued or running.
         *
         * @return {@code true} while abort has been accepted and has not finished
         */
        public boolean isAbortInProgress() {
            return abortInProgress;
        }

        /**
         * Returns the abort progress state captured by this snapshot.
         *
         * @return non-null abort state
         */
        public AbortState getAbortState() {
            return abortState;
        }

        /**
         * Returns the retained abort failure, if any.
         *
         * @return abort throwable, or {@code null} when abort has not failed
         */
        public Throwable getAbortFailure() {
            return abortFailure;
        }

        /**
         * Returns the retained provider-close failure, if any.
         *
         * @return close throwable, or {@code null} when close has not failed
         */
        public Throwable getCloseFailure() {
            return closeFailure;
        }

        /**
         * Returns whether the registration reached {@link State#CLOSED}.
         *
         * @return {@code true} only for a successful provider close
         */
        public boolean isClosed() {
            return state == State.CLOSED;
        }
    }
}
