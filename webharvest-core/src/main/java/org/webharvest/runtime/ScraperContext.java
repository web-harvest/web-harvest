/*  Copyright (c) 2006-2025 the original author or authors.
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

import javax.annotation.PostConstruct;

import org.apache.commons.collections.IteratorUtils;
import org.apache.commons.collections.Transformer;
import org.apache.commons.lang3.ObjectUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.definition.Config;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.session.ExecutionTrackedSession;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.execution.ExecutionWorkAccess;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ScriptingVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.variables.VariableName;
import org.webharvest.utils.Assert;
import org.webharvest.utils.CommonUtil;
import org.webharvest.utils.KeyValuePair;
import org.webharvest.utils.Stack;
import org.webharvest.utils.SystemUtilities;

/**
 * Context of scraper execution. All the variables created during
 * scraper execution are stored in this context.
 */
public class ScraperContext implements DynamicScopeContext {

    private static final Logger LOGGER = LoggerFactory.getLogger(ScraperContext.class);

    private static final class ScopeFrame {
        private final Set<String> createdVariables = new HashSet<>();
        private final Map<String, Integer> overrideDepths = new HashMap<>();
    }

    private Stack<ScopeFrame> scopeStack = new Stack<>();

    private Map<String, Stack<Variable>> centralReferenceTable = new HashMap<String, Stack<Variable>>();

    /** Null for legacy contexts; otherwise only this thread may access mutable context state. */
    private volatile Thread variableAccessOwner;
    private ThreadConfinement activeConfinement;

    // map of function definitions - REMOVED in v2.2.x (FunctionDef deleted)
    // @Deprecated
    // private final Map<String, FunctionDef> functionDefs = new HashMap<String, FunctionDef>();

    @Deprecated
    private ScriptingLanguage scriptingLanguage;

    @Deprecated
    private String charset;

    private final ScriptEngineFactory scriptEngineFactory;

    private Config config;
    private volatile boolean executionBindingsFrozen;
    
    // Bug #24: Event Sourcing for Inter-Processor Communication
    // These fields are set once during initialization and then immutable.
    // The context never owns or closes the bound RuntimeEventPort.
    private RuntimeEventPort eventPort;
    private boolean eventPortBound;
    private ScraperSession session;
    private volatile ExecutionOwner executionOwner;
    private volatile ExecutionDeadline executionDeadline;
    private volatile ExecutionResourceAccess resourceAccess;
    private volatile ExecutionWorkAccess executionWorkAccess;
    private volatile RuntimePluginFactory pluginFactory;
    private volatile SessionPluginInvocationBudget pluginInvocationBudget;

    /**
     * Creates an empty execution context with one root variable scope frame.
     */
    public ScraperContext() {
        this(null);
    }

    /**
     * Creates an empty execution context with an explicitly supplied script engine factory.
     *
     * <p>This constructor supports framework-neutral composition. Hosts using an IoC
     * container should supply the factory through this constructor; the no-argument
     * constructor remains available for legacy callers.</p>
     *
     * @param scriptEngineFactory script engine factory for this context, or {@code null}
     *        when scripting is not configured
     */
    public ScraperContext(ScriptEngineFactory scriptEngineFactory) {
        this.scriptEngineFactory = scriptEngineFactory;
        scopeStack.push(new ScopeFrame());
    }

    /**
     * Initializes built-in system variables after construction by the owning runtime.
     */
    @PostConstruct
    public void initContext() {
        setLocalVar("sys", new ScriptingVariable(new SystemUtilities(this)));
        // Bug #41: httpClientManager removed - HttpComponents 4.x migration
        // ${http} variable no longer available
    }

