package org.webharvest.runtime.registry;

import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.ConfigPlugin;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.WHConstants;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.semantic.NamespaceAliasTable;

/**
 * Dispatch-generation admission for projected registry components.
 *
 * <p>Shared by generation-bound semantic indexing and headless capability introspection.
 * Admission is qualified by dispatch binding to the component's plugin identity, not by
 * local name alone.</p>
 */
public final class RegistryGenerationDispatchAdmission {

    private RegistryGenerationDispatchAdmission() {
    }

    /**
     * @param component projected registry component
     * @param dispatch active dispatch generation
     * @return whether the component is admitted for grammar and dispatch for this generation
     * @deprecated use {@link #admitsProjectedComponent(PluginDescriptorProjection.ProjectedComponent, ImmutablePluginDispatchGeneration, Map)}
     */
    @Deprecated
    public static boolean admitsProjectedComponent(
            PluginDescriptorProjection.ProjectedComponent component,
            ImmutablePluginDispatchGeneration dispatch) {
        return admitsProjectedComponent(component, dispatch, Map.of());
    }

    /**
     * @param component projected registry component
     * @param dispatch active dispatch generation
     * @param classesByPluginId plugin id to implementation class bindings for this generation
     * @return whether the component is admitted using qualified dispatch binding
     */
    public static boolean admitsProjectedComponent(
            PluginDescriptorProjection.ProjectedComponent component,
            ImmutablePluginDispatchGeneration dispatch,
            Map<String, Class<? extends Plugin>> classesByPluginId) {
        Objects.requireNonNull(component, "component");
        Objects.requireNonNull(dispatch, "dispatch");
        Objects.requireNonNull(classesByPluginId, "classesByPluginId");
        String localName = component.xmlName().localName();
        if ("config".equals(localName)) {
            return true;
        }
        Class<? extends Plugin> expected = classesByPluginId.get(component.pluginId());
        if (expected == null) {
            return false;
        }
        if (dispatchesPlugin(dispatch, component.xmlName(), expected)) {
            return true;
        }
        for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
            if (dispatchesPlugin(dispatch, alias, expected)) {
                return true;
            }
        }
        return false;
    }

    private static boolean dispatchesPlugin(
            ImmutablePluginDispatchGeneration dispatch,
            PluginProviderDescriptor.XmlName xmlName,
            Class<? extends Plugin> expectedClass) {
        Class<? extends Plugin> bound = dispatch.getPluginClass(xmlName.localName());
        return bound != null && bound.equals(expectedClass);
    }

    /**
     * Resolves an implementation class for one namespace-qualified element using the same
     * qualified admission rules as semantic indexing.
     *
     * @param namespaceUri document namespace from configuration
     * @param localName XML local name
     * @param dispatch active dispatch generation
     * @param classesByPluginId plugin id to class bindings
     * @param snapshot descriptor snapshot for the generation
     * @param namespaceAliases namespace canonicalization table
     * @return bound class when exactly one admitted component matches, otherwise {@code null}
     */
    public static Class<? extends Plugin> resolveExecutablePluginClass(
            String namespaceUri,
            String localName,
            ImmutablePluginDispatchGeneration dispatch,
            Map<String, Class<? extends Plugin>> classesByPluginId,
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            NamespaceAliasTable namespaceAliases) {
        Objects.requireNonNull(dispatch, "dispatch");
        Objects.requireNonNull(classesByPluginId, "classesByPluginId");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(namespaceAliases, "namespaceAliases");
        if (localName == null || localName.trim().isEmpty()) {
            return null;
        }
        String canonicalNs = namespaceAliases.canonicalize(namespaceUri);
        String trimmedLocal = localName.trim();
        Class<? extends Plugin> systemPlugin = resolveBuiltInSystemPlugin(canonicalNs, trimmedLocal);
        if (systemPlugin != null) {
            return systemPlugin;
        }
        Class<? extends Plugin> admitted = null;
        for (PluginDescriptorProjection.ProjectedComponent component : snapshot.projection().components()) {
            Class<? extends Plugin> match = matchAdmittedComponent(
                    canonicalNs,
                    trimmedLocal,
                    component,
                    dispatch,
                    classesByPluginId,
                    namespaceAliases);
            if (match != null) {
                if (admitted != null && !admitted.equals(match)) {
                    return null;
                }
                admitted = match;
            }
        }
        return admitted;
    }

    private static Class<? extends Plugin> matchAdmittedComponent(
            String canonicalNs,
            String localName,
            PluginDescriptorProjection.ProjectedComponent component,
            ImmutablePluginDispatchGeneration dispatch,
            Map<String, Class<? extends Plugin>> classesByPluginId,
            NamespaceAliasTable namespaceAliases) {
        if (qualifiedNameMatches(canonicalNs, localName, component.xmlName(), namespaceAliases)
                && admitsProjectedComponent(component, dispatch, classesByPluginId)) {
            return classesByPluginId.get(component.pluginId());
        }
        for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
            if (qualifiedNameMatches(canonicalNs, localName, alias, namespaceAliases)
                    && admitsProjectedComponent(component, dispatch, classesByPluginId)) {
                return classesByPluginId.get(component.pluginId());
            }
        }
        return null;
    }

    private static boolean qualifiedNameMatches(
            String canonicalNs,
            String localName,
            PluginProviderDescriptor.XmlName xmlName,
            NamespaceAliasTable namespaceAliases) {
        String componentNamespaceUri = xmlName.namespaceUri();
        if (componentNamespaceUri == null || componentNamespaceUri.isEmpty()) {
            componentNamespaceUri = WHConstants.XMLNS_CORE;
        }
        String componentCanonical = namespaceAliases.canonicalize(componentNamespaceUri);
        return xmlName.localName().equals(localName)
                && namespacesMatchForQualifiedDispatch(canonicalNs, componentCanonical);
    }

    private static boolean namespacesMatchForQualifiedDispatch(
            String documentCanonical,
            String componentCanonical) {
        if (documentCanonical.equals(componentCanonical)) {
            return true;
        }
        if (WHConstants.XMLNS_CORE_10.equals(documentCanonical)
                && WHConstants.XMLNS_CORE.equals(componentCanonical)) {
            return true;
        }
        if (WHConstants.XMLNS_CORE.equals(documentCanonical)
                && WHConstants.XMLNS_CORE_10.equals(componentCanonical)) {
            return true;
        }
        if (legacyCore20Namespace(documentCanonical)
                && WHConstants.XMLNS_CORE.equals(componentCanonical)) {
            return true;
        }
        return false;
    }

    /**
     * Resolves built-in system elements that are intentionally omitted from the
     * palette-oriented descriptor catalog but remain valid nested Core XML.
     */
    private static Class<? extends Plugin> resolveBuiltInSystemPlugin(
            String canonicalNamespace,
            String localName) {
        if (!"config".equals(localName)) {
            return null;
        }
        if (!namespacesMatchForQualifiedDispatch(canonicalNamespace, WHConstants.XMLNS_CORE)) {
            return null;
        }
        return ConfigPlugin.class;
    }

    private static boolean legacyCore20Namespace(String namespaceUri) {
        return "http://web-harvest.sourceforge.net/schema/2.0/core".equals(namespaceUri)
                || "http://web-harvest/schema/2.0/core".equals(namespaceUri);
    }
}