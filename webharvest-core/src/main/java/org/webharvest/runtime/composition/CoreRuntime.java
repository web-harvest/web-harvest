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

package org.webharvest.runtime.composition;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.webharvest.definition.ConfigFactory;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.registry.PluginGenerationDispatchResolver;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.scripting.jsr.JSRScriptEngineFactory;

/**
 * Framework-neutral Core runtime composition and lifecycle owner.
 *
 * <p>{@code CoreRuntime} is assembled with plain Java. It owns runtime identity,
 * one pinned plugin dispatch generation, a shared root/nested plugin factory,
 * a framework-neutral event port and a runtime resource manager. It is distinct
 * from the service/admission facade ({@code WebHarvestService}) and does not
 * require a Guice {@code Injector}.</p>
 *
 * <p><strong>Current scope (#422 execution integration):</strong> hosts may
 * compose a {@code Scraper} with this runtime so root and nested plugins share
 * one factory and pinned generation. Guice remains an optional host adapter via
 * {@link PluginConstructionPort}, not a kernel requirement.</p>
 */
public final class CoreRuntime implements AutoCloseable {

    private enum LifecycleState { OPEN, CLOSING, CLOSED }

    private final Object lifecycleLock = new Object();
    private final PluginInstanceLease.Owner leaseOwner = new CoreRuntimeLeaseOwner(this);
    private final List<PluginInstanceLease> leases = new ArrayList<>();
    // Weak identity keys allow disposed delegates to be collected while preserving
    // reuse rejection for any delegate that remains reachable elsewhere.
    private final PluginInstanceLease.IdentityWeakMap<Plugin, PluginInstanceLease> leasedInstances =
        new PluginInstanceLease.IdentityWeakMap<>();
    private LifecycleState lifecycleState = LifecycleState.OPEN;
    private boolean shutdownInProgress;

    private final String runtimeId;
    private final ImmutablePluginDispatchGeneration dispatchGeneration;
    private final PluginGenerationDispatchResolver dispatchResolver;
    private final RuntimeEventPort eventPort;
    private final RuntimePluginFactory pluginFactory;
    private final RuntimeResourceManager resourceManager;
    private final RuntimeBuiltInServices builtInServices;
    private final PluginConstructionPort constructionPort;
    private final boolean ownsEventPort;
    private final boolean ownsResourceManager;


    private CoreRuntime(String runtimeId,
                        ImmutablePluginDispatchGeneration dispatchGeneration,
                        PluginGenerationDispatchResolver dispatchResolver,
                        RuntimeEventPort eventPort,
                        PluginConstructionPort constructionPort,
                        RuntimeResourceManager resourceManager,
                        RuntimeBuiltInServices builtInServices,
                        boolean ownsEventPort,
                        boolean ownsResourceManager) {
        this.runtimeId = runtimeId;
        this.dispatchGeneration = dispatchGeneration;
        this.dispatchResolver = Objects.requireNonNull(dispatchResolver, "dispatchResolver");
        this.eventPort = eventPort;
        this.constructionPort = resolvedConstructionPort(constructionPort);
        this.pluginFactory = new RuntimePluginFactory(
            dispatchGeneration,
            builtInServices.decorate(this.constructionPort),
            leaseOwner,
            this.dispatchResolver);
        this.resourceManager = resourceManager;
        this.builtInServices = builtInServices;
        this.ownsEventPort = ownsEventPort;
        this.ownsResourceManager = ownsResourceManager;
    }

    private static PluginConstructionPort resolvedConstructionPort(
            PluginConstructionPort constructionPort) {
        return constructionPort == null
            ? new ReflectivePluginConstructionPort()
            : constructionPort;
    }

    /**
     * Starts a plain-Java builder for a new Core runtime.
     *
     * @return new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns this runtime's stable identity.
     *
     * @return non-blank runtime id
     */
    public String getRuntimeId() {
        return runtimeId;
    }

    /**
     * Returns the immutable dispatch generation pinned for this runtime.
     *
     * @return pinned generation
     */
    public ImmutablePluginDispatchGeneration getDispatchGeneration() {
        return dispatchGeneration;
    }

    /**
     * Returns the runtime-owned event/notification port.
     *
     * @return event port
     */
    public RuntimeEventPort getEventPort() {
        return eventPort;
    }

    /**
     * Returns the factory used for both root and nested plugin construction.
     *
     * @return runtime plugin factory
     */
    public RuntimePluginFactory getPluginFactory() {
        return pluginFactory;
    }

