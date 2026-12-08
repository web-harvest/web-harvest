package org.webharvest.server.manager;

import org.webharvest.runtime.session.ExecutionControl;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionMetrics;
import org.webharvest.runtime.tracking.TokenTracker;
import org.webharvest.runtime.tracking.TokenUsage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Execution job with state management and session tracking.
 * 
 * <p>Enhanced in v2.2 to include:</p>
 * <ul>
 *   <li>ScraperSession for tracking</li>
 *   <li>TokenTracker for resource monitoring</li>
 *   <li>Session metadata</li>
 *   <li>Per-job log storage (Apple HIG - each tab has own logs)</li>
 *   <li>Per-job results storage</li>
 * </ul>
 * 
 * @author Robert Bala
 * @since 2.2.0
 */
public class ExecutionJob implements ExecutionControl {
    
    private final String id;
    private final String configName;
    private final String configXml;
    private volatile String status = "PENDING";
    private volatile int progress = 0;
    private volatile ScraperSession session;  // v2.2: Session tracking
    private volatile TokenTracker tokenTracker;  // v2.2: Token tracking
    
    // v2.2: Execution control flags
    private volatile boolean paused = false;
    private volatile boolean stopped = false;
    private final Object pauseLock = new Object();
    private volatile Thread executionThread;  // For interruption
    private volatile Runnable pauseAcknowledgement;
    
    // v2.2: Per-job storage (Apple HIG - each document has own state)
    private final List<LogEntry> logs = new CopyOnWriteArrayList<>();
    private final Map<String, String> results = new ConcurrentHashMap<>();
    private volatile String lastMessage = "";
    
    /**
     * Creates an execution job for a submitted configuration.
     *
     * @param id unique execution identifier
     * @param configName display name of the configuration
     * @param configXml XML configuration to execute
     */
    public ExecutionJob(String id, String configName, String configXml) {
        this.id = id;
        this.configName = configName;
        this.configXml = configXml;
    }
    
    /**
     * Returns the unique identifier assigned to this execution.
     *
     * @return execution identifier
     */
    public String getId() {
        return id;
    }
    
    /**
     * Returns the display name of the submitted configuration.
     *
     * @return configuration name
     */
    public String getConfigName() {
        return configName;
    }
    
    /**
     * Returns the XML configuration submitted for this execution.
     *
     * @return configuration XML
     */
    public String getConfigXml() {
        return configXml;
    }
    
    /**
     * Returns the current execution status label.
     *
     * @return current status, such as {@code PENDING}, {@code RUNNING}, {@code PAUSED},
     *         {@code STOPPED} or a terminal result
     */
    public String getStatus() {
        return status;
    }
    
    /**
     * Updates the status label for this execution.
     *
     * @param status new execution status
     */
    public void setStatus(String status) {
        this.status = status;
    }
    
    /**
     * Returns the most recently recorded execution progress value.
     *
     * @return recorded progress value
     */
    public int getProgress() {
        return progress;
    }
    
    /**
     * Records the current execution progress value.
     *
     * @param progress progress value supplied by the execution worker
     */
    public void setProgress(int progress) {
        this.progress = progress;
    }
    
    // v2.2: Session management
    
    /**
     * Returns the scraper session associated with this job, if one has been created.
     *
     * @return associated session, or {@code null} when the job has no session
     */
    public ScraperSession getSession() {
        return session;
    }
    
    /**
     * Associates the scraper session created for this execution with the job.
     *
     * @param session session to associate; may be {@code null} to clear the reference
     */
    public void setSession(ScraperSession session) {
        this.session = session;
    }
    
    /**
     * Returns the resource-usage tracker associated with this job, if configured.
     *
     * @return token tracker, or {@code null} when tracking is not configured
     */
    public TokenTracker getTokenTracker() {
        return tokenTracker;
    }
    
    /**
     * Associates a resource-usage tracker with this job.
     *
     * @param tokenTracker tracker to associate; may be {@code null} to clear the reference
     */
    public void setTokenTracker(TokenTracker tokenTracker) {
        this.tokenTracker = tokenTracker;
    }
    
    /**
     * Returns session metadata as formatted string for logging.
     *
     * @return formatted session metadata, or {@code No session} when no session is attached
     */
    public String getSessionInfo() {
        if (session == null) {
            return "No session";
        }
        
        SessionMetrics metrics = session.getMetrics();
        return String.format("Session[id=%s, client=%s, duration=%s, elements=%d]",
            session.getSessionId().substring(0, 8) + "...",
            session.getClientId(),
            metrics.getDuration(),
            metrics.getProcessedElements());
    }
    
    /**
     * Returns token usage as formatted string for logging.
     *
     * @return formatted token usage, or {@code Tokens: not tracked} when no tracker is attached
     */
    public String getTokenUsageInfo() {
        if (tokenTracker == null) {
            return "Tokens: not tracked";
        }
        
        TokenUsage usage = tokenTracker.getUsage();
        return String.format("Tokens[HTTP: %d req, %d bytes, CPU: %dms, Mem: %d bytes]",
            usage.getHttpRequests(),
            usage.getHttpBytes(),
            usage.getCpuTimeMillis(),
            usage.getMemoryPeakBytes());
    }
    
    // v2.2: Log storage (Apple HIG - each tab keeps its own logs)
    
    /**
     * Appends a timestamped log entry to this job's log history.
     *
     * @param level severity label for the entry
     * @param message log message text
     */
    public void addLog(String level, String message) {
        logs.add(new LogEntry(level, message));
    }
    
