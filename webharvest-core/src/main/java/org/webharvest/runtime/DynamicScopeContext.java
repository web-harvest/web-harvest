/*
 Copyright (c) 2006-2025 the original author or authors.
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

 You can contact Vladimir Nikic by sending e-mail to
 nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
 subject line.
 */

package org.webharvest.runtime;

import java.io.File;
import java.util.Map;
import java.util.concurrent.Callable;

import org.webharvest.definition.Config;
// REMOVED in v2.2.x - these classes no longer exist
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.execution.ExecutionWorkAccess;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.KeyValuePair;

/**
 * Provides the variable and execution bindings available while a workflow is
 * being evaluated.
 *
 * <p>Implementations may confine mutable variable access to one execution
 * thread. Service-managed contexts also expose immutable execution identity,
 * deadline and host-owned resource access bindings. The default methods retain
 * compatibility with externally supplied legacy implementations that do not
 * support those bindings.</p>
 */
public interface DynamicScopeContext extends Iterable<KeyValuePair<Variable>> {

    /**
     * Returns the current value of a named variable.
     *
     * @param name variable name
     * @return the current variable value, or {@code null} when the name is not defined
     */
    Variable getVar(String name);

    /**
     * Defines or overrides a variable in the current variable scope.
     *
     * @param name variable name
     * @param value variable value; implementations may represent {@code null} as an empty variable
     */
    void setLocalVar(String name, Variable value);

    /**
     * Converts an object to a WebHarvest variable and defines it in the current scope.
     *
     * @param name variable name
     * @param value object to convert to a variable
     */
    void setLocalVar(String name, Object value);

    /**
     * Defines each supplied entry in the current variable scope.
     *
     * @param map variable names and values to define; a {@code null} map is ignored
     */
    void setLocalVar(Map<String, Object> map);

    /**
     * Executes a callable in a nested variable scope and restores the previous
     * variable bindings when the callable completes or fails.
     *
     * @param callable work to execute in the nested scope
     * @param <R> callable result type
     * @return the value returned by the callable
     * @throws InterruptedException if the callable is interrupted; implementations
     *         should preserve the thread interruption status
     */
    <R> R executeWithinNewContext(Callable<R> callable) throws InterruptedException;

    /**
     * Checks whether the current thread may access this context's mutable execution state.
     * Legacy implementations may leave the context unrestricted.
     */
    default void checkExecutionThreadAccess() {
        // Compatibility default for externally supplied context implementations.
    }

    /**
     * Replaces the value at the top of an existing variable's value stack.
     *
     * @param name variable name
     * @param variable replacement value
     * @return the value that was previously at the top of the variable stack
     */
    Variable replaceExistingVar(String name, Variable variable);

    /**
     * Tests whether a variable currently has a value in this context.
     *
     * @param name variable name
     * @return {@code true} when the variable is defined; otherwise {@code false}
     */
    boolean containsVar(String name);

    // REMOVED in v2.2.x - FunctionDef no longer exists
    // @Deprecated
    // FunctionDef getFunctionDef(String name);
    // @Deprecated
    // void addFunctionDef(FunctionDef funcDef);

    /**
     * Returns the legacy scripting language setting.
     *
     * @return configured scripting language, or {@code null} when unset
     * @deprecated scripting language selection is managed by the runtime's script engine
     *             factory
     */
    @Deprecated
    ScriptingLanguage getScriptingLanguage();

    /**
     * Sets the legacy scripting language setting.
     *
     * @param language scripting language to associate with this context
     * @deprecated scripting language selection is managed by the runtime's script engine
     *             factory
     */
    @Deprecated
    void setScriptingLanguage(final ScriptingLanguage language);

    /**
     * Returns default configuration's charset.
     *
     * @return default configuration's charset.
     */
    String getCharset();

    /**
     * Sets default configuration's charset.
     *
     * @param charset new default configuration's charset
     */
    void setCharset(String charset);

    /**
     * Returns the script-engine factory owned by the runtime that created this context.
     * Legacy context implementations may return {@code null}; template expressions that
     * require script evaluation then fail explicitly instead of borrowing another runtime's
     * process-global factory.
     *
     * @return runtime-owned script-engine factory, or {@code null} when unavailable
     */
    default ScriptEngineFactory getScriptEngineFactory() {
        return null;
    }

