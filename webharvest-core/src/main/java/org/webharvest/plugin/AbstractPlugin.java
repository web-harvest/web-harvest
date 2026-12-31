/*
 * Copyright (c) 2006-2025 the original author or authors.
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
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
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

package org.webharvest.plugin;

import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.runtime.registry.QualifiedDispatchRejectedException;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.session.events.PluginExecutionStartedEvent;
import org.webharvest.runtime.session.events.PluginExecutionCompletedEvent;
import org.webharvest.runtime.session.events.PluginExecutionFailedEvent;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


/**
 * Abstract base class for all WebHarvest plugins.
 * Provides common functionality and template methods for plugin lifecycle management.
 * 
 * <p>
 * This class implements the Template Method pattern, defining the common execution flow
 * while allowing subclasses to implement specific behavior through abstract methods.
 * </p>
 * 
 * @author Robert Bala
 * @since 2.1.0
 */
public abstract class AbstractPlugin implements Plugin {

    /** Logger shared by plugin implementations for diagnostic messages. */
    protected static final Logger LOGGER = LoggerFactory.getLogger(AbstractPlugin.class);

    private boolean initialized = false;
    private boolean disposed;
    private PluginConfiguration configuration;
    private Plugin parentPlugin;
    private int runningLevel = 1;

    /** Optional host construction adapter; plain-Java execution leaves this unset. */
    private PluginConstructionPort pluginConstructionPort;

    /**
     * Supplies the optional host construction adapter without coupling Core to
     * the host's dependency-injection framework.
     *
     * @param constructionPort host-owned plugin construction adapter
     */
    public final void setPluginConstructionPortIfAbsent(PluginConstructionPort constructionPort) {
        if (pluginConstructionPort == null) {
            pluginConstructionPort = java.util.Objects.requireNonNull(
                constructionPort, "Plugin construction port cannot be null");
        }
    }