    /**
     * Returns a snapshot of all log entries recorded for this job.
     *
     * @return a new list containing the current log entries
     */
    public List<LogEntry> getAllLogs() {
        return new ArrayList<>(logs);
    }
    
    /**
     * Returns the number of log entries currently stored for this job.
     *
     * @return number of stored log entries
     */
    public int getLogCount() {
        return logs.size();
    }
    
    // v2.2: Results storage
    
    /**
     * Replaces the result map with the supplied values; a null argument clears it.
     *
     * @param results result values to copy into this job
     */
    public void setResults(Map<String, String> results) {
        this.results.clear();
        if (results != null) {
            this.results.putAll(results);
        }
    }
    
    /**
     * Returns a copy of the result values currently stored for this job.
     *
     * @return independent map containing the current results
     */
    public Map<String, String> getResults() {
        return new ConcurrentHashMap<>(results);
    }
    
    /**
     * Stores the latest status or execution message for this job.
     *
     * @param message latest message text
     */
    public void setLastMessage(String message) {
        this.lastMessage = message;
    }
    
    /**
     * Returns the latest status or execution message stored for this job.
     *
     * @return latest message text
     */
    public String getLastMessage() {
        return lastMessage;
    }
    
    // ========== Execution Control (v2.2.0) ==========
    
    /**
     * Requests that execution pause at its next safe Core checkpoint.
     * The status becomes {@code PAUSED} only after the worker acknowledges the wait.
     *
     * @since 2.2.0
     */
    public void pause() {
        requestPause();
    }

    /**
     * Atomically requests a pause unless the job is stopped or already paused.
     *
     * @return {@code true} when a new pause request was accepted
     */
    public boolean requestPause() {
        synchronized (pauseLock) {
            if (stopped || paused) {
                return false;
            }
            paused = true;
            status = "PAUSE_REQUESTED";
            return true;
        }
    }

    /**
     * Installs the callback used to publish an acknowledged pause to the host.
     *
     * @param acknowledgement callback invoked when the worker enters the paused wait
     */
    public void setPauseAcknowledgement(Runnable acknowledgement) {
        this.pauseAcknowledgement = acknowledgement;
    }
    
    /**
     * Resumes paused execution.
     * 
     * @since 2.2.0
     */
    public void resume() {
        requestResume();
    }

    /**
     * Atomically resumes a pending or acknowledged pause request.
     *
     * @return {@code true} when the pending pause was cleared
     */
    public boolean requestResume() {
        return requestResume(() -> { });
    }

    /**
     * Resumes paused execution only after the supplied callback has published the
     * running transition to the host.
     *
     * <p>The callback runs while the pause lock is held and before the worker is
     * notified. This keeps the worker at its checkpoint until the RUNNING event
     * has been published. If publication fails, the previous state is restored
     * and the worker remains paused.</p>
     *
     * @param beforeWorkerRelease callback that publishes the accepted resume
     * @return {@code true} when the pending pause was cleared
     */
    boolean requestResume(Runnable beforeWorkerRelease) {
        java.util.Objects.requireNonNull(beforeWorkerRelease, "beforeWorkerRelease");
        synchronized (pauseLock) {
            if (!paused || stopped) {
                return false;
            }
            String previousStatus = status;
            status = "RUNNING";
            try {
                beforeWorkerRelease.run();
            } catch (RuntimeException | Error failure) {
                status = previousStatus;
                throw failure;
            }
            paused = false;
            pauseLock.notifyAll();
            return true;
        }
    }
    
    /**
     * Stops execution (cannot resume).
     * 
     * @since 2.2.0
     */
    public void stop() {
        synchronized (pauseLock) {
            stopped = true;
            paused = false;
            status = "STOPPED";
            pauseLock.notifyAll();
        }
        // Interrupt in-flight blocking work and preserve the stop request at checkpoints.
        Thread worker = executionThread;
        if (worker != null) {
            worker.interrupt();
        }
    }
    
    /**
     * Sets the execution thread (for interruption on stop).
     * 
     * @param thread the execution thread
     * @since 2.2.0
     */
    public void setExecutionThread(Thread thread) {
        this.executionThread = thread;
    }
    
    /**
     * Waits at a safe execution boundary until the job is resumed or stopped.
     *
     * @throws InterruptedException when the job is stopped or the worker is interrupted
     */
    @Override
    public void checkpoint() throws InterruptedException {
        synchronized (pauseLock) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Execution checkpoint interrupted");
            }
            if (stopped) {
                throw new InterruptedException("Execution stopped");
            }
            if (!paused) {
                return;
            }

            status = "PAUSED";
            Runnable acknowledgement = pauseAcknowledgement;
            if (acknowledgement != null) {
                acknowledgement.run();
            }
            while (paused && !stopped) {
                try {
                    pauseLock.wait();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw interrupted;
                }
            }
            if (stopped) {
                throw new InterruptedException("Execution stopped while paused");
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Execution checkpoint interrupted");
            }
        }
    }

    /**
     * Legacy compatibility bridge for callers that still poll for stop state.
     * New Core dispatch uses the session-bound {@link #checkpoint()} contract.
     *
     * @return {@code true} when execution was stopped or interrupted
     * @deprecated use the session-bound execution checkpoint
     */
    @Deprecated
    public boolean checkPauseOrStop() {
        try {
            checkpoint();
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return true;
        }
    }
    
    /**
     * Returns whether execution is currently paused.
     * 
     * @return true if paused
     * @since 2.2.0
     */
    public boolean isPaused() {
        return paused;
    }
    
    /**
     * Returns whether execution has been stopped.
     * 
     * @return true if stopped
     * @since 2.2.0
     */
    public boolean isStopped() {
        return stopped;
    }
}

