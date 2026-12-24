package org.webharvest.plugin.spi;

import java.util.List;
import java.util.Set;

/**
 * Built-in descriptor examples that use the same preview contract as external
 * providers.
 *
 * <p>These examples are data-only. They do not register plugins, replace
 * {@code CorePluginsRegistrar}, or load implementation classes.</p>
 */
public final class CoreBuiltinDescriptorExamples {

    private CoreBuiltinDescriptorExamples() {
    }

    /**
     * Returns a built-in HTTP provider descriptor with header-child constraints.
     *
     * @return immutable built-in provider descriptor
     */
    public static PluginProviderDescriptor httpProvider() {
        PluginProviderDescriptor.XmlName http =
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http");
        PluginProviderDescriptor.XmlName header =
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http-header");

        PluginProviderDescriptor.Component httpComponent = new PluginProviderDescriptor.Component(
                "http.fetch",
                "http.fetch.factory",
                http,
                List.of(),
                List.of("network.http"),
                List.of(),
                Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED,
                new PluginDescriptorConfigurationSchema("1", List.of(
                        new PluginDescriptorConfigurationSchema.Property(
                                "url",
                                PluginDescriptorConfigurationSchema.ValueType.URI,
                                true,
                                Set.of(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE),
                                null))),
                new PluginXmlCompositionConstraints(
                        List.of(),
                        PluginXmlCompositionConstraints.ChildPolicy.ALLOW_LIST,
                        List.of(header),
                        List.of(),
                        PluginXmlCompositionConstraints.BodyPolicy.ELEMENTS_ONLY));

        PluginProviderDescriptor.Component headerComponent = new PluginProviderDescriptor.Component(
                "http.header",
                "http.header.factory",
                header,
                List.of(),
                List.of(),
                List.of("http.fetch"),
                Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED,
                PluginDescriptorConfigurationSchema.empty(),
                new PluginXmlCompositionConstraints(
                        List.of(http),
                        PluginXmlCompositionConstraints.ChildPolicy.FORBID_CHILDREN,
                        List.of(),
                        List.of(),
                        PluginXmlCompositionConstraints.BodyPolicy.TEXT_ONLY));

        return new PluginProviderDescriptor(
                "webharvest.core.http",
                "2.3.1",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "webharvest-core",
                "builtin:webharvest-core",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN, "webharvest-core"),
                null,
                List.of(httpComponent, headerComponent));
    }
}
