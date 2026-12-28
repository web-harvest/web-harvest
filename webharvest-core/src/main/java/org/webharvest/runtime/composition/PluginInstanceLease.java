/*
 Copyright (c) 2006-2026 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and
   the following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and
   the following disclaimer.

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

package org.webharvest.runtime.composition;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.IfPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Guarded ownership handle for one fresh runtime-created plugin instance.
 *
 * <p>The lease delegates the {@link Plugin} API without exposing the underlying
 * plugin object. It permits sequential execution, rejects concurrent execution,
 * and prevents new use once close begins. Closing waits for initialization and
 * any accepted execution to physically finish before invoking final disposal.</p>
 */
public final class PluginInstanceLease implements Plugin, AutoCloseable {

    interface Owner {
        PluginInstanceLease registerProvisionalLease();
        void registerPluginInstance(PluginInstanceLease lease, Plugin plugin);
        PluginInstanceLease findLeaseForPlugin(Plugin plugin);
        void releaseLease(PluginInstanceLease lease);
    }

    private final Owner owner;
    private final Object monitor = new Object();

    private Plugin delegate;
    private boolean initializationComplete;
    private boolean initialized;
    private boolean closing;
    private boolean closed;
    private boolean executing;
    private Thread executionThread;
    private boolean disposalStarted;
    private Throwable lastExecutionFailure;

    PluginInstanceLease(Owner owner) {
        this.owner = Objects.requireNonNull(owner, "Lease owner cannot be null");
    }

    void attach(Plugin plugin) {
        Objects.requireNonNull(plugin, "Construction port returned a null plugin");
        owner.registerPluginInstance(this, plugin);
        synchronized (monitor) {
            if (closed || initializationComplete || delegate != null) {
                throw new IllegalStateException("Plugin instance lease cannot accept another plugin");
            }
            delegate = plugin;
        }
        if (plugin.isInitialized()) {
            throw new IllegalStateException(
                "Plugin construction port must return an uninitialized instance: "
                    + plugin.getClass().getName());
        }
    }

    void markInitializationComplete() {
        synchronized (monitor) {
            if (delegate == null) {
                throw new IllegalStateException("Plugin instance lease has no constructed plugin");
            }
            if (!delegate.isInitialized()) {
                throw new IllegalStateException(
                    "Plugin did not report initialized after factory initialization: "
                        + delegate.getClass().getName());
            }
            initializationComplete = true;
            initialized = true;
            monitor.notifyAll();
        }
    }

    void markInitializationFailed() {
        synchronized (monitor) {
            initializationComplete = true;
            initialized = false;
            monitor.notifyAll();
        }
    }