    /**
     * Creates a plugin factory pinned to {@code generation} while sharing this runtime's lease
     * owner and decorated construction port.
     *
     * @param generation dispatch generation whose runtime id matches this runtime
     * @return factory using the supplied generation
     * @throws IllegalStateException when generation runtime id does not match this runtime
     */
    public RuntimePluginFactory createPluginFactory(ImmutablePluginDispatchGeneration generation) {
        Objects.requireNonNull(generation, "Generation cannot be null");
        String generationRuntimeId = generation.getGenerationId().getRuntimeId();
        if (!runtimeId.equals(generationRuntimeId)) {
            throw new IllegalStateException(
                "Dispatch generation runtime id '" + generationRuntimeId
                    + "' does not match CoreRuntime id '" + runtimeId + "'");
        }
        ensureOpen();
        return new RuntimePluginFactory(
            generation,
            builtInServices.decorate(constructionPort),
            leaseOwner,
            dispatchResolver);
    }

    /**
     * Creates a plugin factory pinned to {@code generation} with a matching qualified resolver.
     *
     * @param generation dispatch generation whose runtime id matches this runtime
     * @param dispatchResolver qualified resolver for the same descriptor snapshot as {@code generation}
     * @return factory using the supplied generation and resolver
     * @throws IllegalStateException when generation runtime id does not match this runtime
     */
    public RuntimePluginFactory createPluginFactory(
            ImmutablePluginDispatchGeneration generation,
            PluginGenerationDispatchResolver dispatchResolver) {
        Objects.requireNonNull(generation, "Generation cannot be null");
        Objects.requireNonNull(dispatchResolver, "dispatchResolver cannot be null");
        String generationRuntimeId = generation.getGenerationId().getRuntimeId();
        if (!runtimeId.equals(generationRuntimeId)) {
            throw new IllegalStateException(
                "Dispatch generation runtime id '" + generationRuntimeId
                    + "' does not match CoreRuntime id '" + runtimeId + "'");
        }
        ensureOpen();
        return new RuntimePluginFactory(
            generation,
            builtInServices.decorate(constructionPort),
            leaseOwner,
            dispatchResolver);
    }

    /**
     * Returns the runtime-lifetime resource manager.
     *
     * @return resource manager
     */
    public RuntimeResourceManager getResourceManager() {
        return resourceManager;
    }

    /**
     * Returns the typed built-in services available to plugins constructed by this runtime.
     *
     * @return runtime-scoped built-in services
     */
    public RuntimeBuiltInServices getBuiltInServices() {
        return builtInServices;
    }

    /**
     * Creates and initializes a guarded lease for {@code elementName} through
     * the runtime-owned pinned dispatch generation. The caller owns the lease
     * and should close it when finished; runtime shutdown drains any lease left open.
     *
     * @param elementName XML local element name or approved alias
     * @param configuration plugin configuration
     * @return initialized plugin-instance lease
     */
    public PluginInstanceLease createPlugin(String elementName, PluginConfiguration configuration) {
        ensureOpen();
        return pluginFactory.create(elementName, configuration);
    }

    /**
     * Returns whether this runtime still accepts construction and resource use.
     *
     * @return {@code true} when open
     */
    public boolean isOpen() {
        synchronized (lifecycleLock) {
            return lifecycleState == LifecycleState.OPEN;
        }
    }

