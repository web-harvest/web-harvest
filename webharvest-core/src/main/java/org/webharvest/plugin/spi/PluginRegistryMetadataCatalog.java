package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Metadata and capability catalog projection for one published descriptor registry generation.
 *
 * <p>Views are derived exclusively from an immutable {@link ImmutablePluginDescriptorRegistry.Snapshot}.
 * No provider classes are loaded and live Core dispatch is not modified.</p>
 */
public final class PluginRegistryMetadataCatalog {

    private final String generationId;
    private final List<PluginDescriptorProjection.ProjectedComponent> components;
    private final Map<String, PluginDescriptorProjection.ProjectedComponent> byXmlLocalName;
    private final PluginCapabilityCatalog capabilityCatalog;

    private PluginRegistryMetadataCatalog(
            String generationId,
            List<PluginDescriptorProjection.ProjectedComponent> components,
            Map<String, PluginDescriptorProjection.ProjectedComponent> byXmlLocalName,
            PluginCapabilityCatalog capabilityCatalog) {
        this.generationId = generationId;
        this.components = components;
        this.byXmlLocalName = byXmlLocalName;
        this.capabilityCatalog = capabilityCatalog;
    }

    /**
     * Projects the built-in Core catalog into a metadata catalog for its published snapshot.
     *
     * @return metadata catalog backed by the built-in registry generation
     * @throws IllegalStateException if the built-in catalog cannot be published
     */
    public static PluginRegistryMetadataCatalog fromBuiltInCatalog() {
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeBuiltInOnly(null, List.of(), null);
        if (!composed.accepted()) {
            throw new IllegalStateException(
                    "Built-in catalog composition failed: " + composed.diagnostics());
        }
        return fromSnapshot(composed.snapshot());
    }

    /**
     * Builds a metadata catalog from an already published registry snapshot.
     *
     * @param snapshot published descriptor registry generation
     * @return immutable metadata catalog view for that generation
     */
    public static PluginRegistryMetadataCatalog fromSnapshot(
            ImmutablePluginDescriptorRegistry.Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        List<PluginCapabilityDescriptor> capabilities = new ArrayList<>();
        for (PluginDescriptorProjection.ProjectedComponent component : snapshot.projection().components()) {
            capabilities.addAll(component.capabilities());
        }
        capabilities.sort(Comparator.comparing(PluginCapabilityDescriptor::providerId)
                .thenComparing(PluginCapabilityDescriptor::pluginId)
                .thenComparing(PluginCapabilityDescriptor::capabilityId));

        Map<String, PluginDescriptorProjection.ProjectedComponent> byXmlLocalName =
                new TreeMap<>();
        for (PluginDescriptorProjection.ProjectedComponent component
                : snapshot.projection().components()) {
            indexXmlName(byXmlLocalName, component.xmlName().localName(), component);
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                indexXmlName(byXmlLocalName, alias.localName(), component);
            }
        }

        return new PluginRegistryMetadataCatalog(
                snapshot.generationId(),
                List.copyOf(snapshot.projection().components()),
                Map.copyOf(byXmlLocalName),
                new PluginCapabilityCatalog(capabilities));
    }

    private static void indexXmlName(
            Map<String, PluginDescriptorProjection.ProjectedComponent> index,
            String localName,
            PluginDescriptorProjection.ProjectedComponent component) {
        PluginDescriptorProjection.ProjectedComponent previous = index.putIfAbsent(localName, component);
        if (previous != null && !previous.pluginId().equals(component.pluginId())) {
            throw new IllegalArgumentException(
                    "Snapshot declares conflicting owners for XML name " + localName);
        }
    }

    /**
     * Returns the registry generation identity backing this catalog.
     *
     * @return descriptor snapshot generation identity
     */
    public String generationId() {
        return generationId;
    }

    /**
     * Returns projected components in deterministic provider/plugin order.
     *
     * @return immutable component list from the snapshot projection
     */
    public List<PluginDescriptorProjection.ProjectedComponent> components() {
        return components;
    }

    /**
     * Looks up a projected component by XML local name or alias.
     *
     * @param localName XML local element name
     * @return matching projected component when present
     */
    public Optional<PluginDescriptorProjection.ProjectedComponent> findByXmlLocalName(String localName) {
        if (localName == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byXmlLocalName.get(localName));
    }

    /**
     * Returns the capability catalog derived from the same snapshot generation.
     *
     * @return immutable capability catalog projection
     */
    public PluginCapabilityCatalog capabilityCatalog() {
        return capabilityCatalog;
    }
}
