package org.webharvest.runtime.registry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginCapabilityCatalog;
import org.webharvest.plugin.spi.PluginCapabilityDescriptor;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.plugin.spi.PluginRegistryMetadataCatalog;

/**
 * Headless capability introspection for one pinned {@link RuntimePluginRegistryGeneration}.
 *
 * <p>Views include only components admitted by the generation's dispatch table (and their
 * declared capabilities). No plugin classes are loaded and no global metadata catalog is used.</p>
 */
public final class RegistryGenerationCapabilityIntrospection {

    /**
     * One dispatch-admitted plugin projection.
     *
     * @param providerId contributing provider identity
     * @param pluginId logical plugin identity
     * @param namespaceUri primary XML namespace URI
     * @param xmlLocalName primary XML local name
     * @param xmlAliasLocalNames compatibility alias local names in deterministic order
     * @param dispatchRegistered whether the primary local name is in the dispatch generation
     * @param capabilities declared semantic capabilities for this plugin
     */
    public record AdmittedPluginView(
            String providerId,
            String pluginId,
            String namespaceUri,
            String xmlLocalName,
            List<String> xmlAliasLocalNames,
            boolean dispatchRegistered,
            List<PluginCapabilityDescriptor> capabilities) {
        /** Validates record invariants. */
        public AdmittedPluginView {
            Objects.requireNonNull(providerId, "providerId");
            Objects.requireNonNull(pluginId, "pluginId");
            Objects.requireNonNull(namespaceUri, "namespaceUri");
            Objects.requireNonNull(xmlLocalName, "xmlLocalName");
            xmlAliasLocalNames = List.copyOf(
                    Objects.requireNonNull(xmlAliasLocalNames, "xmlAliasLocalNames"));
            capabilities = List.copyOf(Objects.requireNonNull(capabilities, "capabilities"));
        }
    }

    private final String descriptorGenerationId;
    private final RegistryGenerationId dispatchLifetimeId;
    private final List<AdmittedPluginView> admittedPlugins;
    private final PluginCapabilityCatalog admittedCapabilities;

    private RegistryGenerationCapabilityIntrospection(
            String descriptorGenerationId,
            RegistryGenerationId dispatchLifetimeId,
            List<AdmittedPluginView> admittedPlugins,
            PluginCapabilityCatalog admittedCapabilities) {
        this.descriptorGenerationId = descriptorGenerationId;
        this.dispatchLifetimeId = dispatchLifetimeId;
        this.admittedPlugins = admittedPlugins;
        this.admittedCapabilities = admittedCapabilities;
    }

    /**
     * Projects dispatch-admitted plugins and capabilities from {@code generation}.
     *
     * @param generation captured registry generation
     * @return immutable introspection view
     */
    public static RegistryGenerationCapabilityIntrospection fromGeneration(
            RuntimePluginRegistryGeneration generation) {
        Objects.requireNonNull(generation, "generation");
        ImmutablePluginDispatchGeneration dispatch = generation.getDispatchGeneration();
        PluginRegistryMetadataCatalog metadataCatalog = generation.getMetadataCatalog();

        List<AdmittedPluginView> plugins = new ArrayList<>();
        List<PluginCapabilityDescriptor> capabilities = new ArrayList<>();

        Map<String, Class<? extends Plugin>> bindings = generation.getClassesByPluginId();
        for (PluginDescriptorProjection.ProjectedComponent component : metadataCatalog.components()) {
            if (!RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                    component, dispatch, bindings)) {
                continue;
            }
            String namespaceUri = component.xmlName().namespaceUri();
            if (namespaceUri == null || namespaceUri.isBlank()) {
                namespaceUri = org.webharvest.WHConstants.XMLNS_CORE;
            }
            List<String> aliases = new ArrayList<>();
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                aliases.add(alias.localName());
            }
            aliases.sort(Comparator.naturalOrder());

            boolean dispatchRegistered = dispatch.contains(component.xmlName().localName());
            plugins.add(new AdmittedPluginView(
                    component.providerId(),
                    component.pluginId(),
                    namespaceUri,
                    component.xmlName().localName(),
                    aliases,
                    dispatchRegistered,
                    component.capabilities()));
            capabilities.addAll(component.capabilities());
        }

        plugins.sort(Comparator.comparing(AdmittedPluginView::providerId)
                .thenComparing(AdmittedPluginView::pluginId));
        capabilities.sort(Comparator.comparing(PluginCapabilityDescriptor::providerId)
                .thenComparing(PluginCapabilityDescriptor::pluginId)
                .thenComparing(PluginCapabilityDescriptor::capabilityId));

        return new RegistryGenerationCapabilityIntrospection(
                generation.getSnapshot().generationId(),
                dispatch.getGenerationId(),
                List.copyOf(plugins),
                new PluginCapabilityCatalog(capabilities));
    }

    /**
     * @return descriptor snapshot generation identity
     */
    public String descriptorGenerationId() {
        return descriptorGenerationId;
    }

    /**
     * @return dispatch generation lifetime identity for this introspection snapshot
     */
    public RegistryGenerationId dispatchLifetimeId() {
        return dispatchLifetimeId;
    }

    /**
     * @return dispatch-admitted plugin projections in deterministic order
     */
    public List<AdmittedPluginView> admittedPlugins() {
        return admittedPlugins;
    }

    /**
     * @return capability descriptors for {@link #admittedPlugins()} only
     */
    public PluginCapabilityCatalog admittedCapabilities() {
        return admittedCapabilities;
    }

    /**
     * Finds an admitted plugin when its primary XML local name or alias matches {@code localName}.
     *
     * @param localName XML local element name
     * @return matching admitted plugin when present and still dispatch-admitted
     */
    public Optional<AdmittedPluginView> findAdmittedPluginByXmlLocalName(String localName) {
        if (localName == null || localName.isBlank()) {
            return Optional.empty();
        }
        for (AdmittedPluginView plugin : admittedPlugins) {
            if (localName.equals(plugin.xmlLocalName()) || plugin.xmlAliasLocalNames().contains(localName)) {
                return Optional.of(plugin);
            }
        }
        return Optional.empty();
    }
}