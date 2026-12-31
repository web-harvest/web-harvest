/*  Copyright (c) 2006-2026, Robert Bala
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
package org.webharvest.plugin;

import org.webharvest.exception.ScraperExecutionExitException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.PluginInstanceLease;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;

/**
 * Default implementation of PluginBodyExecutor for new architecture (v2.2.x).
 *
 * <p>This implementation uses PluginConfiguration.getChildren() to execute child plugins
 * without relying on the old IElementDef/Processor architecture.</p>
 *
 * <p>When constructed with a {@link RuntimePluginFactory}, or when
 * {@link #forContext(DynamicScopeContext)} resolves a context-bound factory, child
 * plugins are created exclusively through that factory and its pinned dispatch
 * generation. The runtime-aware path never consults {@link CorePluginRegistry} or
 * process-global injector state.</p>
 *
 * <p>The no-argument constructor remains an explicit legacy compatibility adapter that
 * uses the process-global plugin registry and reflective construction. Hosts that require
 * Guice-managed child plugins must provide their own injector provider explicitly.</p>
 *
 * @author Robert Bala
 * @since 2.2.0
 */
public class DefaultPluginBodyExecutor implements PluginBodyExecutor {

    private static final Logger LOGGER = LoggerFactory.getLogger(DefaultPluginBodyExecutor.class);

    /** Internal marker identifying an Else paired with an adjacent sibling If. */
    public static final String SYNTHETIC_SIBLING_ELSE_PROPERTY = "__webharvest.runtime.siblingElse";

    private final RuntimePluginFactory pluginFactory;

    private final PluginConstructionPort constructionPort;

    /**
     * Creates a legacy compatibility executor that resolves children through the
     * process-global registry and reflective construction without a global injector.
     */
    public DefaultPluginBodyExecutor() {
        this(null, null);
    }

    /**
     * Creates an executor that constructs children exclusively through
     * {@code pluginFactory}.
     *
     * @param pluginFactory runtime-owned factory; when {@code null}, the legacy
     *        global registry and reflective construction path is used
     */
    public DefaultPluginBodyExecutor(RuntimePluginFactory pluginFactory) {
        this(pluginFactory, null);
    }

    /**
     * Creates an executor with an optional runtime-owned factory and host construction port.
     *
     * @param pluginFactory runtime-owned factory; when {@code null}, the legacy registry path is used
     * @param constructionPort optional framework-neutral host construction adapter
     */
    public DefaultPluginBodyExecutor(RuntimePluginFactory pluginFactory,
                                     PluginConstructionPort constructionPort) {
        this.pluginFactory = pluginFactory;
        this.constructionPort = constructionPort;
    }

    /**
     * Returns an executor bound to the factory installed on {@code context}, or a
     * legacy executor when no runtime factory is bound.
     *
     * @param context execution context that may carry a runtime plugin factory
     * @return body executor for nested plugin construction
     */
    public static DefaultPluginBodyExecutor forContext(DynamicScopeContext context) {
        return forContext(context, null);
    }

    /**
     * Returns an executor bound to the context factory and optional host construction port.
     *
     * @param context execution context that may carry a runtime plugin factory
     * @param constructionPort optional framework-neutral host construction adapter
     * @return body executor for nested plugin construction
     */
    public static DefaultPluginBodyExecutor forContext(
            DynamicScopeContext context, PluginConstructionPort constructionPort) {
        RuntimePluginFactory factory = context != null ? context.getPluginFactory() : null;
        return new DefaultPluginBodyExecutor(factory, constructionPort);
    }

