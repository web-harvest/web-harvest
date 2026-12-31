/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.registry;

import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.semantic.NamespaceAliasTable;

/**
 * Resolves executable plugin classes from namespace-qualified XML names against one
 * pinned descriptor snapshot and dispatch generation.
 */
public final class PluginGenerationDispatchResolver {

    private final RuntimePluginRegistryGeneration registryGeneration;
    private final ImmutablePluginDispatchGeneration pinnedLocalDispatch;
    private final boolean localDispatchOnly;

    private PluginGenerationDispatchResolver(
            RuntimePluginRegistryGeneration registryGeneration,
            ImmutablePluginDispatchGeneration pinnedLocalDispatch,
            boolean localDispatchOnly) {
        this.registryGeneration = registryGeneration;
        this.pinnedLocalDispatch = pinnedLocalDispatch;
        this.localDispatchOnly = localDispatchOnly;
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
        return new PluginGenerationDispatchResolver(generation, null, false);
    }

    /**
     * Builds a resolver for the authoritative built-in catalog snapshot.
     *
     * @param runtimeId owning runtime identity used for generation scoping
     * @return qualified dispatch resolver for built-in plugins
     */
    public static PluginGenerationDispatchResolver forBuiltInCatalog(String runtimeId) {
        Objects.requireNonNull(runtimeId, "runtimeId");
        return fromRegistryGeneration(
                RuntimePluginRegistryGeneration.bootstrapBuiltIn(runtimeId));
    }

    /**
     * Builds a resolver that admits only the local-name bindings on one dispatch table.
     *
     * <p>For unit tests and minimal runtimes that publish a dispatch map without a full
     * descriptor snapshot. Namespace URIs are not qualified in this mode.</p>
     *
     * @param dispatch pinned dispatch generation
     * @return local-dispatch resolver
     */
    public static PluginGenerationDispatchResolver forPinnedLocalDispatch(
            ImmutablePluginDispatchGeneration dispatch) {
        Objects.requireNonNull(dispatch, "dispatch");
        return new PluginGenerationDispatchResolver(null, dispatch, true);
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
        if (localName == null || localName.trim().isEmpty()) {
            return null;
        }
        if (localDispatchOnly) {
            if (!pinnedLocalDispatch.getGenerationId().equals(dispatch.getGenerationId())) {
                return null;
            }
            return dispatch.getPluginClass(localName.trim());
        }
        Objects.requireNonNull(registryGeneration, "registryGeneration");
        return RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                namespaceUri,
                localName.trim(),
                dispatch,
                registryGeneration.getClassesByPluginId(),
                registryGeneration.getSnapshot(),
                NamespaceAliasTable.coreDefaults());
    }
}