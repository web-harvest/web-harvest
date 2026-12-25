package org.webharvest.plugin.spi;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Shadow XML name resolver backed by a published descriptor snapshot.
 *
 * <p>Resolution uses XML local names because the current Core dispatcher keys
 * mappings by local name. Aliases such as {@code set-var} and {@code set}
 * resolve to the same logical plugin. The resolver does not load provider
 * classes. Live class lookup remains a separate Core dispatch binding.</p>
 */
public final class CoreBuiltinShadowXmlNameResolver {

    private final ImmutablePluginDescriptorRegistry.Snapshot snapshot;

    /**
     * Creates a resolver over an already published snapshot.
     *
     * @param snapshot published descriptor snapshot
     */
    public CoreBuiltinShadowXmlNameResolver(ImmutablePluginDescriptorRegistry.Snapshot snapshot) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
    }

    /**
     * Publishes the built-in catalog and returns a shadow resolver for that snapshot.
     *
     * @return resolver backed by the built-in catalog snapshot
     * @throws IllegalStateException if the built-in catalog cannot be published
     */
    public static CoreBuiltinShadowXmlNameResolver fromBuiltInCatalog() {
        ImmutablePluginDescriptorRegistry.Publication publication =
                ImmutablePluginDescriptorRegistry.publish(
                        null,
                        List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                        List.of(),
                        null);
        if (!publication.accepted()) {
            throw new IllegalStateException(
                    "Built-in catalog publication failed: " + publication.diagnostics());
        }
        return new CoreBuiltinShadowXmlNameResolver(publication.snapshot());
    }

    /**
     * Resolves an XML local name or alias against the snapshot.
     *
     * @param localName XML local element name
     * @return matching resolution when the snapshot declares the name
     */
    public Optional<Resolution> resolve(String localName) {
        if (localName == null) {
            return Optional.empty();
        }
        return snapshot.findByXmlName(new PluginProviderDescriptor.XmlName("", localName))
                .map(component -> new Resolution(
                        localName,
                        component.pluginId(),
                        component.xmlName().localName(),
                        !localName.equals(component.xmlName().localName())));
    }

    /**
     * Returns the snapshot generation identity used by this resolver.
     *
     * @return descriptor snapshot generation identity
     */
    public String generationId() {
        return snapshot.generationId();
    }

    /**
     * Returns the published snapshot used by this resolver.
     *
     * @return descriptor snapshot backing this resolver
     */
    public ImmutablePluginDescriptorRegistry.Snapshot snapshot() {
        return snapshot;
    }

    /**
     * One shadow resolution of an XML local name.
     *
     * @param localName requested XML local name
     * @param pluginId logical plugin identity
     * @param primaryLocalName primary XML local name of the matched component
     * @param alias {@code true} when {@code localName} matched a declared alias
     */
    public record Resolution(
            String localName,
            String pluginId,
            String primaryLocalName,
            boolean alias) {
        /** Creates an immutable resolution. */
        public Resolution {
            localName = Objects.requireNonNull(localName, "localName");
            pluginId = Objects.requireNonNull(pluginId, "pluginId");
            primaryLocalName = Objects.requireNonNull(primaryLocalName, "primaryLocalName");
        }
    }
}