    /**
     * Returns the configuration associated with this execution context.
     *
     * @return execution configuration, or {@code null} when not bound
     */
    Config getConfig();

    /**
     * Replaces the configuration associated with this context before publication.
     *
     * @param config configuration to associate with this context
     * @throws IllegalStateException when execution bindings have already been published
     * @deprecated service-managed execution binds configuration before publishing the context
     */
    @Deprecated
    void setConfig(Config config);

    /**
     * Returns the runtime event port for publishing plugin and session lifecycle events.
     *
     * <p>The reference is established during context initialization. Publication is
     * synchronous and in-process on the calling thread. Core contracts expose only
     * {@link RuntimeEventPort}; Guava {@code EventBus} remains an optional host
     * adapter concern.</p>
     *
     * @return the event port, or {@code null} when not set (legacy compatibility)
     * @since 2.2.0
     * @see RuntimeEventPort
     */
    RuntimeEventPort getEventPort();

    /**
     * Returns the ScraperSession associated with this execution context.
     *
     * @return associated session, or {@code null} when not set
     * @since 2.2.0
     * @see org.webharvest.runtime.session.ScraperSession
     */
    ScraperSession getSession();

    /**
     * Returns the immutable owner of this service-managed execution, when bound.
     * Legacy and externally supplied contexts may return {@code null}.
     *
     * @return execution owner, or {@code null} when the context is not owner-bound
     */
    default ExecutionOwner getExecutionOwner() {
        return null;
    }

    /**
     * Binds this context to one immutable execution owner before publication.
     * Implementations that support service-managed execution must reject null owners,
     * rebinding and owners that do not match an already associated session. The default
     * compatibility implementation treats {@code null} as a no-op.
     *
     * @param owner immutable owner identity to bind
     * @throws UnsupportedOperationException when the compatibility implementation does not
     *         support a non-null owner
     * @throws IllegalArgumentException when a service-managed implementation receives a null
     *         owner or an owner that does not match the associated session
     * @throws IllegalStateException when the owner is already bound or execution bindings are frozen
     */
    default void setExecutionOwner(ExecutionOwner owner) {
        if (owner != null) {
            throw new UnsupportedOperationException("This context does not support execution ownership");
        }
    }

    /**
     * Returns the immutable monotonic deadline shared by nested work in this execution.
     * Legacy contexts may return {@code null} when no execution deadline is available.
     *
     * @return execution deadline, or {@code null} when unavailable
     */
    default ExecutionDeadline getExecutionDeadline() {
        return null;
    }

    /**
     * Binds the owner-matching deadline before a service-managed context is published.
     * The default compatibility implementation treats {@code null} as a no-op; a
     * service-managed implementation requires a non-null deadline and a previously bound owner.
     *
     * @param deadline monotonic execution deadline to bind
     * @throws UnsupportedOperationException when the compatibility implementation does not
     *         support a non-null deadline
     * @throws IllegalArgumentException when a service-managed implementation receives a null
     *         deadline or a deadline owned by another execution
     * @throws IllegalStateException when the owner is not yet bound, a deadline is already bound,
     *         or execution bindings are frozen
     */
    default void setExecutionDeadline(ExecutionDeadline deadline) {
        if (deadline != null) {
            throw new UnsupportedOperationException("This context does not support execution deadlines");
        }
    }

    /**
     * Returns the immutable, execution-bound resource access facade, if present.
     *
     * @return execution resource access facade, or {@code null} when unavailable
     */
    default ExecutionResourceAccess getResourceAccess() {
        return null;
    }

    /**
     * Binds the host-owned resource facade before this context is published. The default
     * compatibility implementation treats {@code null} as a no-op; a service-managed
     * implementation requires a non-null facade and a previously bound matching owner.
     *
     * @param resourceAccess execution-bound resource access facade
     * @throws UnsupportedOperationException when the compatibility implementation does not
     *         support a non-null resource facade
     * @throws IllegalArgumentException when a service-managed implementation receives a null
     *         facade, no owner has been bound, or the facade belongs to another execution
     * @throws IllegalStateException when resource access is already bound or execution bindings
     *         are frozen
     */
    default void setResourceAccess(ExecutionResourceAccess resourceAccess) {
        if (resourceAccess != null) {
            throw new UnsupportedOperationException("This context does not support resource access");
        }
    }

