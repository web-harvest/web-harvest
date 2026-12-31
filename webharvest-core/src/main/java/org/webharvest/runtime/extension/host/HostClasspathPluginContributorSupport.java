/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Builds {@link HostClasspathPluginContributor} values from {@link CorePlugin}-annotated classes.
 */
public final class HostClasspathPluginContributorSupport {

    private HostClasspathPluginContributorSupport() {
    }

    /**
     * Creates a contributor for one optional Maven module shipped on the host classpath.
     *
     * @param providerId stable provider identity
     * @param moduleArtifactId module artifact id used in provenance and digest metadata
     * @param requiredPermissions permissions declared on every component (may be empty)
     * @param pluginClasses concrete plugin implementation classes annotated with {@link CorePlugin}
     * @return contributor ready for {@link HostClasspathExtensionBootstrap}
     * @throws IllegalArgumentException when {@code pluginClasses} is empty or any class lacks {@link CorePlugin}
     */
    public static HostClasspathPluginContributor module(
            String providerId,
            String moduleArtifactId,
            Set<String> requiredPermissions,
            List<Class<? extends Plugin>> pluginClasses) {
        Objects.requireNonNull(providerId, "providerId");
        Objects.requireNonNull(moduleArtifactId, "moduleArtifactId");
        Objects.requireNonNull(requiredPermissions, "requiredPermissions");
        Objects.requireNonNull(pluginClasses, "pluginClasses");
        if (pluginClasses.isEmpty()) {
            throw new IllegalArgumentException("pluginClasses must not be empty");
        }
        List<PluginProviderDescriptor.Component> components = new ArrayList<>();
        Map<String, Class<? extends Plugin>> bindings = new LinkedHashMap<>();
        for (Class<? extends Plugin> pluginClass : pluginClasses) {
            CorePlugin marker = pluginClass.getAnnotation(CorePlugin.class);
            if (marker == null) {
                throw new IllegalArgumentException(
                        "Host classpath plugin missing @CorePlugin: " + pluginClass.getName());
            }
            String pluginId = pluginIdFor(providerId, marker.elementName());
            String factoryId = pluginId + ".factory";
            PluginProviderDescriptor.XmlName xmlName =
                    new PluginProviderDescriptor.XmlName(marker.namespace(), marker.elementName());
            components.add(new PluginProviderDescriptor.Component(
                    pluginId,
                    factoryId,
                    xmlName,
                    List.of(),
                    List.of(),
                    List.of(),
                    requiredPermissions,
                    PluginProviderDescriptor.InvocationMode.SERIALIZED));
            bindings.put(pluginId, pluginClass);
        }
        PluginProviderDescriptor descriptor = new PluginProviderDescriptor(
                providerId,
                "2.3.1",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                moduleArtifactId,
                "host-classpath:" + moduleArtifactId,
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH,
                        moduleArtifactId),
                null,
                components);
        Map<String, Class<? extends Plugin>> immutableBindings = Map.copyOf(bindings);
        return new HostClasspathPluginContributor() {
            @Override
            public PluginProviderDescriptor descriptor() {
                return descriptor;
            }

            @Override
            public Map<String, Class<? extends Plugin>> classBindingsByPluginId() {
                return immutableBindings;
            }
        };
    }

    private static String pluginIdFor(String providerId, String localName) {
        String suffix = localName.replace('-', '.');
        return providerId + "." + suffix;
    }
}