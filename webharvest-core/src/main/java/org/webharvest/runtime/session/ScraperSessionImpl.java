/*
 Copyright (c) 2006-2026 the original author or authors.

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

package org.webharvest.runtime.session;

import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.session.events.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe implementation of {@link ScraperSession}.
 * 
 * <p>This implementation provides:</p>
 * <ul>
 *   <li>Thread-safe status transitions using volatile and synchronized blocks</li>
 *   <li>Automatic metrics tracking on state changes</li>
 *   <li>Blocking wait operations for completion</li>
 *   <li>Cancellation support with terminal state protection</li>
 * </ul>
 * 
 * <h2>Thread Safety:</h2>
 * <p>All public methods are thread-safe. Internal state is protected by:</p>
 * <ul>
 *   <li>Volatile fields for status and error</li>
 *   <li>Synchronized blocks for state transitions</li>
 *   <li>ReentrantLock for wait/notify coordination</li>
 * </ul>
 * 
 * <h3>Usage Example:</h3>
 * <pre>{@code
 * // Create session
 * ScraperSessionImpl session = new ScraperSessionImpl(
 *     UUID.randomUUID().toString(),
 *     "client-123",
 *     config
 * );
 * 
 * // Register in registry
 * registry.register(session);
 * 
 * // Start execution
 * executorService.submit(() -> {
 *     try {
 *         session.markRunning(context);
 *         scraper.execute(context);
 *         session.markCompleted();
 *     } catch (Exception e) {
 *         session.markFailed(e);
 *     }
 * });
 * 
 * // Monitor or wait
 * session.awaitCompletion();
 * }</pre>
 * 
 * @author Robert Bala
 * @since 2.2.0
 * @version %I%, %G%
 * @see ScraperSession
 * @see SessionStatus
 * @see SessionMetrics
 */
public class ScraperSessionImpl implements ExecutionTrackedSession {
    
    private final String sessionId;
    private final String clientId;
    private final Config config;
    private final SessionMetrics metrics;
    private final RuntimeEventPort eventPort;
    private final AtomicBoolean createdEventPublished = new AtomicBoolean();
    private final ExecutionOwner executionOwner;
    private volatile ExecutionControl executionControl;


    
    private volatile SessionStatus status;
    private volatile DynamicScopeContext context;
    private volatile Throwable error;
    
    private final ReentrantLock completionLock;
    private final Condition completionCondition;
    private final CountDownLatch executionCompletion = new CountDownLatch(1);
    private final CountDownLatch executionUnresponsive = new CountDownLatch(1);
    private volatile ExecutionState executionState = ExecutionState.NOT_SUBMITTED;
    private volatile TerminationDisposition terminationDisposition = TerminationDisposition.NOT_REQUESTED;
    private volatile List<SessionResourceDiagnostic> resourceDiagnostics = Collections.emptyList();
    private volatile Runnable cancellationHandler;
    /**
     * Optional probe consulted under the session monitor before ordinary cancel
     * commits {@link SessionStatus#CANCELLED}. Used so a worker that has already
     * committed successful completion wins the terminal race without nested
     * task/session locking.
     */
    private volatile java.util.function.BooleanSupplier successCommittedProbe;
    
    /**
     * Creates a new session instance.
     * 
     * @param sessionId unique identifier for this session (must not be null or empty)
     * @param clientId client identifier, or null if not associated with a client
     * @param config the configuration to execute (must not be null)
     * @throws IllegalArgumentException if sessionId is null/empty or config is null
     */
    public ScraperSessionImpl(String sessionId, String clientId, Config config) {
        this(sessionId, clientId, config, new SynchronousRuntimeEventPort());
    }

    /**
     * Creates a new session instance with an explicit runtime event port.
     *
     * @param sessionId unique identifier for this session (must not be null or empty)
     * @param clientId client identifier, or null if not associated with a client
     * @param config the configuration to execute (must not be null)
     * @param eventPort port used to publish session lifecycle events (must not be null)
     * @throws IllegalArgumentException if any parameter is invalid
     */
    public ScraperSessionImpl(String sessionId, String clientId, Config config,
                              RuntimeEventPort eventPort) {
        this(sessionId, clientId, config, eventPort,
            new ExecutionOwner(UUID.randomUUID().toString(), sessionId, 1));
    }

    /**
     * Creates a session with an explicit immutable runtime execution identity.
     *
     * @param sessionId unique identifier for this session
     * @param clientId optional client identifier
     * @param config configuration to execute
     * @param eventPort shared runtime event port
     * @param executionOwner immutable runtime/session/generation identity
     */
    public ScraperSessionImpl(String sessionId, String clientId, Config config,
                              RuntimeEventPort eventPort, ExecutionOwner executionOwner) {
        this(sessionId, clientId, config, eventPort, executionOwner, true);
    }