    /**
     * Creates a child executor bound to this plugin's runtime-owned construction providers.
     *
     * @param context active execution context
     * @return executor that preserves this plugin's runtime composition for nested children
     */
    protected final DefaultPluginBodyExecutor createBodyExecutor(DynamicScopeContext context) {
        return DefaultPluginBodyExecutor.forContext(context, pluginConstructionPort);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void initialize(PluginConfiguration configuration) throws PluginException {
        if (disposed) {
            throw new PluginException("Plugin has already been disposed");
        }
        if (initialized) {
            throw new PluginException("Plugin is already initialized");
        }
        
        if (configuration == null) {
            throw new PluginException("Configuration cannot be null");
        }
        
        this.configuration = configuration;
        
        try {
            doInitialize(configuration);
            this.initialized = true;
        } catch (org.webharvest.plugin.exceptions.PluginValidationException e) {
            // Configuration errors must remain distinguishable so callers can fail hard.
            throw e;
        } catch (Exception e) {
            throw new PluginException("Failed to initialize plugin: " + e.getMessage(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final Variable execute(DynamicScopeContext context) throws InterruptedException {
        if (!initialized) {
            throw new IllegalStateException("Plugin must be initialized before execution");
        }
        
        if (context == null) {
            throw new IllegalArgumentException("Context cannot be null");
        }

        if (!SessionPluginInvocationBudget.admitForExecution(context)) {
            return EmptyVariable.INSTANCE;
        }
        
        // Bug #24: Event Sourcing - Get event port and Session from context
        final RuntimeEventPort eventPort = context.getEventPort();
        final ScraperSession session = context.getSession();
        final String pluginName = configuration != null ? configuration.getElementName() : getClass().getSimpleName();
        final long startTimeMs = System.currentTimeMillis();
        
        // Bug #24: Publish PluginExecutionStartedEvent
        if (eventPort != null && session != null) {
            try {
                eventPort.publish(new PluginExecutionStartedEvent(session, pluginName, getClass()));
            } catch (Exception eventEx) {
                LOGGER.warn("Failed to publish PluginExecutionStartedEvent: {}", eventEx.getMessage());
                // Don't fail execution due to event publishing error
            }
        }
        
        // Bug #5 Fix: Wrap execution in try-finally to ensure cleanup always runs
        Variable result = null;
        Throwable executionError = null;
        boolean cleanupOnlyFailure = false;
        try {
            result = doExecute(context);
        } catch (ScraperExecutionExitException e) {
            // A requested scraper exit is control flow, not a plugin failure.
            executionError = e;
            throw e;
        } catch (Exception e) {
            ScraperExecutionExitException executionExit = findExecutionExitSignal(e);
            if (executionExit != null) {
                executionError = executionExit;
                throw executionExit;
            }
            InterruptedException interruption = findInterruptionCause(e);
            if (interruption != null || Thread.currentThread().isInterrupted()) {
                if (interruption == null) {
                    interruption = new InterruptedException("Plugin execution interrupted");
                }
                executionError = interruption;
                Thread.currentThread().interrupt();
                throw interruption;
            }
            executionError = e;
            throw new RuntimeException("Plugin execution failed: " + e.getMessage(), e);
        } catch (Error e) {
            executionError = e;
            throw e;
        } finally {
            // A nested plugin may already have restored the interrupt flag.
            // Clear it while this lifecycle performs its own cleanup, then restore it below.
            final boolean restoreInterrupt = executionError instanceof InterruptedException;
            if (restoreInterrupt) {
                Thread.interrupted();
            }

            try {
                // Preserve the execution outcome and retain cleanup failures
                // as suppressed evidence. Cleanup failure after successful
                // execution is itself a failed plugin execution.
                try {
                    doExecutionCleanup();
                } catch (RuntimeException | Error cleanupEx) {
                    if (executionError == null) {
                        executionError = cleanupEx;
                        cleanupOnlyFailure = true;
                    } else if (executionError != cleanupEx) {
                        executionError.addSuppressed(cleanupEx);
                        LOGGER.warn("Cleanup failed for plugin {}; attached to the primary execution failure",
                            getClass().getSimpleName(), cleanupEx);
                    }
                }

                // Publish one terminal failure only after cleanup has completed,
                // so observers receive the same primary throwable (including any
                // suppressed cleanup failure) that the caller will observe.
                if (executionError != null
                        && !(executionError instanceof ScraperExecutionExitException)
                        && eventPort != null && session != null) {
                    try {
                        long executionTimeMs = System.currentTimeMillis() - startTimeMs;
                        eventPort.publish(new PluginExecutionFailedEvent(
                            session, pluginName, getClass(), executionTimeMs, executionError));
                        session.getMetrics().recordPluginExecution(pluginName, executionTimeMs);
                    } catch (RuntimeException | Error reportingFailure) {
                        if (executionError != reportingFailure) {
                            executionError.addSuppressed(reportingFailure);
                        }
                        LOGGER.warn("Failed to publish PluginExecutionFailedEvent for plugin {}",
                            getClass().getSimpleName(), reportingFailure);
                    }
                }

                if (cleanupOnlyFailure) {
                    if (executionError instanceof RuntimeException) {
                        throw (RuntimeException) executionError;
                    }
                    throw (Error) executionError;
                }
            } finally {
                // Always restore cancellation state, even when cleanup fails.
                if (restoreInterrupt) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        // Completion is observable only after plugin cleanup succeeds.
        if (eventPort != null && session != null) {
            try {
                long executionTimeMs = System.currentTimeMillis() - startTimeMs;
                eventPort.publish(new PluginExecutionCompletedEvent(
                    session, pluginName, getClass(), executionTimeMs, result));

                // Record metrics
                session.getMetrics().recordPluginExecution(pluginName, executionTimeMs);
            } catch (Exception eventEx) {
                LOGGER.warn("Failed to publish PluginExecutionCompletedEvent: {}", eventEx.getMessage());
            }
        }
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void validateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        doValidateConfiguration(configuration);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void cleanup() {
        if (disposed) {
            return;
        }
        // Disposal is terminal even when the hook fails; a failed close is not retried.
        disposed = true;
        try {
            doDispose();
        } finally {
            initialized = false;
            configuration = null;
        }
    }

    // v2.2.x ULTRA-LEAN: Removed getElementDef/setElementDef
    // Old architecture methods eliminated

    /**
     * {@inheritDoc}
     */
    @Override
    public Plugin getParentPlugin() {
        return parentPlugin;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setParentPlugin(Plugin parentPlugin) {
        this.parentPlugin = parentPlugin;
        if (parentPlugin != null) {
            this.runningLevel = parentPlugin.getRunningLevel() + 1;
        } else {
            this.runningLevel = 1;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getRunningLevel() {
        return runningLevel;
    }

    /**
     * Gets the plugin configuration.
     * 
     * @return the configuration
     */
    protected PluginConfiguration getConfiguration() {
        return configuration;
    }

    /**
     * Template method for plugin-specific initialization.
     * Subclasses should override this method to implement their initialization logic.
     * 
     * @param configuration the plugin configuration
     * @throws PluginException if initialization fails
     */
    protected abstract void doInitialize(PluginConfiguration configuration) throws PluginException;

    /**
     * Template method for plugin-specific execution.
     * Subclasses must implement this method to define their execution behavior.
     * 
     * @param context the execution context
     * @return the execution result
     * @throws InterruptedException if execution is interrupted
     */
    protected abstract Variable doExecute(DynamicScopeContext context) throws InterruptedException;

    /**
     * Template method for plugin-specific configuration validation.
     * Subclasses should override this method to implement their validation logic.
     * 
     * @param configuration the configuration to validate
     * @throws PluginValidationException if validation fails
     */
    protected abstract void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException;

    /**
     * Per-execution cleanup hook. It runs once after every execute attempt,
     * including failed and interrupted attempts. Existing subclasses may keep
     * overriding this transition hook.
     */
    protected void doCleanup() {
        // Default implementation does nothing
    }

    /**
     * Named per-execution cleanup phase. The default delegates to the legacy
     * {@link #doCleanup()} hook so existing plugins retain their execution semantics.
     */
    protected void doExecutionCleanup() {
        doCleanup();
    }

    /**
     * Final-disposal hook invoked once by {@link #cleanup()} after the owning
     * plugin-instance lease closes. It is also invoked after partial initialization.
     */
    protected void doDispose() {
        // Default implementation owns no final-disposal resources.
    }

    /**
     * Executes the body content of this plugin.
     * v2.2.x ULTRA-LEAN: Uses PluginBodyExecutor with PluginConfiguration.getChildren().
     * Falls back to old architecture for backward compatibility.
     * 
     * @param context the execution context
     * @return the result of executing the body content
     * @throws InterruptedException if execution is interrupted
     */
    protected Variable executeBody(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("AbstractPlugin.executeBody() called for plugin: {}", getClass().getSimpleName());
        
        // Null safety
        if (context == null) {
            LOGGER.warn("Context is null in executeBody()");
            return EmptyVariable.INSTANCE;
        }
        if (context.getSession() != null) {
            context.getSession().checkpointExecution();
        }
        
        // v2.2.x ULTRA-LEAN: Use PluginBodyExecutor with PluginConfiguration.getChildren()
        if (configuration != null && Boolean.TRUE.equals(configuration.hasChildren())) {
            LOGGER.debug("Using ULTRA-LEAN architecture: PluginBodyExecutor with {} children", configuration.getChildren().size());
            try {
                PluginBodyExecutor executor = createBodyExecutor(context);
                return executor.executeBody(configuration, context);
            } catch (ScraperExecutionExitException e) {
                throw e;
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                rethrowControlFlowIfPresent(e);
                if (QualifiedDispatchRejectedException.isQualifiedDispatchRejection(e)
                        || isIncludeExecutionFailure(e)
                        || shouldPropagateBodyExecutionFailures()) {
                    throw e;
                }
                LOGGER.error("PluginBodyExecutor failed: {}", e.getMessage(), e);
                return EmptyVariable.INSTANCE;
            }
        }
        
        LOGGER.debug("No body content to execute (no children)");
        return EmptyVariable.INSTANCE;
    }

    /**
     * Allows control-flow plugins to receive body execution failures instead of
     * applying the default best-effort sibling execution policy.
     *
     * @return true when body execution failures must propagate to the plugin
     */
    protected boolean shouldPropagateBodyExecutionFailures() {
        return false;
    }

    /**
     * Rethrows cancellation and scraper-exit control flow even when a plugin or
     * provider has wrapped the original signal in one or more exception causes.
     *
     * @param failure failure caught at a plugin/body boundary
     * @throws InterruptedException when interruption is present in the cause chain
     */
    protected static void rethrowControlFlowIfPresent(Throwable failure) throws InterruptedException {
        ScraperExecutionExitException executionExit = findExecutionExitSignal(failure);
        if (executionExit != null) {
            throw executionExit;
        }
        InterruptedException interruption = findInterruptionCause(failure);
        if (interruption != null) {
            Thread.currentThread().interrupt();
            throw interruption;
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Plugin execution interrupted");
        }
    }

    /**
     * Finds the original scraper-exit signal anywhere in a wrapped cause chain.
     *
     * @param failure failure whose cause chain is inspected
     * @return the original scraper-exit signal, or {@code null} when absent
     */
    protected static ScraperExecutionExitException findExecutionExitSignal(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof ScraperExecutionExitException) {
                return (ScraperExecutionExitException) current;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                break;
            }
            current = cause;
        }
        return null;
    }

    /**
     * Finds the original interruption anywhere in a wrapped cause chain.
     *
     * @param failure failure whose cause chain is inspected
     * @return the original interruption, or {@code null} when absent
     */
    protected static InterruptedException findInterruptionCause(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof InterruptedException) {
                return (InterruptedException) current;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                break;
            }
            current = cause;
        }
        return null;
    }

    private boolean isIncludeExecutionFailure(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof org.webharvest.plugin.exceptions.IncludeExecutionException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /**
     * Executes plugin body and extracts text content only (v2.2.x).
     * This method uses the new architecture (PluginBodyExecutor) with fallback to old architecture.
     * 
     * @param context the execution context
     * @return the text content from body execution
     * @throws InterruptedException if execution is interrupted
     * @since 2.2.0
     */
    protected Variable getBodyTextContent(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("AbstractPlugin.getBodyTextContent() called for plugin: {}", getClass().getSimpleName());
        
        // Null safety
        if (context == null) {
            LOGGER.warn("Context is null in getBodyTextContent()");
            return EmptyVariable.INSTANCE;
        }
        
        // v2.2.x CRITICAL FIX: Check _textContent FIRST before checking children!
        // StreamingXmlParser sets _textContent for text-only elements
        if (configuration != null) {
            String textContent = configuration.getProperty("_textContent");
            if (textContent != null && !textContent.trim().isEmpty()) {
                LOGGER.debug("AbstractPlugin.getBodyTextContent: Found _textContent: '{}'", textContent);
                // Apply template interpolation if BaseTemplater is available
                if (context.getScriptEngineFactory() != null) {
                    return org.webharvest.runtime.templaters.BaseTemplater.evaluateToVariable(
                        textContent, context.getScriptingLanguage(), context);
                } else {
                    return new NodeVariable(textContent);
                }
            }
        }
        
        // v2.2.x ULTRA-LEAN: Use PluginBodyExecutor with PluginConfiguration.getChildren()
        if (configuration != null && Boolean.TRUE.equals(configuration.hasChildren())) {
            LOGGER.debug("Using ULTRA-LEAN architecture: PluginBodyExecutor.getBodyTextContent() with {} children", 
                        configuration.getChildren().size());
            try {
                PluginBodyExecutor executor = createBodyExecutor(context);
                return executor.getBodyTextContent(configuration, context);
            } catch (ScraperExecutionExitException e) {
                throw e;
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                rethrowControlFlowIfPresent(e);
                if (isIncludeExecutionFailure(e)) {
                    throw e;
                }
                LOGGER.error("PluginBodyExecutor.getBodyTextContent() failed: {}", e.getMessage(), e);
                return EmptyVariable.INSTANCE;
            }
        }
        
        LOGGER.debug("No body text content to extract (no _textContent and no children)");
        return EmptyVariable.INSTANCE;
    }
}