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
 * <p>RUNTIME resources are owned by the ledger runtime. GENERATION resources
 * are owned by a distinct {@link RegistryGenerationId}; their leases are
 * attributed to sessions pinned to that exact generation. SESSION and OPERATION
 * resources require an {@link ExecutionOwner} belonging to this runtime.</p>
 *
 * <p>This class does not infer worker exit from cancellation, interruption,
 * EventBus delivery or a terminal business status. The caller must release a
 * {@link GenerationPin} or invoke {@link Registration#markOwnerQuiescent()}
 * only after the execution coordinator has observed the worker's actual exit.</p>
 */
public final class ResourceLedger {

    public enum Scope {
        RUNTIME,
        GENERATION,
        SESSION,
        OPERATION
    }

    public enum AbortState { NOT_REQUESTED, QUEUED, RUNNING, SUCCEEDED, FAILED, REJECTED }

    public enum State {
        OPEN,
        CLOSE_REQUESTED,
        DRAINING,
        CLOSED,
        CLOSE_FAILED,
        QUARANTINED
    }

    @FunctionalInterface
    public interface AbortAction {
        void abort() throws Exception;
    }

    @FunctionalInterface
    public interface CloseAction {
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

    /** Historical constructor with synchronous abort dispatch; close actions use bounded waits. */
    public ResourceLedger(String runtimeId) {
        this(runtimeId, Runnable::run);
    }

    /** The caller owns the bounded, non-blocking executor and its shutdown lifecycle. */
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

    public String getRuntimeId() {
        return runtimeId;
    }

    /**
     * Registers a runtime-scoped resource. The runtime ID is its owner identity.
     */
    public Registration registerRuntime(String resourceId, AbortAction abortAction,
                                         CloseAction closeAction) {
        return register(resourceId, Scope.RUNTIME, null, null, abortAction, closeAction);
    }

    /**
     * Registers a generation-scoped resource against the exact immutable
     * registry generation. The generation belongs to this ledger's runtime.
     */
    public Registration registerGeneration(String resourceId, RegistryGenerationId generationId,
                                           AbortAction abortAction, CloseAction closeAction) {
        return register(resourceId, Scope.GENERATION, null, generationId, abortAction, closeAction);
    }

    /**
     * Registers a session- or operation-scoped resource against an immutable
     * execution owner. Runtime mismatches fail closed.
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

    /** Pins a generation for the full lifetime of one execution. Release only after worker exit is observed. */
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

    /** Stops new pins atomically; existing executions retain access until their pins are released. */
    public void beginGenerationRetirement(RegistryGenerationId generationId) {
        Objects.requireNonNull(generationId, "Registry generation ID cannot be null");
        GenerationEntry generation = generationEntry(generationId);
        synchronized (generation) {
            generation.retiring = true;
            generation.notifyAll();
        }
    }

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
     * @return true only when no SESSION or OPERATION registrations remain; false
     *         on timeout or a terminal provider close failure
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
     */
    public CompletionStage<Boolean> getExecutionResourcesRetirementResult() {
        return executionResourcesRetirement.minimalCompletionStage();
    }

    /** Returns whether the runtime has stopped admitting SESSION and OPERATION registrations. */
    public boolean isExecutionAdmissionClosed() {
        synchronized (executionResourceRetirementMonitor) {
            return executionAdmissionClosed;
        }
    }

    /** Returns the current number of retained SESSION and OPERATION registrations. */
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
     */
    public boolean hasExecutionResourcesAwaitingRetirement() {
        return getExecutionScopedRegistrationCount() > 0;
    }

    /**
     * Closes admission for SESSION and OPERATION registrations and returns a
     * completion stage for their eventual retirement. The stage completes with
     * true only after every execution-scoped token is successfully retired; it
     * completes with false on a terminal provider close failure.
     *
     * <p>This method is non-blocking. An unresolved lease keeps the stage pending
     * without requiring a thread to wait for it. A later successful lease release
     * and close completes the stage.</p>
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
     * @return true when all execution-scoped registrations retired; false when
     *         at least one provider close failed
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

    /** Returns the number of retained registrations, including quarantined and failed closes. */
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

    public static final class Registration implements AutoCloseable {
        private final ResourceLedger ledger;
        private final Entry entry;

        private Registration(ResourceLedger ledger, Entry entry) {
            this.ledger = ledger;
            this.entry = entry;
        }

        public String getResourceId() {
            return entry.resourceId;
        }

        public String getRuntimeId() {
            return ledger.runtimeId;
        }

        public Scope getScope() {
            return entry.scope;
        }

        /** Null unless SESSION or OPERATION scope owns this exact execution. */
        public ExecutionOwner getExecutionOwner() {
            return entry.owner;
        }

        /** Non-null only for GENERATION scope. */
        public RegistryGenerationId getRegistryGenerationId() {
            return entry.generationId;
        }

        public State getState() {
            synchronized (entry) {
                return entry.state;
            }
        }

        /** Returns whether this exact registration token has been removed from the ledger. */
        public boolean isRetired() {
            synchronized (entry) {
                return entry.registrationRetired;
            }
        }

        public int getActiveLeaseCount() {
            synchronized (entry) {
                return entry.activeLeases.size();
            }
        }

        public boolean isOwnerQuiescent() {
            synchronized (entry) {
                return entry.ownerQuiescent;
            }
        }

        public Throwable getAbortFailure() {
            synchronized (entry) {
                return entry.abortFailure;
            }
        }

        public AbortState getAbortState() {
            synchronized (entry) {
                return entry.abortState;
            }
        }

        public Throwable getCloseFailure() {
            synchronized (entry) {
                return entry.closeFailure;
            }
        }

        /** Returns an immutable point-in-time snapshot of this exact registration. */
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
         * so no lease can escape CLOSE_REQUESTED.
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
         * Requests best-effort interruption of active I/O. Abort is independent
         * from close and is invoked at most once; its failure remains observable.
         */
        /**
         * Registers the owner continuation invoked after an asynchronous abort
         * reaches a terminal state. The callback runs outside the entry monitor.
         * If abort already completed, the callback is invoked immediately.
         *
         * @param listener owner continuation to invoke after abort completion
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
         * terminal state, whether CLOSED or CLOSE_FAILED. The callback runs
         * outside the entry monitor and is invoked immediately when the resource
         * has already reached either terminal state.
         *
         * @param listener owner continuation to invoke after terminal close outcome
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
         * <p>Timeout before close dispatch retains the resource in QUARANTINED
         * state. If the provider close action has started, timeout leaves the
         * resource in DRAINING; a later call waits for that same attempt and
         * never dispatches a duplicate close.</p>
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
         * Retires this exact registration token. A resource that is merely
         * close-requested, quarantined or close-failed remains retained.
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

        public RegistryGenerationId getRegistryGenerationId() {
            return generationId;
        }

        public ExecutionOwner getOwner() {
            return owner;
        }

        public boolean isReleased() {
            return released.get();
        }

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

        public long getLeaseId() {
            return leaseId;
        }

        public ExecutionOwner getOwner() {
            return owner;
        }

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

    /** Immutable diagnostic identity for a lease still using a resource. */
    public static final class OutstandingLease {
        private final long leaseId;
        private final ExecutionOwner owner;

        private OutstandingLease(long leaseId, ExecutionOwner owner) {
            this.leaseId = leaseId;
            this.owner = owner;
        }

        public long getLeaseId() {
            return leaseId;
        }

        public ExecutionOwner getOwner() {
            return owner;
        }
    }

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

        public State getState() {
            return state;
        }

        public int getActiveLeases() {
            return outstandingLeases.size();
        }

        public List<OutstandingLease> getOutstandingLeases() {
            return outstandingLeases;
        }

        public boolean isOwnerQuiescent() {
            return ownerQuiescent;
        }

        /** Number of execution-wide pins still protecting this generation. */
        public int getActiveGenerationPins() {
            return activeGenerationPins;
        }

        public boolean isAbortInProgress() {
            return abortInProgress;
        }

        public AbortState getAbortState() {
            return abortState;
        }

        public Throwable getAbortFailure() {
            return abortFailure;
        }

        public Throwable getCloseFailure() {
            return closeFailure;
        }

        public boolean isClosed() {
            return state == State.CLOSED;
        }
    }
}