    /**
     * Rejects new leases, drains accepted executions, and disposes outstanding
     * plugin instances in reverse creation order before closing owned resources.
     * The owned event port is closed last.
     *
     * <p>If interrupted while a lease is still executing or initializing, the
     * runtime remains CLOSING, keeps dependent resources open, restores the
     * interrupt flag and permits a later close call to resume the drain. Other
     * close failures are aggregated after all remaining shutdown steps.</p>
     *
     * @throws IllegalStateException if shutdown is interrupted or a close action fails
     */
    @Override
    public void close() {
        synchronized (lifecycleLock) {
            if (lifecycleState == LifecycleState.CLOSED) {
                return;
            }
            while (shutdownInProgress) {
                try {
                    lifecycleLock.wait();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(
                        "Interrupted while waiting for Core runtime shutdown: " + runtimeId, interrupted);
                }
                if (lifecycleState == LifecycleState.CLOSED) {
                    return;
                }
            }
            shutdownInProgress = true;
            lifecycleState = LifecycleState.CLOSING;
        }

        Throwable failure = null;
        boolean completed = false;
        try {
            // Leases are appended on registration. Retire newest first so nested
            // children are disposed before the parents that created them.
            while (true) {
                PluginInstanceLease lease;
                synchronized (lifecycleLock) {
                    if (leases.isEmpty()) {
                        break;
                    }
                    lease = leases.get(leases.size() - 1);
                }
                try {
                    lease.closeFromRuntime();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(
                        "Interrupted while draining plugin instances; Core runtime remains CLOSING: "
                            + runtimeId, interrupted);
                } catch (RuntimeException | Error leaseFailure) {
                    failure = mergeCloseFailure(failure, leaseFailure);
                    synchronized (lifecycleLock) {
                        if (leases.contains(lease)) {
                            throw new IllegalStateException(
                                "Plugin lease failed before reaching terminal disposal; runtime remains CLOSING: "
                                    + runtimeId,
                                leaseFailure);
                        }
                    }
                }
            }

            if (ownsResourceManager) {
                try {
                    resourceManager.close();
                } catch (RuntimeException | Error resourceFailure) {
                    failure = mergeCloseFailure(failure, resourceFailure);
                }
            }
            if (ownsEventPort) {
                try {
                    eventPort.close();
                } catch (RuntimeException | Error eventFailure) {
                    failure = mergeCloseFailure(failure, eventFailure);
                }
            }

            synchronized (lifecycleLock) {
                lifecycleState = LifecycleState.CLOSED;
                leasedInstances.clear();
            }
            completed = true;
            if (failure != null) {
                throwCloseFailure(failure);
            }
        } finally {
            synchronized (lifecycleLock) {
                shutdownInProgress = false;
                if (!completed && lifecycleState != LifecycleState.CLOSED) {
                    lifecycleState = LifecycleState.CLOSING;
                }
                lifecycleLock.notifyAll();
            }
        }
    }

    private PluginInstanceLease registerProvisionalLeaseInternal() {
        synchronized (lifecycleLock) {
            if (lifecycleState != LifecycleState.OPEN) {
                throw new IllegalStateException("Core runtime is closing or closed: " + runtimeId);
            }
            PluginInstanceLease lease = new PluginInstanceLease(leaseOwner);
            leases.add(lease);
            return lease;
        }
    }

    private void registerPluginInstanceInternal(PluginInstanceLease lease, Plugin plugin) {
        synchronized (lifecycleLock) {
            if (leasedInstances.containsKey(plugin)) {
                throw new IllegalStateException(
                    "Plugin construction port reused an instance already leased by this Core runtime: "
                        + plugin.getClass().getName());
            }
            leasedInstances.put(plugin, lease);
        }
    }

    private PluginInstanceLease findLeaseForPluginInternal(Plugin plugin) {
        synchronized (lifecycleLock) {
            return leasedInstances.get(plugin);
        }
    }

    private void releaseLeaseInternal(PluginInstanceLease lease) {
        synchronized (lifecycleLock) {
            // Keep the weak identity entry as a tombstone while the delegate remains
            // reachable, so a construction port cannot reuse a disposed instance.
            // The weak key is expunged after the delegate becomes unreachable.
            leases.remove(lease);
        }
    }

    private static final class CoreRuntimeLeaseOwner implements PluginInstanceLease.Owner {
        private final CoreRuntime runtime;

        private CoreRuntimeLeaseOwner(CoreRuntime runtime) {
            this.runtime = runtime;
        }

        @Override
        public PluginInstanceLease registerProvisionalLease() {
            return runtime.registerProvisionalLeaseInternal();
        }

        @Override
        public void registerPluginInstance(PluginInstanceLease lease, Plugin plugin) {
            runtime.registerPluginInstanceInternal(lease, plugin);
        }

        @Override
        public PluginInstanceLease findLeaseForPlugin(Plugin plugin) {
            return runtime.findLeaseForPluginInternal(plugin);
        }

        @Override
        public void releaseLease(PluginInstanceLease lease) {
            runtime.releaseLeaseInternal(lease);
        }
    }

    private static Throwable mergeCloseFailure(Throwable current, Throwable next) {
        if (current == null) {
            return next;
        }
        if (next instanceof Error && !(current instanceof Error)) {
            next.addSuppressed(current);
            return next;
        }
        if (current != next) {
            current.addSuppressed(next);
        }
        return current;
    }

    private static void throwCloseFailure(Throwable failure) {
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        throw (RuntimeException) failure;
    }

    private void ensureOpen() {
        synchronized (lifecycleLock) {
            if (lifecycleState != LifecycleState.OPEN) {
                throw new IllegalStateException("Core runtime is closing or closed: " + runtimeId);
            }
        }
    }

