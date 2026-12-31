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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.registry.PluginGenerationDispatchResolver;
import org.webharvest.runtime.registry.QualifiedDispatchRejectedException;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Creates initialized plugin-instance leases from one pinned dispatch generation.
 *
 * <p>Every successful creation returns the only supported handle to that
 * runtime-created instance. A lease is registered before construction and
 * initialization, so runtime shutdown can drain even a partially initialized
 * instance. A standalone factory uses a private lease owner; a CoreRuntime
 * supplies itself as the owner and coordinates shutdown.</p>
 */
public final class RuntimePluginFactory {

    private final ImmutablePluginDispatchGeneration generation;
    private final PluginConstructionPort constructionPort;
    private final PluginInstanceLease.Owner leaseOwner;
    private final PluginGenerationDispatchResolver dispatchResolver;

    /**
     * Creates a standalone factory with its own lease identity registry.
     *
     * <p><strong>Built-in classpath test helper only.</strong> Resolves by XML local name and
     * ignores namespace; cannot admit managed extension plugins safely.</p>
     *
     * @param generation non-null pinned dispatch generation
     * @param constructionPort non-null construction port
     * @deprecated Use {@link #forRegistryGeneration(RuntimePluginRegistryGeneration, PluginConstructionPort)}
     *         or pass an explicit qualified {@link PluginGenerationDispatchResolver}.
     */
    @Deprecated
    public RuntimePluginFactory(ImmutablePluginDispatchGeneration generation,
                                PluginConstructionPort constructionPort) {
        this(
                generation,
                constructionPort,
                new StandaloneLeaseOwner(),
                PluginGenerationDispatchResolver.forPinnedLocalDispatch(generation));
    }

    /**
     * Creates a factory with an explicit qualified dispatch resolver.
     *
     * @param generation pinned dispatch generation
     * @param constructionPort construction port
     * @param dispatchResolver qualified namespace resolver for this generation
     */
    public RuntimePluginFactory(
            ImmutablePluginDispatchGeneration generation,
            PluginConstructionPort constructionPort,
            PluginGenerationDispatchResolver dispatchResolver) {
        this(
                generation,
                constructionPort,
                new StandaloneLeaseOwner(),
                dispatchResolver);
    }

    /**
     * @deprecated built-in classpath tests only; supply an explicit qualified resolver instead
     */
    @Deprecated
    RuntimePluginFactory(ImmutablePluginDispatchGeneration generation,
                         PluginConstructionPort constructionPort,
                         PluginInstanceLease.Owner leaseOwner) {
        this(
                generation,
                constructionPort,
                leaseOwner,
                PluginGenerationDispatchResolver.forPinnedLocalDispatch(generation));
    }

    /**
     * Creates a factory that resolves plugins with namespace-qualified dispatch admission.
     *
     * @param registryGeneration pinned registry snapshot and bindings
     * @param constructionPort construction port
     * @return qualified factory
     */
    public static RuntimePluginFactory forRegistryGeneration(
            RuntimePluginRegistryGeneration registryGeneration,
            PluginConstructionPort constructionPort) {
        Objects.requireNonNull(registryGeneration, "registryGeneration");
        return new RuntimePluginFactory(
                registryGeneration.getDispatchGeneration(),
                constructionPort,
                new StandaloneLeaseOwner(),
                PluginGenerationDispatchResolver.fromRegistryGeneration(registryGeneration));
    }

    RuntimePluginFactory(ImmutablePluginDispatchGeneration generation,
                         PluginConstructionPort constructionPort,
                         PluginInstanceLease.Owner leaseOwner,
                         PluginGenerationDispatchResolver dispatchResolver) {
        this.generation = Objects.requireNonNull(generation, "Generation cannot be null");
        this.constructionPort = Objects.requireNonNull(
            constructionPort, "Construction port cannot be null");
        this.leaseOwner = Objects.requireNonNull(leaseOwner, "Lease owner cannot be null");
        this.dispatchResolver = Objects.requireNonNull(
                dispatchResolver, "dispatchResolver cannot be null");
    }

    /**
     * Returns the pinned dispatch generation used by this factory.
     *
     * @return immutable generation
     */
    public ImmutablePluginDispatchGeneration getGeneration() {
        return generation;
    }