    /**
     * Creates a session with explicit control over creation-event publication.
     * Service admission uses the non-publishing form and publishes only after
     * the session has been accepted and registered.
     *
     * @param sessionId unique identifier for this session
     * @param clientId optional client identifier
     * @param config configuration to execute
     * @param eventPort shared runtime event port
     * @param executionOwner immutable runtime/session/generation identity
     * @param publishCreatedEvent whether to publish the creation event during construction
     * @throws IllegalArgumentException if any required argument is invalid
     */
    public ScraperSessionImpl(String sessionId, String clientId, Config config,
                              RuntimeEventPort eventPort, ExecutionOwner executionOwner,
                              boolean publishCreatedEvent) {
        if (sessionId == null || sessionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Session ID cannot be null or empty");
        }
        if (config == null) {
            throw new IllegalArgumentException("Config cannot be null");
        }
        if (eventPort == null) {
            throw new IllegalArgumentException("RuntimeEventPort cannot be null");
        }
        if (executionOwner == null || !sessionId.equals(executionOwner.getSessionId())) {
            throw new IllegalArgumentException("Execution owner must match the session ID");
        }

        this.sessionId = sessionId;
        this.clientId = clientId;
        this.config = config;
        this.metrics = new SessionMetrics();
        this.eventPort = eventPort;
        this.executionOwner = executionOwner;
        this.status = SessionStatus.PENDING;
        this.context = null;
        this.error = null;

        this.completionLock = new ReentrantLock();
        this.completionCondition = completionLock.newCondition();

        if (publishCreatedEvent) {
            publishCreatedEvent();
        }
    }

    /**
     * Publishes the creation event once. Runtime services call this only after
     * admission succeeds; legacy direct constructors retain eager publication.
     */
    public void publishCreatedEvent() {
        if (createdEventPublished.compareAndSet(false, true)) {
            eventPort.publish(new SessionCreatedEvent(this));
        }
    }

    /** {@inheritDoc} */
    @Override
    public ExecutionOwner getExecutionOwner() {
        return executionOwner;
    }

    /** {@inheritDoc} */
    @Override
    public String getSessionId() {
        return sessionId;
    }

    /** {@inheritDoc} */
    @Override
    public String getClientId() {
        return clientId;
    }

    /** {@inheritDoc} */
    @Override
    public SessionStatus getStatus() {
        return status;
    }

    /** {@inheritDoc} */
    @Override
    public SessionMetrics getMetrics() {
        return metrics;
    }

    /** {@inheritDoc} */
    @Override
    public Config getConfig() {
        return config;
    }

    /** {@inheritDoc} */
    @Override
    public DynamicScopeContext getContext() {
        return context;
    }

    /** {@inheritDoc} */
    @Override
    public Throwable getError() {
        return error;
    }
    
    /**
     * Binds the host-owned execution controller before this session starts.
     *
     * @param control execution controller to use at plugin boundaries
     * @throws IllegalArgumentException when the controller is null
     * @throws IllegalStateException when the session has started or a controller is already bound
     */
    @Override
    public void setExecutionControl(ExecutionControl control) {
        if (control == null) {
            throw new IllegalArgumentException("Execution control cannot be null");
        }
        synchronized (this) {
            if (status != SessionStatus.PENDING) {
                throw new IllegalStateException("Execution control must be bound before the session starts");
            }
            if (executionControl != null) {
                throw new IllegalStateException("Execution control is already bound");
            }
            executionControl = control;
        }
    }

    /** {@inheritDoc} */
    @Override
    public void checkpointExecution() throws InterruptedException {
        ExecutionControl control = executionControl;
        if (control != null) {
            control.checkpoint();
        }
    }

    /**
     * Attaches the service-owned task cancellation callback. If cancellation
     * happened during session-created event delivery, the callback is invoked
     * immediately after attachment.
     *
     * @param handler runnable invoked when cancellation is committed
     * @throws IllegalArgumentException when {@code handler} is {@code null}
     * @throws IllegalStateException when a handler is already attached
     */
    public void attachCancellationHandler(Runnable handler) {
        if (handler == null) {
            throw new IllegalArgumentException("Cancellation handler cannot be null");
        }
        boolean invoke;
        synchronized (this) {
            if (cancellationHandler != null) {
                throw new IllegalStateException("Cancellation handler already attached");
            }
            cancellationHandler = handler;
            invoke = status == SessionStatus.CANCELLED;
        }
        if (invoke) {
            handler.run();
        }
    }

