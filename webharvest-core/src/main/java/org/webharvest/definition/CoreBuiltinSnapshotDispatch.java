/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.definition;

import java.util.HashMap;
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
        Set<String> registeredQualifiedNames = new LinkedHashSet<>();
        Map<String, Class<? extends Plugin>> dispatchByLocalName = new HashMap<>();
        Set<String> boundPluginIds = new LinkedHashSet<>();

        for (PluginDescriptorProjection.ProjectedComponent component
                : snapshot.projection().components()) {
            Class<? extends Plugin> pluginClass = classesByPluginId.get(component.pluginId());
            if (pluginClass == null) {
                throw new IllegalStateException(
                        "No class binding for snapshot plugin " + component.pluginId());
            }
            boundPluginIds.add(component.pluginId());
            registerQualifiedName(
                    registeredQualifiedNames,
                    dispatchByLocalName,
                    component.xmlName(),
                    pluginClass);
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                registerQualifiedName(
                        registeredQualifiedNames,
                        dispatchByLocalName,
                        alias,
                        pluginClass);
            }
        }

        for (Map.Entry<String, Class<? extends Plugin>> entry : dispatchByLocalName.entrySet()) {
            builder.put(entry.getKey(), entry.getValue());
        }

        if (!boundPluginIds.equals(classesByPluginId.keySet())) {
            throw new IllegalStateException(
                    "Class bindings do not match snapshot plugin identities");
        }
        if (dispatchByLocalName.size() != CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT
                && snapshot.providers().size() == 1
                && CoreBuiltinDescriptorCatalog.PROVIDER_ID.equals(
                        snapshot.providers().get(0).providerId())) {
            throw new IllegalStateException(
                    "Snapshot dispatch registered " + dispatchByLocalName.size()
                            + " names; expected "
                            + CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT);
        }
        return builder;
    }

    private static void registerQualifiedName(
            Set<String> registeredQualifiedNames,
            Map<String, Class<? extends Plugin>> dispatchByLocalName,
            PluginProviderDescriptor.XmlName xmlName,
            Class<? extends Plugin> pluginClass) {
        String qualifiedName = qualifiedNameKey(xmlName);
        if (!registeredQualifiedNames.add(qualifiedName)) {
            throw new IllegalStateException("Duplicate snapshot qualified XML name " + qualifiedName);
        }
        String localName = xmlName.localName();
        Class<? extends Plugin> existing = dispatchByLocalName.get(localName);
        if (existing != null && !existing.equals(pluginClass)) {
            throw new IllegalStateException(
                    "Dispatch qualified-name collision for local name '"
                            + localName
                            + "': "
                            + existing.getName()
                            + " vs "
                            + pluginClass.getName());
        }
        dispatchByLocalName.put(localName, pluginClass);
    }

    private static String qualifiedNameKey(PluginProviderDescriptor.XmlName xmlName) {
        return xmlName.namespaceUri() + "\u0000" + xmlName.localName();
    }
}