    /**
     * Plain-Java builder for {@link CoreRuntime}.
     */
    public static final class Builder {
        private String runtimeId;
        private ImmutablePluginDispatchGeneration dispatchGeneration;
        private PluginGenerationDispatchResolver dispatchResolver;
        private boolean localNameDispatchOnlyForTests;
        private RuntimeEventPort eventPort;
        private PluginConstructionPort constructionPort;
        private RuntimeResourceManager resourceManager;
        private ConfigFactory configFactory;
        private ScriptEngineFactory scriptEngineFactory;
        private String workingDirectory;

        private Builder() {
        }

        /**
         * Sets an explicit runtime identity.
         *
         * @param runtimeId non-blank runtime id
         * @return this builder
         */
        public Builder runtimeId(String runtimeId) {
            this.runtimeId = runtimeId;
            return this;
        }

        /**
         * Supplies a pre-built dispatch generation.
         *
         * <p>When omitted, the builder publishes the approved core mapping set
         * under this runtime's identity.</p>
         *
         * @param dispatchGeneration immutable generation
         * @return this builder
         */
        public Builder dispatchGeneration(ImmutablePluginDispatchGeneration dispatchGeneration) {
            this.dispatchGeneration = dispatchGeneration;
            return this;
        }

        /**
         * Supplies a qualified dispatch resolver aligned with the pinned generation.
         *
         * @param dispatchResolver qualified namespace resolver
         * @return this builder
         */
        public Builder dispatchResolver(PluginGenerationDispatchResolver dispatchResolver) {
            this.dispatchResolver = Objects.requireNonNull(
                    dispatchResolver, "dispatchResolver cannot be null");
            return this;
        }

        /**
         * Pins resolver and dispatch from one published registry generation tuple.
         *
         * @param registryGeneration published registry generation for this runtime
         * @return this builder
         * @throws IllegalStateException when the generation runtime id does not match {@link #runtimeId(String)}
         */
        public Builder registryGeneration(RuntimePluginRegistryGeneration registryGeneration) {
            Objects.requireNonNull(registryGeneration, "registryGeneration");
            String generationRuntimeId =
                    registryGeneration.getDispatchGeneration().getGenerationId().getRuntimeId();
            if (runtimeId != null && !runtimeId.equals(generationRuntimeId)) {
                throw new IllegalStateException(
                        "Registry generation runtime id '" + generationRuntimeId
                                + "' does not match CoreRuntime id '" + runtimeId + "'");
            }
            this.dispatchGeneration = registryGeneration.getDispatchGeneration();
            this.dispatchResolver =
                    PluginGenerationDispatchResolver.fromRegistryGeneration(registryGeneration);
            return this;
        }

        /**
         * Uses local-name-only dispatch (namespace ignored). For unit tests and minimal
         * built-in classpath hosts only; never use with managed extension generations.
         *
         * @return this builder
         */
        /**
         * @deprecated Local-name-only dispatch ignores namespace; tests should prefer
         *         explicit {@link PluginGenerationDispatchResolver} wiring. Scheduled for
         *         removal in the next major release.
         */
        @Deprecated
        public Builder localNameDispatchOnlyForTests() {
            this.localNameDispatchOnlyForTests = true;
            return this;
        }

        /**
         * Supplies a host-owned event port.
         *
         * <p>When omitted, the runtime creates and owns a
         * {@link SynchronousRuntimeEventPort}.</p>
         *
         * @param eventPort event port
         * @return this builder
         */
        public Builder eventPort(RuntimeEventPort eventPort) {
            this.eventPort = eventPort;
            return this;
        }

        /**
         * Supplies a host construction port.
         *
         * <p>When omitted, the runtime uses {@link ReflectivePluginConstructionPort}.</p>
         *
         * @param constructionPort construction port
         * @return this builder
         */
        public Builder constructionPort(PluginConstructionPort constructionPort) {
            this.constructionPort = constructionPort;
            return this;
        }

        /**
         * Supplies a host-owned resource manager.
         *
         * <p>When omitted, the runtime creates and owns a
         * {@link RuntimeResourceManager}.</p>
         *
         * @param resourceManager resource manager
         * @return this builder
         */
        public Builder resourceManager(RuntimeResourceManager resourceManager) {
            this.resourceManager = resourceManager;
            return this;
        }

        /**
         * Supplies a host-owned configuration factory for {@code IncludePlugin}.
         *
         * <p>The supplied factory is borrowed and is never closed by this runtime.
         * When omitted, the runtime creates a plain-Java factory backed by
         * {@link StreamingXmlParser}.</p>
         *
         * @param configFactory host-owned configuration factory
         * @return this builder
         */
        public Builder configFactory(ConfigFactory configFactory) {
            this.configFactory = Objects.requireNonNull(configFactory, "Config factory cannot be null");
            return this;
        }

