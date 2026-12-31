/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.registry;

import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.semantic.GenerationBoundPluginAdmission;
import org.webharvest.semantic.PluginDescriptorIndex;
import org.webharvest.semantic.PluginResolution;

/**
 * Resolves executable plugin classes from namespace-qualified XML names against one
 * pinned descriptor snapshot and dispatch generation.
 */
public final class PluginGenerationDispatchResolver {

    private final PluginDescriptorIndex index;
    private final Map<String, Class<? extends Plugin>> classesByPluginId;

    private PluginGenerationDispatchResolver(
            PluginDescriptorIndex index,
            Map<String, Class<? extends Plugin>> classesByPluginId) {
        this.index = Objects.requireNonNull(index, "index");
        this.classesByPluginId = Objects.requireNonNull(classesByPluginId, "classesByPluginId");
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
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation),
                generation.getClassesByPluginId());
    }

    /**
     * Builds a resolver for the authoritative built-in catalog snapshot.
     *
     * @return qualified dispatch resolver for built-in plugins
     */
    public static PluginGenerationDispatchResolver forBuiltInCatalog() {
        return fromRegistryGeneration(
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("builtin-catalog-resolver"));
    }

    /**
     * Resolves the plugin implementation class for a namespace-qualified element.
     *
     * @param namespaceUri document namespace URI from plugin configuration
     * @param localName XML local element name
     * @param dispatch pinned dispatch generation (must match the resolver generation)
     * @return implementation class when qualified admission succeeds, otherwise {@code null}
     */
    public Class<? extends Plugin> resolveClass(
            String namespaceUri,
            String localName,
            ImmutablePluginDispatchGeneration dispatch) {
        Objects.requireNonNull(dispatch, "dispatch");
        PluginResolution resolution = index.resolve(namespaceUri, localName);
        if (!GenerationBoundPluginAdmission.isRuntimeExecutable(resolution)) {
            return null;
        }
        return classesByPluginId.get(
                resolution.getDescriptor().orElseThrow().getId());
    }
}