    /**
     * Converts {@code value} to a variable and defines it in the current scope.
     *
     * @param name variable name
     * @param value object to convert and store
     */
    public void setLocalVar(String name, Object value) {
        assertVariableAccessOwner();
        setLocalVar(name, CommonUtil.createVariable(value));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setLocalVar(String name, Variable variable) {
        assertVariableAccessOwner();
        // TODO rbala Currently used only for the sake of validation.
        new VariableName(name);
        Stack<Variable> variableValueStack = centralReferenceTable.get(name);
        final ScopeFrame scopeFrame = scopeStack.peek();

        if (variableValueStack == null) {
            variableValueStack = new Stack<Variable>();
            centralReferenceTable.put(name, variableValueStack);
            scopeFrame.createdVariables.add(name);
        } else if (scopeFrame.createdVariables.contains(name)) {
            // re-definition within same scope -> replace last value
            if (!variableValueStack.isEmpty()) {
                variableValueStack.pop();
            }
        } else {
            scopeFrame.overrideDepths.putIfAbsent(name, variableValueStack.size());
        }
        variableValueStack.push((Variable) ObjectUtils.defaultIfNull(variable, EmptyVariable.INSTANCE));
        // Trace logging removed - use debugger instead
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings({"ConstantConditions"})
    public Variable replaceExistingVar(String name, Variable variable) {
        assertVariableAccessOwner();
        // TODO rbala Currently used only for the sake of validation.
        new VariableName(name);
        final Stack<Variable> variableValueStack = centralReferenceTable.get(name);
        Assert.isFalse(variableValueStack == null || variableValueStack.isEmpty(), "Variable {0} does not exist", name);
        return variableValueStack.replaceTop((Variable) ObjectUtils.defaultIfNull(variable, EmptyVariable.INSTANCE));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Variable getVar(String name) {
        assertVariableAccessOwner();
        // TODO rbala Currently used only for the sake of validation.
        new VariableName(name);
        final Stack<Variable> stack = centralReferenceTable.get(name);
        Variable result = (stack == null) ? null : stack.peek();
        // Trace logging removed - use debugger instead
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean containsVar(String name) {
        return getVar(name) != null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings({"unchecked"})
    public Iterator<KeyValuePair<Variable>> iterator() {
        assertVariableAccessOwner();
        final Iterator<KeyValuePair<Variable>> delegate = IteratorUtils.transformedIterator(
            centralReferenceTable.entrySet().iterator(), new Transformer() {
                @Override
                public Object transform(Object input) {
                    final Map.Entry<String, Stack<Variable>> crtEntry =
                        (Map.Entry<String, Stack<Variable>>) input;
                    return new KeyValuePair<Variable>(crtEntry.getKey(), crtEntry.getValue().peek());
                }
            });
        return new Iterator<KeyValuePair<Variable>>() {
            @Override
            public boolean hasNext() {
                assertVariableAccessOwner();
                return delegate.hasNext();
            }

            @Override
            public KeyValuePair<Variable> next() {
                assertVariableAccessOwner();
                return delegate.next();
            }

            @Override
            public void remove() {
                assertVariableAccessOwner();
                delegate.remove();
            }
        };
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <R> R executeWithinNewContext(Callable<R> callable) throws InterruptedException {
        assertVariableAccessOwner();
        try {
            scopeStack.push(new ScopeFrame());
            return callable.call();

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            ScopeFrame frame = scopeStack.pop();
            for (String varName : frame.createdVariables) {
                removeVarFromCRT(varName);
            }
            for (Map.Entry<String, Integer> entry : frame.overrideDepths.entrySet()) {
                final Stack<Variable> stack = centralReferenceTable.get(entry.getKey());
                if (stack == null) {
                    continue;
                }
                final int targetDepth = entry.getValue();
                while (stack.size() > targetDepth) {
                    stack.pop();
                }
                if (stack.isEmpty()) {
                    centralReferenceTable.remove(entry.getKey());
                }
            }
        }
    }

    /**
     * Pins mutable variable-frame access to the calling thread. Service-managed
     * executions use this before publishing the context to session listeners or plugins.
     * Legacy contexts remain unrestricted unless this method is explicitly invoked.
     * The returned lease must be retained by the runtime owner and closed only
     * after execution stops using this context. A second confinement attempt is rejected.
     * Variable objects returned by this context are not deep-frozen and must not be
     * shared for concurrent mutation.
     *
     * @return confinement lease owned by the calling thread
     * @throws IllegalStateException when this context is already confined
     */
    public ThreadConfinement confineVariableAccessToCurrentThread() {
        Thread current = Thread.currentThread();
        synchronized (this) {
            if (variableAccessOwner != null) {
                throw new IllegalStateException("ScraperContext is already confined to an execution thread");
            }
            variableAccessOwner = current;
            activeConfinement = new ThreadConfinement(current);
            return activeConfinement;
        }
    }

    /**
     * A worker-owned lease that releases confinement only after the worker has
     * stopped using the context. The lease is returned to the runtime owner and
     * is not exposed through the DynamicScopeContext plugin API.
     */
    public final class ThreadConfinement implements AutoCloseable {
        private final Thread owner;
        private boolean closed;

        private ThreadConfinement(Thread owner) {
            this.owner = owner;
        }

        /**
         * Releases confinement for this context on the installing worker thread.
         *
         * @throws IllegalStateException when closed off-thread or out of ownership order
         */
        @Override
        public void close() {
            synchronized (ScraperContext.this) {
                if (closed) {
                    return;
                }
                if (Thread.currentThread() != owner || activeConfinement != this) {
                    throw new IllegalStateException(
                        "ScraperContext confinement lease must be closed by its owning execution thread");
                }
                variableAccessOwner = null;
                activeConfinement = null;
                closed = true;
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void checkExecutionThreadAccess() {
        assertVariableAccessOwner();
    }

    private void assertVariableAccessOwner() {
        Thread owner = variableAccessOwner;
        if (owner != null && owner != Thread.currentThread()) {
            throw new IllegalStateException("ScraperContext mutable state is confined to its execution thread");
        }
    }

    private Variable removeVarFromCRT(String varName) {
        // TODO rbala Currently used only for the sake of validation.
        new VariableName(varName);
        final Stack<Variable> stack = centralReferenceTable.get(varName);
        try {
            return stack.pop();
        } finally {
            if (stack.isEmpty()) {
                centralReferenceTable.remove(varName);
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    // TODO Add unit test
    public void setLocalVar(final Map<String, Object> map) {
        assertVariableAccessOwner();
        // FIXME rbala code moved from Scraper object. Refactore ASAP
        if (map != null) {
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                setLocalVar(entry.getKey(), entry.getValue());
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Deprecated
    public ScriptingLanguage getScriptingLanguage() {
        assertVariableAccessOwner();
        return scriptingLanguage;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Deprecated
    public void setScriptingLanguage(final ScriptingLanguage language) {
        assertVariableAccessOwner();
        this.scriptingLanguage = language;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getCharset() {
        assertVariableAccessOwner();
        return charset;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setCharset(final String charset) {
        assertVariableAccessOwner();
        this.charset = charset;
    }

    /**
     * Returns the script engine factory injected by this context's runtime.
     *
     * @return runtime-owned script-engine factory, or {@code null} when unset
     */
    @Override
    public ScriptEngineFactory getScriptEngineFactory() {
        return scriptEngineFactory;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Config getConfig() {
        return config;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Deprecated
    public synchronized void setConfig(final Config config) {
        ensureExecutionBindingsMutable();
        this.config = config;
    }

    /**
     * Freezes service-managed execution bindings before the context is published
     * to session listeners or plugins.
     *
     * @throws IllegalStateException when required bindings are missing or inconsistent
     */
    public synchronized void freezeExecutionBindings() {
        if (executionBindingsFrozen) {
            return;
        }
        if (config == null || eventPort == null || session == null
            || executionOwner == null || resourceAccess == null) {
            throw new IllegalStateException(
                "Config, event port, session, execution owner and resource access must be bound before publication");
        }
        if (!session.getSessionId().equals(executionOwner.getSessionId())) {
            throw new IllegalStateException("Session does not match the execution owner");
        }
        executionBindingsFrozen = true;
    }

    private void ensureExecutionBindingsMutable() {
        if (executionBindingsFrozen) {
            throw new IllegalStateException("Execution context bindings are frozen after publication");
        }
    }
    
    /**
     * {@inheritDoc}
     */
    @Override
    public RuntimeEventPort getEventPort() {
        return eventPort;
    }
    
    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void setEventPort(RuntimeEventPort eventPort) {
        ensureExecutionBindingsMutable();
        // Null remains a compatibility no-op; it must never clear a published binding.
        if (eventPort == null) {
            return;
        }
        if (eventPortBound) {
            throw new IllegalStateException("Event port is already bound to this context");
        }
        this.eventPort = eventPort;
        this.eventPortBound = true;
    }
    
    /**
     * {@inheritDoc}
     */
    @Override
    public ScraperSession getSession() {
        return session;
    }

    /**
     * Returns the immutable owner bound before this context is published.
     *
     * @return execution owner, or {@code null} when unbound
     */
    @Override
    public ExecutionOwner getExecutionOwner() {
        return executionOwner;
    }

    /**
     * Binds this context exactly once to its service-managed execution owner.
     *
     * @param owner immutable execution owner
     * @throws IllegalArgumentException when {@code owner} is null or conflicts with the session
     * @throws IllegalStateException when an owner is already bound or bindings are frozen
     */
    @Override
    public synchronized void setExecutionOwner(ExecutionOwner owner) {
        ensureExecutionBindingsMutable();
        if (owner == null) {
            throw new IllegalArgumentException("Execution owner cannot be null");
        }
        if (executionOwner != null) {
            throw new IllegalStateException("Execution owner is already bound to this context");
        }
        if (session != null && !session.getSessionId().equals(owner.getSessionId())) {
            throw new IllegalArgumentException("Execution owner session does not match context session");
        }
        if (session instanceof ExecutionTrackedSession
            && !owner.equals(((ExecutionTrackedSession) session).getExecutionOwner())) {
            throw new IllegalArgumentException("Execution owner does not match tracked session identity");
        }
        executionOwner = owner;
    }

    /**
     * Returns the immutable deadline shared by nested work in this execution.
     *
     * @return execution deadline, or {@code null} when unbound
     */
    @Override
    public ExecutionDeadline getExecutionDeadline() {
        return executionDeadline;
    }

    /**
     * Binds one owner-matching monotonic deadline before context publication.
     *
     * @param deadline owner-bound monotonic deadline
     * @throws IllegalArgumentException when {@code deadline} is null or owned by another execution
     * @throws IllegalStateException when a deadline is already bound, the owner is missing, or
     *         bindings are frozen
     */
    @Override
    public synchronized void setExecutionDeadline(ExecutionDeadline deadline) {
        ensureExecutionBindingsMutable();
        if (deadline == null) {
            throw new IllegalArgumentException("Execution deadline cannot be null");
        }
        if (executionDeadline != null) {
            throw new IllegalStateException("Execution deadline is already bound to this context");
        }
        if (executionOwner == null) {
            throw new IllegalStateException("Execution owner must be bound before the deadline");
        }
        deadline.requireOwner(executionOwner);
        executionDeadline = deadline;
    }

    /**
     * Returns the host-owned resource facade bound to this execution.
     *
     * @return resource access facade, or {@code null} when unbound
     */
    @Override
    public ExecutionResourceAccess getResourceAccess() {
        return resourceAccess;
    }

    /**
     * Binds one resource facade whose immutable owner must match this context.
     *
     * @param resourceAccess host-owned resource facade
     * @throws IllegalArgumentException when {@code resourceAccess} is null or owned elsewhere
     * @throws IllegalStateException when resource access is already bound or bindings are frozen
     */
    @Override
    public synchronized void setResourceAccess(ExecutionResourceAccess resourceAccess) {
        ensureExecutionBindingsMutable();
        if (resourceAccess == null) {
            throw new IllegalArgumentException("Execution resource access cannot be null");
        }
        if (this.resourceAccess != null) {
            throw new IllegalStateException("Execution resource access is already bound to this context");
        }
        if (executionOwner == null || !executionOwner.equals(resourceAccess.getOwner())) {
            throw new IllegalArgumentException("Resource access owner does not match context execution owner");
        }
        this.resourceAccess = resourceAccess;
    }

    /**
     * Returns the bounded work capability bound to this execution, if any.
     *
     * @return work access facade, or {@code null} when unbound
     */
    @Override
    public ExecutionWorkAccess getExecutionWorkAccess() {
        return executionWorkAccess;
    }

    /**
     * Binds one work capability whose immutable owner must match this context.
     *
     * @param workAccess host-owned work submission facade
     * @throws IllegalArgumentException when {@code workAccess} is null or owned elsewhere
     * @throws IllegalStateException when work access is already bound or bindings are frozen
     */
    @Override
    public synchronized void setExecutionWorkAccess(ExecutionWorkAccess workAccess) {
        ensureExecutionBindingsMutable();
        if (workAccess == null) {
            throw new IllegalArgumentException("Execution work access cannot be null");
        }
        if (this.executionWorkAccess != null) {
            throw new IllegalStateException("Execution work access is already bound to this context");
        }
        if (executionOwner == null || !executionOwner.equals(workAccess.getOwner())) {
            throw new IllegalArgumentException("Work access owner does not match context execution owner");
        }
        this.executionWorkAccess = workAccess;
    }
    
    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void setSession(ScraperSession session) {
        ensureExecutionBindingsMutable();
        if (executionOwner != null && session != null
            && !session.getSessionId().equals(executionOwner.getSessionId())) {
            throw new IllegalArgumentException("Context session does not match its execution owner");
        }
        if (executionOwner != null && session instanceof ExecutionTrackedSession
            && !executionOwner.equals(((ExecutionTrackedSession) session).getExecutionOwner())) {
            throw new IllegalArgumentException("Context session identity does not match its execution owner");
        }
        this.session = session;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RuntimePluginFactory getPluginFactory() {
        return pluginFactory;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Factory binding is allowed after execution publication so a per-session
     * {@code CoreRuntime} can install its factory immediately before scrape entry.
     * A conflicting second bind is rejected.</p>
     */
    @Override
    public synchronized void setPluginFactory(RuntimePluginFactory pluginFactory) {
        if (pluginFactory == null) {
            return;
        }
        if (this.pluginFactory != null && this.pluginFactory != pluginFactory) {
            throw new IllegalStateException(
                "Runtime plugin factory is already bound to this context");
        }
        this.pluginFactory = pluginFactory;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SessionPluginInvocationBudget getPluginInvocationBudget() {
        return pluginInvocationBudget;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void setPluginInvocationBudget(SessionPluginInvocationBudget budget) {
        if (budget == null) {
            return;
        }
        if (this.pluginInvocationBudget != null && this.pluginInvocationBudget != budget) {
            throw new IllegalStateException("Plugin invocation budget is already bound to this context");
        }
        this.pluginInvocationBudget = budget;
    }

}