    /**
     * Creates and initializes a lease for {@code elementName}.
     *
     * @param elementName XML local element name, including approved aliases
     * @param configuration plugin configuration; may be {@code null} when the plugin permits it
     * @return guarded lease for the initialized plugin
     * @throws IllegalArgumentException when the element is unmapped or configuration is invalid
     * @throws IllegalStateException when construction or initialization fails
     * @throws org.webharvest.runtime.registry.QualifiedDispatchRejectedException when namespace-qualified
     *         admission rejects the element
     */
    public PluginInstanceLease create(String elementName, PluginConfiguration configuration) {
        if (elementName == null || elementName.trim().isEmpty()) {
            throw new IllegalArgumentException("Element name cannot be null or empty");
        }
        String localName = elementName.trim();
        String namespaceUri = configuration == null ? null : configuration.getNamespace();
        if (configuration != null
                && configuration.getElementName() != null
                && !configuration.getElementName().trim().isEmpty()) {
            localName = configuration.getElementName().trim();
        }
        Class<? extends Plugin> pluginClass = dispatchResolver.resolveClass(
                namespaceUri, localName, generation);
        if (pluginClass == null) {
            throw new QualifiedDispatchRejectedException(
                "No plugin admitted for namespace-qualified element '"
                    + localName + "' (namespace '"
                    + namespaceUri + "') in generation "
                    + generation.getGenerationId());
        }
        return create(pluginClass, configuration);
    }

    /**
     * Creates and initializes a lease for {@code pluginClass}.
     *
     * @param pluginClass non-null implementation class
     * @param configuration plugin configuration; may be {@code null} when the plugin permits it
     * @return guarded lease for the initialized plugin
     * @throws IllegalArgumentException when configuration validation fails
     * @throws IllegalStateException when construction or initialization fails
     */
    public PluginInstanceLease create(Class<? extends Plugin> pluginClass, PluginConfiguration configuration) {
        Objects.requireNonNull(pluginClass, "Plugin class cannot be null");
        PluginInstanceLease lease = leaseOwner.registerProvisionalLease();
        try {
            Plugin plugin = constructionPort.create(pluginClass);
            lease.attach(plugin);
            plugin.initialize(configuration);
            lease.markInitializationComplete();
            return lease;
        } catch (PluginValidationException validationFailure) {
            lease.markInitializationFailed();
            lease.rollback(validationFailure);
            throw new IllegalArgumentException(
                "Invalid configuration for plugin '" + pluginClass.getName() + "': "
                    + validationFailure.getMessage(),
                validationFailure);
        } catch (PluginException initializationFailure) {
            lease.markInitializationFailed();
            lease.rollback(initializationFailure);
            throw new IllegalStateException(
                "Failed to initialize plugin '" + pluginClass.getName() + "'",
                initializationFailure);
        } catch (RuntimeException | Error constructionOrInitializationFailure) {
            lease.markInitializationFailed();
            lease.rollback(constructionOrInitializationFailure);
            throw constructionOrInitializationFailure;
        }
    }

    /** Lease registry used only when a factory is constructed outside CoreRuntime. */
    private static final class StandaloneLeaseOwner implements PluginInstanceLease.Owner {
        private final List<PluginInstanceLease> leases = new ArrayList<>();
        // Weak identity keys preserve duplicate-instance detection without retaining
        // disposed plugin delegates for the lifetime of a standalone factory.
        private final PluginInstanceLease.IdentityWeakMap<Plugin, PluginInstanceLease> instances =
            new PluginInstanceLease.IdentityWeakMap<>();

        @Override
        public synchronized PluginInstanceLease registerProvisionalLease() {
            PluginInstanceLease lease = new PluginInstanceLease(this);
            leases.add(lease);
            return lease;
        }

        @Override
        public synchronized void registerPluginInstance(PluginInstanceLease lease, Plugin plugin) {
            if (instances.containsKey(plugin)) {
                throw new IllegalStateException(
                    "Plugin construction port reused an instance already leased by this factory: "
                        + plugin.getClass().getName());
            }
            instances.put(plugin, lease);
        }

        @Override
        public synchronized PluginInstanceLease findLeaseForPlugin(Plugin plugin) {
            return instances.get(plugin);
        }

        @Override
        public synchronized void releaseLease(PluginInstanceLease lease) {
            // Retain the weak identity tombstone while the delegate is externally live;
            // it rejects reuse but cannot keep the disposed delegate alive.
            leases.remove(lease);
        }
    }
}