    /**
     * Attaches a probe that reports whether the owning task has already committed
     * successful completion. Ordinary {@link #cancel()} consults the probe under
     * the session monitor and refuses to publish {@code CANCELLED} when success
     * has already been reserved.
     *
     * @param probe returns {@code true} when successful completion is committed
     * @throws IllegalArgumentException when {@code probe} is {@code null}
     * @throws IllegalStateException when a probe is already attached
     */
    public void attachSuccessCommittedProbe(java.util.function.BooleanSupplier probe) {
        if (probe == null) {
            throw new IllegalArgumentException("Success-committed probe cannot be null");
        }
        synchronized (this) {
            if (successCommittedProbe != null) {
                throw new IllegalStateException("Success-committed probe already attached");
            }
            successCommittedProbe = probe;
        }
    }

    /**
     * Marks the service-owned task as accepted by the execution coordinator.
     *
     * @throws IllegalStateException when execution was already submitted
     */
    public synchronized void markExecutionQueued() {
        if (executionState != ExecutionState.NOT_SUBMITTED) {
            throw new IllegalStateException("Execution was already submitted");
        }
        executionState = ExecutionState.QUEUED;
    }

    /**
     * Returns true only when the queued task may enter its execution body.
     *
     * @return {@code true} when the task transitions from queued to running;
     *         {@code false} when not queued or already terminal
     */
    public synchronized boolean markExecutionStarted() {
        if (executionState != ExecutionState.QUEUED || status.isTerminal()) {
            return false;
        }
        executionState = ExecutionState.RUNNING;
        return true;
    }

    /** Records the start of cooperative termination. */
    public synchronized void markGracefulTerminationRequested() {
        if (executionState != ExecutionState.EXITED
            && terminationDisposition == TerminationDisposition.NOT_REQUESTED) {
            terminationDisposition = TerminationDisposition.GRACE_IN_PROGRESS;
        }
    }

    /** Records an in-process kill escalation request; this does not kill a Java thread. */
    public synchronized void markKillRequested() {
        if (executionState != ExecutionState.EXITED
            && (terminationDisposition == TerminationDisposition.NOT_REQUESTED
                || terminationDisposition == TerminationDisposition.GRACE_IN_PROGRESS)) {
            terminationDisposition = TerminationDisposition.KILL_IN_PROGRESS;
        }
    }

    /** Records that in-process escalation did not make the worker exit. */
    public synchronized void markKillUnresponsive() {
        if (executionState != ExecutionState.EXITED
            && terminationDisposition == TerminationDisposition.KILL_IN_PROGRESS) {
            terminationDisposition = TerminationDisposition.KILL_UNRESPONSIVE;
        }
    }

    /** Records an interrupt request without claiming that the worker has exited. */
    public synchronized void markExecutionInterruptRequested() {
        if (executionState != ExecutionState.EXITED) {
            executionState = ExecutionState.INTERRUPT_REQUESTED;
        }
    }

    /** Records that the worker did not respond within the bounded grace period. */
    public synchronized void markExecutionUnresponsive() {
        markExecutionUnresponsive(false);
    }

    /**
     * Atomically publishes the unresponsive worker state and, when requested,
     * the completed kill-escalation disposition before releasing waiters.
     *
     * @param killRequested when {@code true}, also records kill escalation as unresponsive
     */
    public synchronized void markExecutionUnresponsive(boolean killRequested) {
        if (executionState != ExecutionState.EXITED) {
            if (killRequested && terminationDisposition == TerminationDisposition.KILL_IN_PROGRESS) {
                terminationDisposition = TerminationDisposition.KILL_UNRESPONSIVE;
            }
            executionState = ExecutionState.UNRESPONSIVE;
            executionUnresponsive.countDown();
        }
    }

    /** Records observed worker exit. This is the only transition proving quiescence. */
    public synchronized void markExecutionExited() {
        ExecutionState previousState = executionState;
        executionState = ExecutionState.EXITED;
        if (previousState == ExecutionState.NOT_SUBMITTED || previousState == ExecutionState.QUEUED) {
            if (terminationDisposition == TerminationDisposition.GRACE_IN_PROGRESS
                || terminationDisposition == TerminationDisposition.KILL_IN_PROGRESS
                || terminationDisposition == TerminationDisposition.KILL_UNRESPONSIVE) {
                terminationDisposition = TerminationDisposition.CANCELLED_BEFORE_START;
            }
        } else if (terminationDisposition == TerminationDisposition.GRACE_IN_PROGRESS) {
            terminationDisposition = TerminationDisposition.GRACEFUL;
        } else if (terminationDisposition == TerminationDisposition.KILL_IN_PROGRESS
            || terminationDisposition == TerminationDisposition.KILL_UNRESPONSIVE) {
            terminationDisposition = TerminationDisposition.WORKER_EXIT_CONFIRMED;
        }
        executionCompletion.countDown();
        executionUnresponsive.countDown();
    }

