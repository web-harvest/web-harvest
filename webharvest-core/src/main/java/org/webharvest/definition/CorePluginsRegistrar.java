/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.definition;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.webharvest.plugin.spi.CoreBuiltinShadowDispatchAdapter;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Manually registers core plugins as one immutable dispatch generation.
 *
 * <p>v2.2.x ULTRA-LEAN architecture: replaces CorePluginsPostProcessor. Bootstrap
 * builds the complete 49-entry mapping set, then publishes it atomically so
 * concurrent readers never observe a partially registered core set.</p>
 *
 * @author Robert Bala
 * @since 2.2.0
 */
public class CorePluginsRegistrar {

    private static final Logger LOG = LoggerFactory.getLogger(CorePluginsRegistrar.class);
    private static boolean initialized = false;

    private CorePluginsRegistrar() {
    }

    /**
     * Builds the approved 49-entry core XML dispatch mapping set without publishing it.
     *
     * <p>XML names and aliases are read from the published built-in descriptor
     * snapshot. Callers that own a runtime instance should finish the builder with
     * {@link ImmutablePluginDispatchGeneration.Builder#buildForRuntime(String)} so the
     * generation identity is scoped to that runtime. The legacy process-global
     * bootstrap path continues to use {@link #registerCorePlugins()}.</p>
     *
     * @return builder containing the canonical core element → plugin class mappings
     */
    public static ImmutablePluginDispatchGeneration.Builder coreDispatchBuilder() {
        return CoreBuiltinSnapshotDispatch.builder();
    }

    /**
     * Registers all core plugins as one published immutable generation.
     */
    public static synchronized void registerCorePlugins() {
        if (initialized) {
            LOG.debug("Core plugins already registered");
            return;
        }

        LOG.info("Registering core plugins...");

        ImmutablePluginDispatchGeneration generation = coreDispatchBuilder().build();
        CoreBuiltinShadowDispatchAdapter.fromBuiltInCatalog().verifyOrThrow(generation);

        CorePluginRegistry.getInstance().publish(generation);

        LOG.info("Registered 49 core plugins (including historical variable aliases, body wrappers, and legacy "
                + "set-var compatibility alias) as generation {}", generation.getGenerationId());
        initialized = true;
    }

    /**
     * Resets the initialized flag and clears the published generation (for testing).
     */
    public static synchronized void reset() {
        initialized = false;
        CorePluginRegistry.getInstance().clear();
        LOG.info("Core plugins registry reset");
    }
}
