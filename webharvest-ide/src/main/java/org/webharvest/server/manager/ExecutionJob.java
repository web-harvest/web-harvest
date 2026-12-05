package org.webharvest.server.manager;

import org.webharvest.runtime.ExecutionControl;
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
    private volatile boolean pauseRequested = false;
    private volatile boolean paused = false;
    private volatile boolean stopped = false;
    private final Object pauseLock = new Object();
    private volatile Thread executionThread;  // For interruption
    private volatile Runnable pauseAcknowledgedListener;
    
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
     * @return current status, such as {@code PENDING}, {@code RUNNING},
     *         {@code PAUSE_REQUESTED}, {@code PAUSED}, {@code STOPPED} or a terminal result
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
    
    // ========== Cooperative Execution Control ==========

    /**
     * Requests a pause at the next cooperative execution checkpoint.
     *
     * <p>The job remains {@code PAUSE_REQUESTED} until the execution thread reaches
     * a checkpoint and acknowledges the pause. An in-flight plugin operation is
     * not suspended.</p>
     */
    public void pause() {
        synchronized (pauseLock) {
            if (stopped || pauseRequested) {
                return;
            }
            pauseRequested = true;
            status = "PAUSE_REQUESTED";
        }
    }

    /**
     * Resumes execution or cancels a pause request that has not reached a checkpoint.
     */
    public void resume() {
        synchronized (pauseLock) {
            if (stopped) {
                return;
            }
            pauseRequested = false;
            paused = false;
            status = "RUNNING";
            pauseLock.notifyAll();
        }
    }

    /**
     * Stops execution, wakes a paused checkpoint and interrupts in-flight interruptible work.
     */
    public void stop() {
        final Thread thread;
        synchronized (pauseLock) {
            stopped = true;
            pauseRequested = false;
            paused = false;
            status = "STOPPED";
            pauseLock.notifyAll();
            thread = executionThread;
        }
        if (thread != null) {
            thread.interrupt();
        }
    }

    /**
     * Sets the execution thread so a stop request can interrupt it.
     *
     * @param thread execution worker thread
     */
    public void setExecutionThread(Thread thread) {
        this.executionThread = thread;
    }

    /**
     * Registers the callback that publishes the acknowledged PAUSED transition.
     *
     * @param listener callback invoked after a checkpoint acknowledges a pause
     */
    public void setPauseAcknowledgedListener(Runnable listener) {
        this.pauseAcknowledgedListener = listener;
    }

    /**
     * Blocks at a safe execution boundary while a pause is requested.
     *
     * @throws InterruptedException when execution is stopped or interrupted
     */
    @Override
    public void checkpoint() throws InterruptedException {
        synchronized (pauseLock) {
            if (stopped) {
                throw new InterruptedException("Execution was stopped");
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Execution thread was interrupted");
            }
            if (!pauseRequested) {
                return;
            }

            paused = true;
            status = "PAUSED";
            pauseLock.notifyAll();

            // Serialize the acknowledgement with resume so PAUSED cannot arrive after RUNNING.
            Runnable listener = pauseAcknowledgedListener;
            if (listener != null) {
                try {
                    listener.run();
                } catch (RuntimeException listenerFailure) {
                    addLog("WARN", "Failed to publish pause acknowledgement: " + listenerFailure.getMessage());
                }
            }

            while (pauseRequested && !stopped) {
                try {
                    pauseLock.wait();
                } catch (InterruptedException interruption) {
                    paused = false;
                    if (!stopped) {
                        status = "RUNNING";
                    }
                    Thread.currentThread().interrupt();
                    throw interruption;
                }
            }

            paused = false;
            if (stopped) {
                Thread.currentThread().interrupt();
                throw new InterruptedException("Execution was stopped while paused");
            }
            if (Thread.currentThread().isInterrupted()) {
                status = "RUNNING";
                throw new InterruptedException("Execution was interrupted while paused");
            }
            status = "RUNNING";
        }
    }

    /**
     * Legacy boolean checkpoint retained for existing IDE integrations.
     *
     * @return true when execution has been stopped or interrupted
     * @deprecated Core execution uses {@link #checkpoint()} through {@link ExecutionControl}
     */
    @Deprecated
    public boolean checkPauseOrStop() {
        try {
            checkpoint();
            return stopped;
        } catch (InterruptedException interruption) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    /**
     * Returns whether the execution thread has acknowledged a pause.
     *
     * @return true only while the worker is blocked at a checkpoint
     */
    public boolean isPaused() {
        return paused;
    }

    /**
     * Returns whether a pause is pending or has been acknowledged.
     *
     * @return true while a pause request is active
     */
    public boolean isPauseRequested() {
        return pauseRequested;
    }

    /**
     * Returns whether execution has been stopped.
     *
     * @return true when stop has been requested
     */
    public boolean isStopped() {
        return stopped;
    }
}