    /** {@inheritDoc} */
    @Override
    public ExecutionState getExecutionState() {
        return executionState;
    }

    /** {@inheritDoc} */
    @Override
    public TerminationDisposition getTerminationDisposition() {
        return terminationDisposition;
    }

    /** {@inheritDoc} */
    @Override
    public List<SessionResourceDiagnostic> getResourceDiagnostics() {
        return resourceDiagnostics;
    }

    /**
     * Publishes an immutable snapshot after the service-owned resource drain attempt.
     *
     * @param diagnostics resource-drain observations to publish
     * @throws IllegalArgumentException when {@code diagnostics} is {@code null}
     */
    public void recordResourceDiagnostics(List<SessionResourceDiagnostic> diagnostics) {
        if (diagnostics == null) {
            throw new IllegalArgumentException("Resource diagnostics cannot be null");
        }
        resourceDiagnostics = Collections.unmodifiableList(
            new ArrayList<SessionResourceDiagnostic>(diagnostics));
    }

    /** {@inheritDoc} */
    @Override
    public boolean awaitExecutionUnresponsive(long timeoutMillis) throws InterruptedException {
        if (timeoutMillis < 0) {
            throw new IllegalArgumentException("Timeout cannot be negative: " + timeoutMillis);
        }
        return executionUnresponsive.await(timeoutMillis, TimeUnit.MILLISECONDS)
            && executionState == ExecutionState.UNRESPONSIVE;
    }

    /** {@inheritDoc} */
    @Override
    public void awaitExecutionCompletion() throws InterruptedException {
        if (executionState != ExecutionState.NOT_SUBMITTED) {
            executionCompletion.await();
        }
    }

    /** {@inheritDoc} */
    @Override
    public boolean awaitExecutionCompletion(long timeoutMillis) throws InterruptedException {
        if (timeoutMillis < 0) {
            throw new IllegalArgumentException("Timeout cannot be negative: " + timeoutMillis);
        }
        if (executionState == ExecutionState.NOT_SUBMITTED || executionState == ExecutionState.EXITED) {
            return true;
        }
        return executionCompletion.await(timeoutMillis, TimeUnit.MILLISECONDS);
    }

    /** {@inheritDoc} */
    @Override
    public boolean cancel() {
        Runnable handler;
        synchronized (this) {
            if (status.isTerminal()) {
                return false;
            }
            // Observe the worker's success reservation under the same monitor that
            // publishes CANCELLED so cancel-versus-success has one terminal winner.
            java.util.function.BooleanSupplier probe = successCommittedProbe;
            if (probe != null && probe.getAsBoolean()) {
                return false;
            }
            status = SessionStatus.CANCELLED;
            metrics.markEnded();
            if (executionState == ExecutionState.NOT_SUBMITTED) {
                terminationDisposition = TerminationDisposition.CANCELLED_BEFORE_START;
            } else if (terminationDisposition == TerminationDisposition.NOT_REQUESTED) {
                terminationDisposition = TerminationDisposition.GRACE_IN_PROGRESS;
            }
            handler = cancellationHandler;
        }

        // Cancellation callbacks and event listeners are external code.
        // A callback failure must not strand waiters after the terminal state
        // transition has already committed.
        Throwable failure = null;
        if (handler != null) {
            try {
                handler.run();
            } catch (Throwable handlerFailure) {
                failure = handlerFailure;
            }
        }
        try {
            signalCompletion();
        } catch (Throwable completionFailure) {
            failure = combineFailures(failure, completionFailure);
        }
        try {
            eventPort.publish(new SessionCancelledEvent(this));
        } catch (Throwable eventFailure) {
            failure = combineFailures(failure, eventFailure);
        }
        rethrowCancellationFailure(failure);
        return true;
    }
    
    /** {@inheritDoc} */
    @Override
    public void awaitCompletion() throws InterruptedException {
        completionLock.lock();
        try {
            while (!status.isTerminal()) {
                completionCondition.await();
            }
        } finally {
            completionLock.unlock();
        }
    }
    