        /**
         * Supplies a host-owned script engine factory for {@code ScriptPlugin}.
         *
         * <p>The supplied factory is borrowed and is never closed by this runtime.
         * When omitted, the runtime creates one {@link JSRScriptEngineFactory}
         * instance scoped to this runtime.</p>
         *
         * @param scriptEngineFactory host-owned script engine factory
         * @return this builder
         */
        public Builder scriptEngineFactory(ScriptEngineFactory scriptEngineFactory) {
            this.scriptEngineFactory = Objects.requireNonNull(
                scriptEngineFactory, "Script engine factory cannot be null");
            return this;
        }

        /**
         * Sets the working directory supplied to {@code FilePlugin} instances
         * that are not already configured by a host construction adapter.
         *
         * @param workingDirectory non-blank directory path
         * @return this builder
         * @throws IllegalArgumentException when the path is null or blank
         */
        public Builder workingDirectory(String workingDirectory) {
            if (workingDirectory == null || workingDirectory.trim().isEmpty()) {
                throw new IllegalArgumentException("Working directory cannot be null or blank");
            }
            this.workingDirectory = workingDirectory;
            return this;
        }

        /**
         * Builds an open {@link CoreRuntime}.
         *
         * @return runtime composition owner
         * @throws IllegalArgumentException when configured identity/generation inputs are invalid
         * @throws IllegalStateException when a supplied generation belongs to a different runtime id
         */
        public CoreRuntime build() {
            String resolvedRuntimeId = resolveRuntimeId();
            boolean ownsEventPort = eventPort == null;
            RuntimeEventPort resolvedEventPort =
                ownsEventPort ? new SynchronousRuntimeEventPort() : eventPort;
            boolean ownsResourceManager = resourceManager == null;
            RuntimeResourceManager resolvedResourceManager =
                ownsResourceManager ? new RuntimeResourceManager() : resourceManager;
            ImmutablePluginDispatchGeneration resolvedGeneration =
                resolveGeneration(resolvedRuntimeId);
            ConfigFactory resolvedConfigFactory = configFactory != null
                ? configFactory
                : source -> new XMLConfig(source, new StreamingXmlParser());
            ScriptEngineFactory runtimeDefaultScriptEngineFactory = new JSRScriptEngineFactory();
            String resolvedWorkingDirectory = workingDirectory != null
                ? workingDirectory
                : System.getProperty("user.dir", ".");
            RuntimeBuiltInServices resolvedBuiltInServices = new RuntimeBuiltInServices(
                resolvedResourceManager,
                resolvedConfigFactory,
                scriptEngineFactory,
                runtimeDefaultScriptEngineFactory,
                resolvedWorkingDirectory);
            PluginGenerationDispatchResolver resolver;
            if (dispatchResolver != null) {
                resolver = dispatchResolver;
            } else if (localNameDispatchOnlyForTests && dispatchGeneration != null) {
                resolver = PluginGenerationDispatchResolver.forPinnedLocalDispatch(resolvedGeneration);
            } else {
                resolver = PluginGenerationDispatchResolver.forBuiltInCatalog(resolvedRuntimeId);
            }
            return new CoreRuntime(
                resolvedRuntimeId,
                resolvedGeneration,
                resolver,
                resolvedEventPort,
                constructionPort,
                resolvedResourceManager,
                resolvedBuiltInServices,
                ownsEventPort,
                ownsResourceManager);
        }

        private String resolveRuntimeId() {
            if (runtimeId == null || runtimeId.trim().isEmpty()) {
                return "runtime-" + UUID.randomUUID();
            }
            return runtimeId.trim();
        }

        private ImmutablePluginDispatchGeneration resolveGeneration(String resolvedRuntimeId) {
            if (dispatchGeneration == null) {
                return CorePluginsRegistrar.coreDispatchBuilder()
                    .buildForRuntime(resolvedRuntimeId);
            }
            Objects.requireNonNull(dispatchGeneration, "Dispatch generation cannot be null");
            String generationRuntimeId = dispatchGeneration.getGenerationId().getRuntimeId();
            if (!resolvedRuntimeId.equals(generationRuntimeId)) {
                throw new IllegalStateException(
                    "Dispatch generation runtime id '" + generationRuntimeId
                        + "' does not match CoreRuntime id '" + resolvedRuntimeId + "'");
            }
            return dispatchGeneration;
        }
    }
}
