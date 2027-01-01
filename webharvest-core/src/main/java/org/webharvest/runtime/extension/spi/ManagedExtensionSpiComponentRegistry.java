/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.spi;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import org.webharvest.plugin.spi.PluginInstance;
import org.webharvest.plugin.spi.PluginProvider;

/**
 * Generation-scoped SPI component bindings keyed by logical plugin id.
 *
 * <p>Populated when managed extensions are published; consumed by {@link ManagedExtensionSpiPlugin}
 * during execution. Cleared on each republication to avoid stale class loaders.</p>
 */
public final class ManagedExtensionSpiComponentRegistry {

    private static final ManagedExtensionSpiComponentRegistry INSTANCE = new ManagedExtensionSpiComponentRegistry();

    private final Map<String, SpiComponentBinding> bindingsByPluginId = new ConcurrentHashMap<>();
    private final Map<String, SpiComponentBinding> bindingsByQualifiedXmlName = new ConcurrentHashMap<>();

    private ManagedExtensionSpiComponentRegistry() {
    }

    /**
     * Returns the process-wide registry used for the current managed-extension publication.
     *
     * @return singleton registry
     */
    public static ManagedExtensionSpiComponentRegistry getInstance() {
        return INSTANCE;
    }

    /**
     * Replaces all bindings (typically before a new generation is published).
     *
     * @param bindings plugin id to SPI binding
     */
    public void replaceAll(Map<String, SpiComponentBinding> bindings) {
        Objects.requireNonNull(bindings, "bindings");
        bindingsByPluginId.clear();
        bindingsByQualifiedXmlName.clear();
        for (Map.Entry<String, SpiComponentBinding> entry : bindings.entrySet()) {
            SpiComponentBinding binding = entry.getValue();
            bindingsByPluginId.put(entry.getKey(), binding);
            bindingsByQualifiedXmlName.put(binding.qualifiedXmlKey(), binding);
        }
    }

    /**
     * Returns the binding for one admitted plugin id.
     *
     * @param pluginId logical plugin identity
     * @return binding or {@code null} when unknown
     */
    public SpiComponentBinding bindingFor(String pluginId) {
        Objects.requireNonNull(pluginId, "pluginId");
        return bindingsByPluginId.get(pluginId);
    }

    /**
     * Returns the binding for one admitted XML qualified name.
     *
     * @param namespaceUri element namespace URI
     * @param localName element local name
     * @return binding or {@code null} when unknown
     */
    public SpiComponentBinding bindingForQualifiedXml(String namespaceUri, String localName) {
        Objects.requireNonNull(namespaceUri, "namespaceUri");
        Objects.requireNonNull(localName, "localName");
        return bindingsByQualifiedXmlName.get(qualifiedXmlKey(namespaceUri, localName));
    }

    /**
     * Canonical qualified XML identity for registry lookup.
     *
     * @param namespaceUri element namespace URI
     * @param localName element local name
     * @return stable map key
     */
    public static String qualifiedXmlKey(String namespaceUri, String localName) {
        return "{" + namespaceUri + "}" + localName;
    }

    /**
     * One executable SPI component resolved from a verified managed artifact.
     *
     * @param providerId stable provider identity
     * @param componentId factory component identity from the descriptor
     * @param namespaceUri admitted element namespace URI from the descriptor
     * @param localName admitted element local name from the descriptor
     * @param provider prepared provider handle
     */
    public record SpiComponentBinding(
            String providerId,
            String componentId,
            String namespaceUri,
            String localName,
            PluginProvider provider) {

        /**
         * @return qualified XML name key for this component
         */
        public String qualifiedXmlKey() {
            return ManagedExtensionSpiComponentRegistry.qualifiedXmlKey(namespaceUri, localName);
        }

        /**
         * Creates a fresh plugin instance for one execution.
         *
         * @param hostContext narrow host context for the provider
         * @return initialized instance
         * @throws org.webharvest.plugin.spi.PluginException when instance creation fails
         */
        public PluginInstance newInstance(org.webharvest.plugin.spi.PluginHostContext hostContext)
                throws org.webharvest.plugin.spi.PluginException {
            return provider.create(componentId, hostContext);
        }
    }
}