    /** {@inheritDoc} */
    @Override
    public boolean awaitCompletion(long timeoutMillis) throws InterruptedException {
        if (timeoutMillis < 0) {
            throw new IllegalArgumentException("Timeout cannot be negative: " + timeoutMillis);
        }
        
        completionLock.lock();
        try {
            long remainingNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
            while (!status.isTerminal() && remainingNanos > 0) {
                remainingNanos = completionCondition.awaitNanos(remainingNanos);
            }
            return status.isTerminal();
        } finally {
            completionLock.unlock();
        }
    }
    
    /**
     * Marks this session as running and associates it with an execution context.
     * 
     * <p>This method should be called when execution actually starts.
     * Status transitions from PENDING to RUNNING.</p>
     * 
     * @param context the execution context (must not be null)
     * @throws IllegalArgumentException if context is null
     * @throws IllegalStateException if session is not in PENDING state
     */
    public void markRunning(DynamicScopeContext context) {
        if (context == null) {
            throw new IllegalArgumentException("Context cannot be null");
        }
        synchronized (this) {
            if (status != SessionStatus.PENDING) {
                throw new IllegalStateException(
                    "Cannot mark as running from state: " + status);
            }

            validateExecutionContext(context);
            this.context = context;
            this.status = SessionStatus.RUNNING;
        }
        // Subscriber callbacks must not hold the session state monitor.
        eventPort.publish(new SessionStartedEvent(this));
    }
    
    /**
     * Validates every identity the context exposes without requiring legacy
     * DynamicScopeContext implementations to expose an ExecutionOwner.
     */
    private void validateExecutionContext(DynamicScopeContext context) {
        ExecutionOwner contextOwner = context.getExecutionOwner();
        if (contextOwner != null && !executionOwner.equals(contextOwner)) {
            throw new IllegalArgumentException(
                "Context execution owner does not match session execution owner");
        }

        ScraperSession attachedSession = context.getSession();
        if (attachedSession == null) {
            return;
        }
        if (!sessionId.equals(attachedSession.getSessionId())) {
            throw new IllegalArgumentException(
                "Context session does not match the receiving session");
        }
        if (attachedSession instanceof ExecutionTrackedSession
            && !executionOwner.equals(
                ((ExecutionTrackedSession) attachedSession).getExecutionOwner())) {
            throw new IllegalArgumentException(
                "Context tracked-session owner does not match the receiving session");
        }
    }

    /**
     * Marks this session as successfully completed.
     * 
     * <p>Status transitions to COMPLETED and metrics end time is recorded.</p>
     * 
     * @throws IllegalStateException if session is not in RUNNING state
     */
    public void markCompleted() {
        synchronized (this) {
            if (status != SessionStatus.RUNNING) {
                throw new IllegalStateException(
                    "Cannot mark as completed from state: " + status);
            }

            status = SessionStatus.COMPLETED;
            metrics.markEnded();
        }
        signalCompletion();
        eventPort.publish(new SessionCompletedEvent(this));
    }
    
    /**
     * Marks this session as failed due to an error.
     * 
     * <p>Status transitions to FAILED and the error is recorded.
     * If error is null, a generic exception is created.</p>
     * 
     * @param error the error that caused failure (may be null)
     */
    public void markFailed(Throwable error) {
        Throwable failure;
        synchronized (this) {
            if (status.isTerminal()) {
                // Already in terminal state, don't change
                return;
            }

            failure = error != null ? error
                : new RuntimeException("Session failed with unknown error");
            this.error = failure;
            this.status = SessionStatus.FAILED;
            metrics.markEnded();
        }
        signalCompletion();
        eventPort.publish(new SessionFailedEvent(this, failure));
    }
    

    private static Throwable combineFailures(Throwable primary, Throwable secondary) {
        if (primary == null) {
            return secondary;
        }
        if (primary != secondary) {
            primary.addSuppressed(secondary);
        }
        return primary;
    }

    private static void rethrowCancellationFailure(Throwable failure) {
        if (failure instanceof RuntimeException) {
            throw (RuntimeException) failure;
        }
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        if (failure != null) {
            throw new IllegalStateException("Cancellation notification failed", failure);
        }
    }

    /**
     * Signals all threads waiting for completion.
     * Uses the independent completion condition; the session monitor is not required.
     */
    private void signalCompletion() {
        completionLock.lock();
        try {
            completionCondition.signalAll();
        } finally {
            completionLock.unlock();
        }
    }
    
    /** {@inheritDoc} */
    @Override
    public String toString() {
        return "ScraperSession{" +
                "id='" + sessionId + '\'' +
                ", client='" + clientId + '\'' +
                ", status=" + status +
                ", metrics=" + metrics +
                '}';
    }
}

