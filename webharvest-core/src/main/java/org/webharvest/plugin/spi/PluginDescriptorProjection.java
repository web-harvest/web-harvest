package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Descriptor-only projection of provider metadata and semantic capabilities.
 *
 * <p>Projection reads immutable descriptor values. It does not resolve factory
 * identifiers, load plugin classes, construct providers, or execute plugins.</p>
 */
public final class PluginDescriptorProjection {

    private PluginDescriptorProjection() {
    }

    /**
     * Projects provider descriptors and capability declarations into one
     * deterministic metadata view.
     *
     * @param descriptors provider descriptors to project
     * @param capabilities capability descriptors to attach by provider and plugin identity
     * @return immutable projection ordered by provider and plugin identity
     */
    public static Result project(
            Collection<PluginProviderDescriptor> descriptors,
            Collection<PluginCapabilityDescriptor> capabilities) {
        Objects.requireNonNull(descriptors, "descriptors");
        Objects.requireNonNull(capabilities, "capabilities");

        Map<String, List<PluginCapabilityDescriptor>> capabilitiesByPlugin = new LinkedHashMap<>();
        for (PluginCapabilityDescriptor capability : capabilities) {
            PluginCapabilityDescriptor value = Objects.requireNonNull(
                    capability, "capabilities must not contain null");
            capabilitiesByPlugin
                    .computeIfAbsent(key(value.providerId(), value.pluginId()), ignored -> new ArrayList<>())
                    .add(value);
        }
        for (List<PluginCapabilityDescriptor> values : capabilitiesByPlugin.values()) {
            values.sort(Comparator.comparing(PluginCapabilityDescriptor::capabilityId));
        }

        List<ProjectedComponent> projected = new ArrayList<>();
        for (PluginProviderDescriptor descriptor : descriptors) {
            PluginProviderDescriptor provider = Objects.requireNonNull(
                    descriptor, "descriptors must not contain null");
            for (PluginProviderDescriptor.Component component : provider.components()) {
                List<PluginCapabilityDescriptor> attached = capabilitiesByPlugin.getOrDefault(
                        key(provider.providerId(), component.pluginId()), List.of());
                projected.add(new ProjectedComponent(
                        provider.providerId(),
                        component.pluginId(),
                        component.xmlName(),
                        component.aliases(),
                        component.configurationSchema(),
                        component.xmlConstraints(),
                        provider.provenance(),
                        provider.schemaDigest(),
                        List.copyOf(attached)));
            }
        }
        projected.sort(Comparator.comparing(ProjectedComponent::providerId)
                .thenComparing(ProjectedComponent::pluginId));
        return new Result(List.copyOf(projected));
    }

    private static String key(String providerId, String pluginId) {
        return providerId + '\0' + pluginId;
    }

    /**
     * One descriptor-only component projection.
     *
     * @param providerId contributing provider identity
     * @param pluginId logical plugin identity
     * @param xmlName primary XML name
     * @param aliases compatibility XML names
     * @param configurationSchema typed initialization schema
     * @param xmlConstraints parent, child and body constraints
     * @param provenance provider source metadata
     * @param schemaDigest canonical schema digest of the contributing provider
     * @param capabilities semantic capabilities declared for this plugin
     */
    public record ProjectedComponent(
            String providerId,
            String pluginId,
            PluginProviderDescriptor.XmlName xmlName,
            List<PluginProviderDescriptor.XmlName> aliases,
            PluginDescriptorConfigurationSchema configurationSchema,
            PluginXmlCompositionConstraints xmlConstraints,
            PluginDescriptorProvenance provenance,
            String schemaDigest,
            List<PluginCapabilityDescriptor> capabilities) {
    }

    /**
     * Immutable descriptor-only projection result.
     *
     * @param components projected components in deterministic order
     */
    public record Result(List<ProjectedComponent> components) {
        /** Creates an immutable projection result. */
        public Result {
            components = List.copyOf(Objects.requireNonNull(components, "components"));
        }
    }
}
