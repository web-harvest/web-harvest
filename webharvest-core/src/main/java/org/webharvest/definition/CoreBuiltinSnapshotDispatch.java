/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.definition;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.CoreBuiltinDescriptorCatalog;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.CoreBuiltinShadowXmlNameResolver;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Builds Core XML dispatch mappings from the authoritative built-in descriptor snapshot.
 *
 * <p>XML local names and aliases are read from {@link ImmutablePluginDescriptorRegistry}.
 * Implementation classes are read from {@link CoreBuiltinPluginClassBindings}.
 * Lookup fails closed when a snapshot name cannot be bound to exactly one built-in class.</p>
 */
public final class CoreBuiltinSnapshotDispatch {

    private CoreBuiltinSnapshotDispatch() {
    }

    /**
     * Builds the Core dispatch mapping set from the published built-in snapshot.
     *
     * @return builder containing every snapshot XML name and alias
     * @throws IllegalStateException if the snapshot cannot be published or bound
     */
    public static ImmutablePluginDispatchGeneration.Builder builder() {
        ImmutablePluginDescriptorRegistry.Snapshot snapshot =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog().snapshot();
        CoreBuiltinPluginClassBindings.verifyMatchesCatalog();
        return dispatchBuilderFromSnapshot(
                snapshot, CoreBuiltinPluginClassBindings.classesByPluginId());
    }

    /**
     * Builds dispatch mappings from one exact descriptor snapshot and verified class bindings.
     *
     * @param snapshot authoritative descriptor snapshot generation
     * @param classesByPluginId plugin id to implementation class map
     * @return builder containing every snapshot XML name and alias
     * @throws IllegalStateException when bindings are incomplete, collide or invalid for the snapshot
     */
    public static ImmutablePluginDispatchGeneration.Builder dispatchBuilderFromSnapshot(
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            Map<String, Class<? extends Plugin>> classesByPluginId) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(classesByPluginId, "classesByPluginId");
        ImmutablePluginDispatchGeneration.Builder builder =
                ImmutablePluginDispatchGeneration.builder();
        Set<String> registeredNames = new LinkedHashSet<>();
        Set<String> boundPluginIds = new LinkedHashSet<>();

        for (PluginDescriptorProjection.ProjectedComponent component
                : snapshot.projection().components()) {
            Class<? extends Plugin> pluginClass = classesByPluginId.get(component.pluginId());
            if (pluginClass == null) {
                throw new IllegalStateException(
                        "No class binding for snapshot plugin " + component.pluginId());
            }
            boundPluginIds.add(component.pluginId());
            putName(builder, registeredNames, component.xmlName(), pluginClass);
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                putName(builder, registeredNames, alias, pluginClass);
            }
        }

        if (!boundPluginIds.equals(classesByPluginId.keySet())) {
            throw new IllegalStateException(
                    "Class bindings do not match snapshot plugin identities");
        }
        if (registeredNames.size() != CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT
                && snapshot.providers().size() == 1
                && CoreBuiltinDescriptorCatalog.PROVIDER_ID.equals(
                        snapshot.providers().get(0).providerId())) {
            throw new IllegalStateException(
                    "Snapshot dispatch registered " + registeredNames.size()
                            + " names; expected "
                            + CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT);
        }
        return builder;
    }

    private static void putName(
            ImmutablePluginDispatchGeneration.Builder builder,
            Set<String> registeredNames,
            PluginProviderDescriptor.XmlName xmlName,
            Class<? extends Plugin> pluginClass) {
        String localName = xmlName.localName();
        if (!registeredNames.add(localName)) {
            throw new IllegalStateException("Duplicate snapshot XML name " + localName);
        }
        builder.put(localName, pluginClass);
    }
}