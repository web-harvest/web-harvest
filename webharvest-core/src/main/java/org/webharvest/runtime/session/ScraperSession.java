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

package org.webharvest.runtime.session;

import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;

/**
 * Represents a single scraper execution session with unique identifier and lifecycle management.
 * 
 * <p>A session encapsulates all state and metadata for one execution of a WebHarvest configuration.
 * Each session has:</p>
 * <ul>
 *   <li>A session identifier (the built-in service uses UUIDs)</li>
 *   <li>An optional client identifier for grouping and lookup, not security isolation</li>
 *   <li>Execution status tracking ({@link SessionStatus})</li>
 *   <li>Performance metrics ({@link SessionMetrics})</li>
 *   <li>Configuration being executed</li>
 *   <li>Runtime execution context</li>
 *   <li>Error information (if failed)</li>
 * </ul>
 * 
 * <h2>Session Lifecycle:</h2>
 * <pre>
 * 1. Session created    → PENDING status
 * 2. Execution starts   → RUNNING status
 * 3. Execution completes → COMPLETED status (success)
 *                       → FAILED status (error)
 *                       → CANCELLED status (cancelled)
 * </pre>
 * 
 * <h3>Usage Example:</h3>
 * <pre>{@code
 * // Execute configuration asynchronously
 * ScraperSession session = webHarvestService.executeAsync(config, clientContext, options);
 * 
 * // Get session identifier for tracking
 * String sessionId = session.getSessionId();
 * System.out.println("Started session: " + sessionId);
 * 
 * // Monitor progress
 * while (session.getStatus() == SessionStatus.RUNNING) {
 *     SessionMetrics metrics = session.getMetrics();
 *     System.out.println("Elapsed: " + metrics.getDuration().getSeconds() + " seconds");
 *     Thread.sleep(1000);
 * }
 * 
 * // Check result
 * if (session.getStatus() == SessionStatus.COMPLETED) {
 *     DynamicScopeContext context = session.getContext();
 *     Variable result = context.getVar("result");
 *     System.out.println("Success: " + result);
 * } else if (session.getStatus() == SessionStatus.FAILED) {
 *     Throwable error = session.getError();
 *     System.err.println("Session failed (error type: "
 *         + (error != null ? error.getClass().getName() : "unknown") + ")");
 *     // Do not log the raw message or Throwable by default: causes may
 *     // contain credentials, URLs, configuration values or payload data.
 * }
 * }</pre>
 * 
 * <h3>Client Association:</h3>
 * <p>The built-in registry can group and list sessions by caller-supplied client ID.
 * This is a lookup/filtering facility only; it does not enforce authorization,
 * tenant isolation, billing, or quotas.</p>
 * 
 * <h3>Thread Safety:</h3>
 * <p>Implementations must be thread-safe. Multiple threads may query session state
 * while execution is in progress.</p>
 * 
 * @author Robert Bala
 * @since 2.2.0
 * @version %I%, %G%
 * @see SessionStatus
 * @see SessionMetrics
 * @see SessionRegistry
 * @see org.webharvest.runtime.service.WebHarvestService
 */
public interface ScraperSession {
    
    /**
     * Returns the unique identifier for this session.
     * 
     * <p>The built-in {@code WebHarvestService} creates UUID identifiers.
     * Custom {@code ScraperSession} implementations are responsible for the
     * uniqueness of identifiers they supply.</p>
     * 
     * @return the session ID (never null)
     */
    String getSessionId();
    
    /**
     * Returns the client identifier associated with this session.
     * 
     * <p>The built-in registry uses client IDs to group and list sessions.
     * A client ID is not an authorization credential and does not isolate tenants.</p>
     * 
     * @return the client ID, or null if not associated with a client
     */
    String getClientId();
    
    /**
     * Returns the current execution status of this session.
     * 
     * @return the current status (never null)
     */
    SessionStatus getStatus();
    
    /**
     * Returns the execution metrics for this session.
     * 
     * <p>The built-in service records session timing. Processed-element, HTTP,
     * and plugin counters change only when explicitly recorded; the built-in runtime
     * does not currently connect those counters to runtime events (see issue #168).</p>
     * 
     * @return the session metrics (never null)
     */
    SessionMetrics getMetrics();
    