    void rollback(Throwable primaryFailure) {
        try {
            close();
        } catch (RuntimeException | Error rollbackFailure) {
            Throwable rootFailure = primaryCause(primaryFailure);
            if (rootFailure != rollbackFailure) {
                rootFailure.addSuppressed(rollbackFailure);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public Variable execute(DynamicScopeContext context) throws InterruptedException {
        final Plugin target;
        synchronized (monitor) {
            if (closed || closing) {
                throw new IllegalStateException("Plugin instance lease is closing or closed");
            }
            if (!initializationComplete || !initialized) {
                throw new IllegalStateException("Plugin instance lease is not initialized");
            }
            if (executing) {
                throw new IllegalStateException("Concurrent execution on one plugin instance lease is not supported");
            }
            executing = true;
            executionThread = Thread.currentThread();
            target = delegate;
        }

        if (!(target instanceof AbstractPlugin)
                && !SessionPluginInvocationBudget.admitForExecution(context)) {
            return EmptyVariable.INSTANCE;
        }

        Throwable executionFailure = null;
        try {
            return target.execute(context);
        } catch (InterruptedException interrupted) {
            executionFailure = interrupted;
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (RuntimeException | Error failure) {
            executionFailure = failure;
            throw failure;
        } finally {
            synchronized (monitor) {
                executing = false;
                executionThread = null;
                lastExecutionFailure = executionFailure;
                monitor.notifyAll();
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public PluginMetadata getMetadata() {
        return requireUsable().getMetadata();
    }

    /**
     * Tests the guarded plugin's runtime type without exposing the delegate.
     *
     * @param pluginType expected plugin type
     * @return {@code true} when the leased instance is an instance of the type
     */
    public boolean isInstanceOf(Class<? extends Plugin> pluginType) {
        Objects.requireNonNull(pluginType, "Plugin type cannot be null");
        return pluginType.isInstance(requireUsable());
    }

    /**
     * Evaluates the condition of a leased {@link IfPlugin} without exposing its delegate.
     *
     * @param context execution context used for condition evaluation
     * @return {@code true} when the condition matches
     * @throws IllegalStateException when this lease does not wrap an {@link IfPlugin}
     */
    public boolean matchesCondition(DynamicScopeContext context) {
        Plugin plugin = requireUsable();
        if (!(plugin instanceof IfPlugin)) {
            throw new IllegalStateException("Plugin instance lease does not wrap an IfPlugin");
        }
        return ((IfPlugin) plugin).matchesCondition(context);
    }

    /**
     * Runtime-owned instances cannot be initialized a second time through the lease.
     *
     * @param configuration ignored; initialization belongs to the factory
     * @throws IllegalStateException because a lease cannot be initialized directly
     */
    @Override
    public void initialize(PluginConfiguration configuration) {
        throw new IllegalStateException("Plugin instances are initialized by RuntimePluginFactory");
    }

    /** {@inheritDoc} */
    @Override
    public void validateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        requireUsable().validateConfiguration(configuration);
    }

    /** {@inheritDoc} */
    @Override
    public boolean isInitialized() {
        synchronized (monitor) {
            return !closed && initialized;
        }
    }

    /** {@inheritDoc} Closing the lease performs final disposal. */
    @Override
    public void cleanup() {
        close();
    }

    /** {@inheritDoc} */
    @Override
    public Plugin getParentPlugin() {
        Plugin parent = requireUsable().getParentPlugin();
        if (parent == null || parent instanceof PluginInstanceLease) {
            return parent;
        }
        PluginInstanceLease parentLease = owner.findLeaseForPlugin(parent);
        return parentLease == null ? parent : parentLease;
    }

    /** {@inheritDoc} */
    @Override
    public void setParentPlugin(Plugin parentPlugin) {
        Plugin parentHandle = parentPlugin;
        if (parentPlugin != null && !(parentPlugin instanceof PluginInstanceLease)) {
            PluginInstanceLease parentLease = owner.findLeaseForPlugin(parentPlugin);
            if (parentLease != null) {
                parentHandle = parentLease;
            }
        }
        requireUsable().setParentPlugin(parentHandle);
    }

    /** {@inheritDoc} */
    @Override
    public int getRunningLevel() {
        return requireUsable().getRunningLevel();
    }

    /**
     * Closes this lease and performs final plugin disposal exactly once.
     * If interrupted while draining, the lease remains closing and a later
     * close can resume the wait; the interrupt flag is restored.
     *
     * @throws IllegalStateException if interrupted while draining or if final disposal fails
     */
    @Override
    public void close() {
        try {
            closeInternal();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                "Interrupted while waiting for plugin instance execution to exit; lease remains closing",
                interrupted);
        }
    }

    void closeFromRuntime() throws InterruptedException {
        closeInternal();
    }

    private void closeInternal() throws InterruptedException {
        final Plugin target;
        synchronized (monitor) {
            if (closed) {
                return;
            }
            if (executing && executionThread == Thread.currentThread()) {
                throw new IllegalStateException("A plugin cannot close its own lease from execute()");
            }
            closing = true;
            while (!initializationComplete || executing || disposalStarted) {
                monitor.wait();
                if (closed) {
                    return;
                }
            }
            disposalStarted = true;
            target = delegate;
        }

        Throwable disposalFailure = null;
        try {
            if (target != null) {
                target.cleanup();
            }
        } catch (RuntimeException | Error failure) {
            disposalFailure = failure;
        } finally {
            synchronized (monitor) {
                closed = true;
                initialized = false;
                delegate = null;
                monitor.notifyAll();
            }
            owner.releaseLease(this);
        }

        if (disposalFailure != null) {
            Throwable primary;
            synchronized (monitor) {
                primary = lastExecutionFailure;
            }
            if (primary != null) {
                Throwable rootFailure = primaryCause(primary);
                if (rootFailure != disposalFailure) {
                    rootFailure.addSuppressed(disposalFailure);
                }
            } else if (disposalFailure instanceof Error) {
                throw (Error) disposalFailure;
            } else {
                throw (RuntimeException) disposalFailure;
            }
        }
    }

    private static Throwable primaryCause(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private Plugin requireUsable() {
        synchronized (monitor) {
            if (closed || closing || !initializationComplete || !initialized) {
                throw new IllegalStateException("Plugin instance lease is closing or closed");
            }
            return delegate;
        }
    }
    /**
     * Weak-key map with identity rather than equals/hashCode semantics.
     *
     * <p>Values must not strongly retain their keys. A closed PluginInstanceLease
     * clears its delegate, so a disposed plugin can be collected. The weak identity
     * entry remains while the plugin is otherwise reachable, preserving rejection
     * of a construction port that tries to reuse that same instance after close.</p>
     */
    static final class IdentityWeakMap<K, V> {
        private final ReferenceQueue<K> staleKeys = new ReferenceQueue<>();
        private final Map<IdentityWeakReference<K>, V> entries = new HashMap<>();

        synchronized boolean containsKey(K key) {
            expungeStaleEntries();
            return entries.containsKey(new IdentityWeakReference<>(key));
        }

        synchronized V get(K key) {
            expungeStaleEntries();
            return entries.get(new IdentityWeakReference<>(key));
        }

        synchronized void put(K key, V value) {
            expungeStaleEntries();
            entries.put(new IdentityWeakReference<>(key, staleKeys), value);
        }

        synchronized void clear() {
            entries.clear();
            while (staleKeys.poll() != null) {
                // Drain references already enqueued for the cleared entries.
            }
        }

        @SuppressWarnings("unchecked")
        private void expungeStaleEntries() {
            Reference<? extends K> reference;
            while ((reference = staleKeys.poll()) != null) {
                entries.remove((IdentityWeakReference<K>) reference);
            }
        }

        private static final class IdentityWeakReference<T> extends WeakReference<T> {
            private final int identityHashCode;

            private IdentityWeakReference(T referent) {
                super(Objects.requireNonNull(referent, "Identity key cannot be null"));
                identityHashCode = System.identityHashCode(referent);
            }

            private IdentityWeakReference(T referent, ReferenceQueue<T> queue) {
                super(Objects.requireNonNull(referent, "Identity key cannot be null"), queue);
                identityHashCode = System.identityHashCode(referent);
            }

            @Override
            public int hashCode() {
                return identityHashCode;
            }

            @Override
            public boolean equals(Object other) {
                if (this == other) {
                    return true;
                }
                if (!(other instanceof IdentityWeakReference<?>)) {
                    return false;
                }
                T referent = get();
                return referent != null && referent == ((IdentityWeakReference<?>) other).get();
            }
        }
    }

}