    /**
     * Returns the optional bounded partitioned-work capability for this managed execution.
     *
     * @return work access facade, or {@code null} when unavailable
     */
    default ExecutionWorkAccess getExecutionWorkAccess() {
        return null;
    }

    /**
     * Binds the service-owned bounded work capability before this context is published.
     * The default compatibility implementation rejects non-null binding.
     *
     * @param workAccess execution-bound work submission capability
     * @throws UnsupportedOperationException when the compatibility implementation does not
     *         support a non-null work access facade
     */
    default void setExecutionWorkAccess(ExecutionWorkAccess workAccess) {
        if (workAccess != null) {
            throw new UnsupportedOperationException("This context does not support bounded work execution");
        }
    }

    /**
     * Sets the runtime event port for this context.
     *
     * <p>This method should be called once during context initialization, before
     * plugins are executed. Service-managed implementations may reject rebinding
     * after execution bindings have been published. The context never owns or closes
     * the supplied port; hosts that borrow a shared bus must retain lifecycle
     * ownership outside the context.</p>
     *
     * @param eventPort event port to use for publishing events; compatibility implementations may
     *        ignore {@code null}
     * @throws IllegalStateException when the event port is already bound or execution bindings
     *         have been published
     * @since 2.2.0
     */
    void setEventPort(RuntimeEventPort eventPort);

    /**
     * Sets the ScraperSession for this context before execution publication.
     * Implementations may validate the session against an already bound execution owner.
     *
     * @param session session to associate with this context
     * @throws IllegalArgumentException when the session does not match an already bound owner
     * @throws IllegalStateException when execution bindings have already been published
     * @since 2.2.0
     */
    void setSession(ScraperSession session);

    /**
     * Returns the runtime-owned plugin factory bound for this execution, when present.
     *
     * <p>Legacy and externally supplied contexts may return {@code null}. When non-null,
     * root and nested plugin construction must use this factory and must not fall back to
     * the process-global registry or {@code InjectorHelper}.</p>
     *
     * @return runtime plugin factory, or {@code null} when the legacy path is active
     */
    default RuntimePluginFactory getPluginFactory() {
        return null;
    }

    /**
     * Binds the runtime-owned plugin factory used for root and nested construction.
     *
     * <p>The default compatibility implementation treats {@code null} as a no-op and rejects
     * a non-null factory. Service-managed and runtime-aware contexts accept one factory for
     * the execution and reject conflicting rebinds.</p>
     *
     * @param pluginFactory runtime-owned factory to bind; {@code null} is a compatibility no-op
     * @throws UnsupportedOperationException when the compatibility implementation receives a
     *         non-null factory
     * @throws IllegalStateException when a different factory is already bound
     */
    default void setPluginFactory(RuntimePluginFactory pluginFactory) {
        if (pluginFactory != null) {
            throw new UnsupportedOperationException(
                "This context does not support runtime plugin factory binding");
        }
    }

    /**
     * Returns the per-session runtime plugin invocation budget, when bound.
     *
     * <p>This enforces {@link org.webharvest.runtime.service.SessionOptions#getMaxElements()}
     * and is unrelated to parse-time XML element limits during semantic analysis.</p>
     *
     * @return invocation budget, or {@code null} when not bound (legacy compatibility)
     */
    default SessionPluginInvocationBudget getPluginInvocationBudget() {
        return null;
    }

    /**
     * Binds the invocation budget for a service-managed session before scrape entry.
     *
     * @param budget budget instance, or {@code null} to leave unbound
     * @throws UnsupportedOperationException when the compatibility implementation receives a
     *         non-null budget
     */
    default void setPluginInvocationBudget(SessionPluginInvocationBudget budget) {
        if (budget != null) {
            throw new UnsupportedOperationException(
                "This context does not support plugin invocation budgets");
        }
    }

}