    /**
     * Returns the runtime-owned factory used by this executor, when present.
     *
     * @return plugin factory, or {@code null} for the legacy compatibility path
     */
    public RuntimePluginFactory getPluginFactory() {
        return pluginFactory;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Variable executeBody(PluginConfiguration config, DynamicScopeContext context)
            throws InterruptedException {

        if (config == null || !config.hasChildren()) {
            LOGGER.debug("No children to execute in configuration");
            return EmptyVariable.INSTANCE;
        }

        if ("try".equals(config.getElementName())) {
            return executeTryChildren(config.getChildren(), context);
        }

        return executeChildren(config.getChildren(), context);
    }

    /**
     * Executes a Try body with fail-fast semantics and dispatches an ordinary
     * runtime failure to its optional Catch child. Other plugin bodies retain
     * the historical best-effort sibling execution policy.
     *
     * @param children ordered Try children
     * @param context execution context
     * @return the Try body result or the Catch body result
     * @throws InterruptedException if execution is interrupted
     */
    private Variable executeTryChildren(
            List<PluginConfiguration> children, DynamicScopeContext context) throws InterruptedException {
        final List<PluginConfiguration> tryBody = new ArrayList<>();
        PluginConfiguration catchConfiguration = null;

        if (children != null) {
            for (int i = 0; i < children.size(); i++) {
                PluginConfiguration child = children.get(i);
                if ("catch".equals(child.getElementName())) {
                    if (catchConfiguration != null) {
                        throw new IllegalArgumentException("A Try block can contain at most one Catch block");
                    }
                    if (i != children.size() - 1) {
                        throw new IllegalArgumentException("The Catch block must be the final child of Try");
                    }
                    catchConfiguration = child;
                } else {
                    tryBody.add(child);
                }
            }
        }

        // Validate sibling If/Else pairs before executing any Try body child.
        validateSiblingElsePairs(tryBody);

        // Preserve an enclosing Try's error context when Try blocks are nested.
        final Variable previousError = context.getVar("error");
        final Variable previousErrorType = context.getVar("errorType");

        context.setLocalVar("error", EmptyVariable.INSTANCE);
        context.setLocalVar("errorType", EmptyVariable.INSTANCE);

        boolean bodyFailed = false;
        try {
            try {
                return executeChildrenInternal(tryBody, context, true);
            } catch (ScraperExecutionExitException e) {
                // Requested exit is control flow and must bypass Catch.
                throw e;
            } catch (InterruptedException e) {
                // Cancellation is not an application failure and must bypass Catch.
                throw e;
            } catch (Exception e) {
                AbstractPlugin.rethrowControlFlowIfPresent(e);
                if (isIncludeExecutionFailure(e) || isPluginValidationFailure(e)) {
                    throw e;
                }

                bodyFailed = true;
                Throwable rootCause = getRootCause(e);
                String message = e.getMessage();
                if (message == null || message.trim().isEmpty()) {
                    message = rootCause.getMessage();
                }
                if (message == null || message.trim().isEmpty()) {
                    message = rootCause.getClass().getSimpleName();
                }

                NodeVariable errorValue = new NodeVariable(message);
                NodeVariable errorTypeValue = new NodeVariable(rootCause.getClass().getSimpleName());
                context.setLocalVar("error", errorValue);
                context.setLocalVar("errorType", errorTypeValue);

                if (catchConfiguration == null) {
                    // Preserve the historical optional-Catch behavior: record the
                    // failure and return an empty result when no handler is present.
                    return EmptyVariable.INSTANCE;
                }

                // Catch runs outside the guarded Try body. A failure in the handler
                // must propagate and must not recursively re-enter the same Catch.
                return executeChildPlugin(catchConfiguration, context);
            }
        } finally {
            // Keep an unhandled error available when no Catch was configured.
            // Otherwise restore the enclosing Try's error state after the handler.
            if (!bodyFailed || catchConfiguration != null) {
                restoreVariable(context, "error", previousError);
                restoreVariable(context, "errorType", previousErrorType);
            }
        }
    }

    /**
     * Ensures each sibling Else belongs to exactly one immediately preceding If.
     *
     * @param children ordered child configurations
     */
    private void validateSiblingElsePairs(List<PluginConfiguration> children) {
        for (int i = 0; i < children.size(); i++) {
            if ("else".equals(children.get(i).getElementName())
                    && (i == 0 || !"if".equals(children.get(i - 1).getElementName()))) {
                throw new IllegalArgumentException(
                        "Else must immediately follow exactly one sibling If (child index " + i + ")");
            }
        }
    }

    /**
     * Executes an ordered list of child configurations using the historical
     * best-effort policy for ordinary runtime failures.
     *
     * @param children ordered child configurations
     * @param context execution context
     * @return aggregated child results
     * @throws InterruptedException if child execution is interrupted
     */
    public Variable executeChildren(List<PluginConfiguration> children, DynamicScopeContext context)
            throws InterruptedException {
        validateSiblingElsePairs(children);
        return executeChildrenInternal(children, context, false);
    }

    /**
     * Executes the already-selected contents of a conditional branch.
     *
     * @param children selected branch configurations
     * @param context execution context
     * @return aggregated selected branch results
     * @throws InterruptedException if child execution is interrupted
     */
    public Variable executeSelectedBranch(
            List<PluginConfiguration> children, DynamicScopeContext context) throws InterruptedException {
        return executeChildrenInternal(children, context, false);
    }

    private Variable executeChildrenInternal(
            List<PluginConfiguration> children, DynamicScopeContext context, boolean failFast)
            throws InterruptedException {
        if (children == null || children.isEmpty()) {
            return EmptyVariable.INSTANCE;
        }

        LOGGER.debug("Executing body with {} children", children.size());
        final List<Object> results = new ArrayList<>();

        for (int i = 0; i < children.size(); i++) {
            PluginConfiguration childConfig = children.get(i);

            // Normalize adjacent sibling If/Else pairs without mutating the parsed tree.
            if ("if".equals(childConfig.getElementName())
                    && i + 1 < children.size()
                    && "else".equals(children.get(i + 1).getElementName())) {
                childConfig = withSiblingElse(childConfig, children.get(i + 1));
                i++;
            }

            try {
                Variable childResult;
                // A sibling Catch belongs to the immediately preceding Try. Keep
                // the pair inside this policy boundary so outer best-effort bodies
                // and enclosing fail-fast Try bodies retain their own behavior.
                if ("try".equals(childConfig.getElementName())
                        && i + 1 < children.size()
                        && "catch".equals(children.get(i + 1).getElementName())) {
                    childResult = executeTryCatchPair(childConfig, children.get(i + 1), context);
                    i++;
                } else {
                    childResult = executeChildPlugin(childConfig, context);
                }
                if (childResult != null && !(childResult instanceof EmptyVariable)) {
                    results.add(childResult);
                }
            } catch (IllegalArgumentException e) {
                AbstractPlugin.rethrowControlFlowIfPresent(e);
                if (isIncludeExecutionFailure(e) || isPluginValidationFailure(e) || failFast) {
                    throw e;
                }
                LOGGER.error("Failed to execute child plugin: {}", childConfig.getElementName(), e);
            } catch (ScraperExecutionExitException e) {
                // Requested exit aborts the current body; later siblings must not run.
                throw e;
            } catch (InterruptedException e) {
                // Cancellation aborts the current body; later siblings must not run.
                throw e;
            } catch (Exception e) {
                AbstractPlugin.rethrowControlFlowIfPresent(e);
                if (isIncludeExecutionFailure(e) || isPluginValidationFailure(e) || failFast) {
                    throw e;
                }
                LOGGER.error("Failed to execute child plugin: {}", childConfig.getElementName(), e);
            }
        }

        return new ListVariable(results);
    }

    private Variable executeTryCatchPair(
            PluginConfiguration tryConfiguration,
            PluginConfiguration catchConfiguration,
            DynamicScopeContext context) throws InterruptedException {
        final Variable previousError = context.getVar("error");
        final Variable previousErrorType = context.getVar("errorType");

        context.setLocalVar("error", EmptyVariable.INSTANCE);
        context.setLocalVar("errorType", EmptyVariable.INSTANCE);

        try {
            Variable tryResult = executeChildPlugin(tryConfiguration, context);
            Variable error = context.getVar("error");
            if (error == null || error instanceof EmptyVariable) {
                return tryResult;
            }

            // Run the sibling Catch outside the Try body. Handler failures must
            // propagate rather than being mistaken for failures in the Try body.
            return executeChildPlugin(catchConfiguration, context);
        } finally {
            restoreVariable(context, "error", previousError);
            restoreVariable(context, "errorType", previousErrorType);
        }
    }

    private Throwable getRootCause(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private void restoreVariable(DynamicScopeContext context, String name, Variable previousValue) {
        Variable restoredValue = previousValue == null ? EmptyVariable.INSTANCE : previousValue;
        context.replaceExistingVar(name, restoredValue);
    }

    private boolean isPluginValidationFailure(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof org.webharvest.plugin.exceptions.PluginValidationException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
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

    private PluginConfiguration withSiblingElse(
            PluginConfiguration ifConfig, PluginConfiguration elseConfig) {
        List<PluginConfiguration> children = new ArrayList<>(ifConfig.getChildren());
        // Preserve explicit ownership when the flattened child list contains
        // both a nested If and this outer If's following sibling Else.
        DefaultPluginConfiguration ownedElse = new DefaultPluginConfiguration(
                elseConfig.getPluginId(),
                elseConfig.getNamespace(),
                elseConfig.getElementName(),
                elseConfig.getAllProperties());
        ownedElse.setChildren(elseConfig.getChildren());
        ownedElse.setProperty(SYNTHETIC_SIBLING_ELSE_PROPERTY, true);
        children.add(ownedElse);

        DefaultPluginConfiguration paired = new DefaultPluginConfiguration(
                ifConfig.getPluginId(),
                ifConfig.getNamespace(),
                ifConfig.getElementName(),
                ifConfig.getAllProperties());
        paired.setChildren(children);
        return paired;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Variable getBodyTextContent(PluginConfiguration config, DynamicScopeContext context)
            throws InterruptedException {

        Variable bodyResult = executeBody(config, context);

        if (bodyResult == null || bodyResult instanceof EmptyVariable) {
            return new NodeVariable("");
        }

        // Convert result to text
        String textContent = bodyResult.toString();
        return new NodeVariable(textContent);
    }

    /**
     * Executes a single child plugin.
     *
     * @param childConfig child plugin configuration
     * @param context execution context
     * @return execution result
     * @throws InterruptedException if interrupted
     */
    private Variable executeChildPlugin(PluginConfiguration childConfig, DynamicScopeContext context)
            throws InterruptedException {

        if (context != null && context.getSession() != null) {
            context.getSession().checkpointExecution();
        }
        LOGGER.debug("Executing child plugin: {}", childConfig.getElementName());
        if (!SessionPluginInvocationBudget.admitBeforeConstruction(context)) {
            return EmptyVariable.INSTANCE;
        }
        Plugin childPlugin = createChildPlugin(childConfig, context);
        final Variable result;
        if (childPlugin instanceof PluginInstanceLease) {
            // Runtime-managed children are disposed before control returns to the parent.
            try (PluginInstanceLease lease = (PluginInstanceLease) childPlugin) {
                result = lease.execute(context);
            }
        } else {
            // The legacy non-CoreRuntime construction path is deliberately not
            // represented as a runtime-owned lease.
            result = childPlugin.execute(context);
        }
        LOGGER.debug("Child plugin {} executed successfully", childConfig.getElementName());
        return result;
    }

    /**
     * Creates and initializes a child plugin using the runtime-owned factory when
     * available, otherwise the legacy global registry and optional host injector provider.
     *
     * @param childConfig child plugin configuration
     * @return initialized plugin handle; the runtime-aware path returns a guarded
     *         {@link PluginInstanceLease}, while the legacy path remains unowned
     * @throws IllegalArgumentException if no plugin is registered for the element
     * @throws IllegalStateException if plugin construction or initialization fails
     */
    public Plugin createChildPlugin(PluginConfiguration childConfig) {
        return createChildPlugin(childConfig, null);
    }

    /**
     * Creates and initializes a child plugin, preferring the executor's factory,
     * then a context-bound factory, and only then the legacy registry/construction-port or reflective path.
     *
     * @param childConfig child plugin configuration
     * @param context optional execution context that may carry a runtime factory
     * @return initialized plugin
     * @throws IllegalArgumentException if no plugin is registered for the element
     * @throws IllegalStateException if plugin construction or initialization fails
     */
    public Plugin createChildPlugin(PluginConfiguration childConfig, DynamicScopeContext context) {
        if (childConfig == null) {
            throw new IllegalArgumentException("Child plugin configuration cannot be null");
        }

        RuntimePluginFactory factory = resolveFactory(context);
        if (factory != null) {
            LOGGER.debug("Creating plugin {} via runtime-owned factory", childConfig.getElementName());
            return factory.create(childConfig.getElementName(), childConfig);
        }

        return createChildPluginLegacy(childConfig);
    }

    private RuntimePluginFactory resolveFactory(DynamicScopeContext context) {
        if (pluginFactory != null) {
            return pluginFactory;
        }
        return context != null ? context.getPluginFactory() : null;
    }

    private Plugin createChildPluginLegacy(PluginConfiguration childConfig) {
        CorePluginRegistry registry = CorePluginRegistry.getInstance();
        Class<? extends Plugin> pluginClass = registry.resolveBuiltInClasspathPlugin(
                childConfig.getNamespace(),
                childConfig.getElementName());
        if (pluginClass == null) {
            throw new IllegalArgumentException(
                    "No plugin registered for element '" + childConfig.getElementName() + "'");
        }

        try {
            Plugin childPlugin;
            if (constructionPort != null) {
                childPlugin = constructionPort.create(pluginClass);
                LOGGER.debug("Created plugin {} via host construction port", childConfig.getElementName());
            } else {
                childPlugin = pluginClass.newInstance();
                LOGGER.warn("Created plugin {} via reflection (no host construction port available)",
                        childConfig.getElementName());
            }

            childPlugin.initialize(childConfig);
            return childPlugin;
        } catch (InstantiationException | IllegalAccessException e) {
            LOGGER.error("Failed to create plugin instance: {}", pluginClass.getName(), e);
            throw new IllegalStateException(
                    "Failed to create plugin '" + childConfig.getElementName() + "'", e);
        } catch (org.webharvest.plugin.exceptions.PluginValidationException e) {
            LOGGER.error("Invalid configuration for plugin {}: {}", childConfig.getElementName(), e.getMessage());
            throw new IllegalArgumentException(
                    "Invalid configuration for plugin '" + childConfig.getElementName() + "': " + e.getMessage(),
                    e);
        } catch (org.webharvest.plugin.exceptions.PluginException e) {
            LOGGER.error("Failed to initialize plugin: {}", childConfig.getElementName(), e);
            throw new IllegalStateException(
                    "Failed to initialize plugin '" + childConfig.getElementName() + "'", e);
        }
    }

}
