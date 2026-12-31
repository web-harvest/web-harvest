/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.registry;

import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.semantic.NamespaceAliasTable;

/**
 * Resolves executable plugin classes from namespace-qualified XML names against one
 * pinned descriptor snapshot and dispatch generation.
 */
public final class PluginGenerationDispatchResolver {

    private final ImmutablePluginDescriptorRegistry.Snapshot snapshot;
    private final Map<String, Class<? extends Plugin>> classesByPluginId;
    private final NamespaceAliasTable namespaceAliases;

    private PluginGenerationDispatchResolver(
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            Map<String, Class<? extends Plugin>> classesByPluginId,
            NamespaceAliasTable namespaceAliases) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.classesByPluginId = Objects.requireNonNull(classesByPluginId, "classesByPluginId");
        this.namespaceAliases = Objects.requireNonNull(namespaceAliases, "namespaceAliases");
    }

    /**
     * Builds a resolver for one published registry generation tuple.
     *
     * @param generation registry generation supplying snapshot and bindings
     * @return qualified dispatch resolver
     */
    public static PluginGenerationDispatchResolver fromRegistryGeneration(
            RuntimePluginRegistryGeneration generation) {
        Objects.requireNonNull(generation, "generation");
        return new PluginGenerationDispatchResolver(
                generation.getSnapshot(),
                generation.getClassesByPluginId(),
                NamespaceAliasTable.coreDefaults());
    }

    /**
     * Builds a resolver for the authoritative built-in catalog snapshot.
     *
     * @return qualified dispatch resolver for built-in plugins
     * @throws IllegalStateException when built-in composition fails
     */
    public static PluginGenerationDispatchResolver forBuiltInCatalog() {
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeBuiltInOnly(null, java.util.List.of(), null);
        if (!composed.accepted()) {
            throw new IllegalStateException(
                    "Built-in catalog composition failed: " + composed.diagnostics());
        }
        CoreBuiltinPluginClassBindings.verifyMatchesCatalog();
        return new PluginGenerationDispatchResolver(
                composed.snapshot(),
                CoreBuiltinPluginClassBindings.classesByPluginId(),
                NamespaceAliasTable.coreDefaults());
    }

    /**
     * Resolves the plugin implementation class for a namespace-qualified element.
     *
     * @param namespaceUri document namespace URI from plugin configuration
     * @param localName XML local element name
     * @param dispatch pinned dispatch generation
     * @return implementation class when qualified admission succeeds, otherwise {@code null}
     */
    public Class<? extends Plugin> resolveClass(
            String namespaceUri,
            String localName,
            ImmutablePluginDispatchGeneration dispatch) {
        return RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                namespaceUri,
                localName,
                dispatch,
                classesByPluginId,
                snapshot,
                namespaceAliases);
    }
}