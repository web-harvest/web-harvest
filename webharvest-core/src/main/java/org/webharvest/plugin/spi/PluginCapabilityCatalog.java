package org.webharvest.plugin.spi;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Immutable deterministic projection of declared plugin capabilities.
 *
 * <p>The catalog operates exclusively on descriptor values. It does not discover
 * providers, resolve implementations, load classes, mutate a registry, or execute
 * plugin code.</p>
 */
public final class PluginCapabilityCatalog {

    private final NavigableMap<Identity, PluginCapabilityDescriptor> descriptors;
    private final List<PluginCapabilityDescriptor> orderedDescriptors;

    /**
     * Builds a catalog from capability descriptors.
     *
     * @param capabilities descriptors to project
     * @throws NullPointerException if the collection or one of its entries is null
     * @throws IllegalArgumentException if two descriptors have the same composite identity
     */
    public PluginCapabilityCatalog(Collection<PluginCapabilityDescriptor> capabilities) {
        Objects.requireNonNull(capabilities, "capabilities");
        NavigableMap<Identity, PluginCapabilityDescriptor> indexed = new TreeMap<>();
        for (PluginCapabilityDescriptor descriptor : capabilities) {
            PluginCapabilityDescriptor value = Objects.requireNonNull(
                    descriptor, "capabilities must not contain null");
            Identity identity = Identity.of(value);
            PluginCapabilityDescriptor previous = indexed.putIfAbsent(identity, value);
            if (previous != null) {
                throw new IllegalArgumentException("Duplicate capability identity: " + identity);
            }
        }
        this.descriptors = Collections.unmodifiableNavigableMap(indexed);
        this.orderedDescriptors = List.copyOf(indexed.values());
    }

    /**
     * Returns descriptors in deterministic composite-identity order.
     *
     * @return immutable descriptors ordered by provider, plugin, and capability identity
     */
    public List<PluginCapabilityDescriptor> descriptors() {
        return orderedDescriptors;
    }

    /**
     * Looks up a descriptor by its complete provider/plugin/capability identity.
     *
     * @param identity composite identity to find
     * @return the descriptor, or empty when no such identity is present
     */
    public Optional<PluginCapabilityDescriptor> find(Identity identity) {
        return Optional.ofNullable(descriptors.get(Objects.requireNonNull(identity, "identity")));
    }

    /**
     * Looks up a descriptor by its complete provider/plugin/capability identity.
     *
     * @param providerId provider identity
     * @param pluginId logical plugin identity
     * @param capabilityId capability identity
     * @return the descriptor, or empty when no such identity is present
     */
    public Optional<PluginCapabilityDescriptor> find(
            String providerId, String pluginId, String capabilityId) {
        return find(new Identity(providerId, pluginId, capabilityId));
    }

    /**
     * Composite identity of one capability contribution.
     *
     * @param providerId provider identity
     * @param pluginId logical plugin identity
     * @param capabilityId capability identity
     */
    public record Identity(String providerId, String pluginId, String capabilityId)
            implements Comparable<Identity> {

        /** Creates a validated composite identity. */
        public Identity {
            providerId = required(providerId, "providerId");
            pluginId = required(pluginId, "pluginId");
            capabilityId = required(capabilityId, "capabilityId");
        }

        /**
         * Creates the composite identity for a descriptor.
         *
         * @param descriptor descriptor whose identity is copied
         * @return the descriptor's composite identity
         */
        public static Identity of(PluginCapabilityDescriptor descriptor) {
            Objects.requireNonNull(descriptor, "descriptor");
            return new Identity(descriptor.providerId(), descriptor.pluginId(),
                    descriptor.capabilityId());
        }

        /**
         * Compares identities by provider, then plugin, then capability identifier.
         *
         * @param other identity to compare with
         * @return a negative, zero, or positive value as this identity is ordered before,
         *         equal to, or after the supplied identity
         */
        @Override
        public int compareTo(Identity other) {
            Objects.requireNonNull(other, "other");
            int providerComparison = providerId.compareTo(other.providerId);
            if (providerComparison != 0) {
                return providerComparison;
            }
            int pluginComparison = pluginId.compareTo(other.pluginId);
            return pluginComparison != 0
                    ? pluginComparison : capabilityId.compareTo(other.capabilityId);
        }

        private static String required(String value, String field) {
            Objects.requireNonNull(value, field);
            String normalized = value.trim();
            if (normalized.isEmpty()) {
                throw new IllegalArgumentException(field + " must not be blank");
            }
            return normalized;
        }

        /**
         * Returns a readable representation of the composite identity.
         *
         * @return provider, plugin, and capability identifiers in tuple form
         */
        @Override
        public String toString() {
            return "(" + providerId + ", " + pluginId + ", " + capabilityId + ")";
        }
    }
}