    /**
     * Returns the configuration being executed by this session.
     * 
     * @return the configuration (never null)
     */
    Config getConfig();
    
    /**
     * Returns the execution context for this session.
     * 
     * <p>The context contains all variables created during execution.
     * This method returns null until execution has started.</p>
     * 
     * <p><b>Important:</b> Variables are only accessible after plugins
     * have executed. For running sessions, the context reflects the
     * current state up to that point.</p>
     * 
     * @return the execution context, or null if execution hasn't started
     */
    DynamicScopeContext getContext();
    
    /**
     * Returns the original error that caused this session to fail.
     *
     * <p>Only populated if status is {@link SessionStatus#FAILED}. The Throwable
     * may contain sensitive data in its message, cause chain, suppressed
     * exceptions or stack trace. Consumers must not log its message or the raw
     * Throwable by default; use the host's approved, access-controlled
     * diagnostic path for deep failure details.</p>
     *
     * @return the original error, or null if session didn't fail
     */
    Throwable getError();
    
    /**
     * Marks the session as running with the provided execution context.
     * 
     * <p>Transitions session from PENDING to RUNNING status and starts timing metrics.</p>
     * 
     * @param context the execution context
     */
    /**
     * Reaches the next host-controlled safe execution boundary.
     *
     * <p>Legacy sessions may retain the no-op default. Runtime-managed sessions can
     * delegate this checkpoint to a host controller without introducing host or IDE
     * dependencies into Core.</p>
     *
     * @throws InterruptedException when execution is stopped or interrupted while
     *         waiting at a checkpoint
     */
    default void checkpointExecution() throws InterruptedException {
        // Compatibility default for sessions without host execution control.
    }

    /**
     * Binds an optional host-owned execution controller before execution starts.
     *
     * <p>Legacy session implementations may keep the default behavior when no
     * controller is supplied. Implementations that cannot support a non-null
     * controller must reject it explicitly.</p>
     *
     * @param control host execution controller, or {@code null} to leave control unbound
     * @throws UnsupportedOperationException when a non-null controller is not supported
     */
    default void setExecutionControl(ExecutionControl control) {
        if (control != null) {
            throw new UnsupportedOperationException(
                "This session does not support host execution control");
        }
    }

    void markRunning(DynamicScopeContext context);
    
    /**
     * Marks the session as successfully completed.
     * 
     * <p>Transitions session to COMPLETED status and finalizes metrics.</p>
     */
    void markCompleted();
    
    /**
     * Marks the session as failed with the given error.
     * 
     * <p>Transitions session to FAILED status and captures error information.</p>
     * 
     * @param error the error that caused the failure
     */
    void markFailed(Throwable error);
    
    /**
     * Attempts to cancel this session.
     * 
     * <p>Cancellation is best-effort and may not succeed if the session is already
     * in a terminal state. If successful, status transitions to {@link SessionStatus#CANCELLED}.</p>
     * 
     * <p><b>Note:</b> Cancellation is cooperative and depends on the executing
     * plugins checking for interruption. Some long-running operations may take
     * time to respond to cancellation.</p>
     * 
     * @return true if cancellation was initiated; false if session is already terminal
     */
    boolean cancel();
    
    /**
     * Blocks until this session reaches a terminal state.
     * 
     * <p>Convenient method for synchronous waiting. Equivalent to:</p>
     * <pre>{@code
     * while (!session.getStatus().isTerminal()) {
     *     Thread.sleep(100);
     * }
     * }</pre>
     * 
     * @throws InterruptedException if interrupted while waiting
     */
    void awaitCompletion() throws InterruptedException;
    
    /**
     * Blocks until this session reaches a terminal state or timeout expires.
     * 
     * @param timeoutMillis maximum time to wait in milliseconds
     * @return true if session completed within timeout; false if timed out
     * @throws InterruptedException if interrupted while waiting
     * @throws IllegalArgumentException if timeoutMillis is negative
     */
    boolean awaitCompletion(long timeoutMillis) throws InterruptedException;
}






