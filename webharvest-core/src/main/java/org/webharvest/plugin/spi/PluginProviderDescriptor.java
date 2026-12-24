package org.webharvest.plugin.spi;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable, data-only contribution made by one plugin provider.
 *
 * <p>This descriptor is intended to be readable and validated before any provider
 * implementation class is loaded. It deliberately contains factory identifiers,
 * not {@link Class} references or provider instances. Provider identity, logical
 * component identity, and XML grammar names are separate values.</p>
 *
 * @param providerId stable identity of the provider
 * @param providerVersion provider release version
 * @param descriptorVersion version of this descriptor format
 * @param spiVersion version of the provider SPI
 * @param coreCompatibility supported Core version range
 * @param artifactId stable artifact coordinate or host-defined artifact identity
 * @param artifactDigest content digest of the immutable provider artifact
 * @param provenance source metadata for diagnostics; never an authorization grant
 * @param schemaDigest canonical digest of schema and composition metadata
 * @param components logical plugin contributions supplied by this provider
 */
public record PluginProviderDescriptor(
        String providerId,
        String providerVersion,
        String descriptorVersion,
        String spiVersion,
        VersionRange coreCompatibility,
        String artifactId,
        String artifactDigest,
        PluginDescriptorProvenance provenance,
        String schemaDigest,
        List<Component> components) {

    /**
     * Creates a descriptor using unspecified provenance and a computed schema digest.
     *
     * <p>This overload preserves the first provider-descriptor constructor while
     * new providers migrate to explicit provenance.</p>
     */
    public PluginProviderDescriptor(
            String providerId,
            String providerVersion,
            String descriptorVersion,
            String spiVersion,
            VersionRange coreCompatibility,
            String artifactId,
            String artifactDigest,
            List<Component> components) {
        this(providerId, providerVersion, descriptorVersion, spiVersion, coreCompatibility,
                artifactId, artifactDigest, PluginDescriptorProvenance.unspecified(artifactId),
                null, components);
    }

    /** Creates a validated immutable provider contribution value. */
    public PluginProviderDescriptor {
        providerId = required(providerId, "providerId");
        providerVersion = required(providerVersion, "providerVersion");
        descriptorVersion = required(descriptorVersion, "descriptorVersion");
        spiVersion = required(spiVersion, "spiVersion");
        coreCompatibility = Objects.requireNonNull(coreCompatibility, "coreCompatibility");
        artifactId = required(artifactId, "artifactId");
        artifactDigest = required(artifactDigest, "artifactDigest");
        provenance = provenance == null
                ? PluginDescriptorProvenance.unspecified(artifactId)
                : provenance;
        components = List.copyOf(Objects.requireNonNull(components, "components"));
        if (components.isEmpty()) {
            throw new IllegalArgumentException("components must not be empty");
        }
        String computedDigest = PluginDescriptorDigest.sha256(
                providerId, descriptorVersion, spiVersion, provenance, components);
        if (schemaDigest == null || schemaDigest.isBlank()) {
            schemaDigest = computedDigest;
        } else {
            schemaDigest = schemaDigest.trim();
            if (!schemaDigest.equals(computedDigest)) {
                throw new IllegalArgumentException("schemaDigest does not match descriptor metadata");
            }
        }
    }

    /**
     * Inclusive/exclusive Core compatibility bounds.
     *
     * <p>Version interpretation is owned by the host compatibility policy. The
     * descriptor preserves the declared values and does not silently substitute
     * a versioning scheme.</p>
     *
     * @param minimumInclusive minimum supported Core version, inclusive
     * @param maximumExclusive maximum supported Core version, exclusive; empty when unbounded
     */
    public record VersionRange(String minimumInclusive, String maximumExclusive) {
        /** Creates a non-empty compatibility range. */
        public VersionRange {
            minimumInclusive = required(minimumInclusive, "minimumInclusive");
            maximumExclusive = maximumExclusive == null ? "" : maximumExclusive.trim();
        }
    }

    /**
     * Expanded XML name; prefix and display spelling are intentionally excluded.
     *
     * @param namespaceUri namespace URI, or empty for no namespace
     * @param localName local element name
     */
    public record XmlName(String namespaceUri, String localName) {
        /** Creates an XML expanded name. */
        public XmlName {
            namespaceUri = namespaceUri == null ? "" : namespaceUri.trim();
            localName = required(localName, "localName");
        }
    }

    /** Provider-declared lifecycle invocation policy. */
    public enum InvocationMode {
        /** Host serializes calls to a provider instance. */
        SERIALIZED,
        /** Provider explicitly declares concurrent invocation support. */
        CONCURRENT
    }

    /**
     * One logical plugin/capability contribution.
     *
     * @param pluginId stable logical plugin identity, independent of provider and class name
     * @param factoryId host-resolved factory binding identifier
     * @param xmlName primary XML grammar expanded name
     * @param aliases explicit compatibility XML names
     * @param capabilityIds stable semantic capability identifiers
     * @param dependencies logical plugin IDs required by this component
     * @param requiredPermissions host policy permission identifiers
     * @param invocationMode provider instance invocation policy
     * @param configurationSchema typed initialization and value-source schema
     * @param xmlConstraints parent, child and body composition constraints
     */
    public record Component(
            String pluginId,
            String factoryId,
            XmlName xmlName,
            List<XmlName> aliases,
            List<String> capabilityIds,
            List<String> dependencies,
            Set<String> requiredPermissions,
            InvocationMode invocationMode,
            PluginDescriptorConfigurationSchema configurationSchema,
            PluginXmlCompositionConstraints xmlConstraints) {
        /**
         * Creates an immutable component contribution without a declared configuration schema.
         *
         * <p>This overload preserves the first contribution-model constructor while new
         * providers migrate to an explicit schema declaration.</p>
         */
        public Component(String pluginId, String factoryId, XmlName xmlName,
                List<XmlName> aliases, List<String> capabilityIds, List<String> dependencies,
                Set<String> requiredPermissions, InvocationMode invocationMode) {
            this(pluginId, factoryId, xmlName, aliases, capabilityIds, dependencies,
                    requiredPermissions, invocationMode, PluginDescriptorConfigurationSchema.empty(),
                    PluginXmlCompositionConstraints.unspecified());
        }

        /**
         * Creates an immutable component contribution with a schema and unspecified
         * composition constraints.
         *
         * @param pluginId stable logical plugin identity
         * @param factoryId host-resolved factory binding identifier
         * @param xmlName primary XML grammar expanded name
         * @param aliases explicit compatibility XML names
         * @param capabilityIds stable semantic capability identifiers
         * @param dependencies logical plugin IDs required by this component
         * @param requiredPermissions host policy permission identifiers
         * @param invocationMode provider instance invocation policy
         * @param configurationSchema typed initialization schema
         */
        public Component(String pluginId, String factoryId, XmlName xmlName,
                List<XmlName> aliases, List<String> capabilityIds, List<String> dependencies,
                Set<String> requiredPermissions, InvocationMode invocationMode,
                PluginDescriptorConfigurationSchema configurationSchema) {
            this(pluginId, factoryId, xmlName, aliases, capabilityIds, dependencies,
                    requiredPermissions, invocationMode, configurationSchema,
                    PluginXmlCompositionConstraints.unspecified());
        }

        /** Creates an immutable component contribution. */
        public Component {
            pluginId = required(pluginId, "pluginId");
            factoryId = required(factoryId, "factoryId");
            xmlName = Objects.requireNonNull(xmlName, "xmlName");
            aliases = List.copyOf(Objects.requireNonNull(aliases, "aliases"));
            capabilityIds = normalizedStrings(capabilityIds, "capabilityIds");
            dependencies = normalizedStrings(dependencies, "dependencies");
            requiredPermissions = Set.copyOf(Objects.requireNonNull(requiredPermissions, "requiredPermissions"));
            if (requiredPermissions.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("requiredPermissions must not contain blank values");
            }
            invocationMode = Objects.requireNonNull(invocationMode, "invocationMode");
            configurationSchema = Objects.requireNonNull(configurationSchema, "configurationSchema");
            xmlConstraints = xmlConstraints == null
                    ? PluginXmlCompositionConstraints.unspecified()
                    : xmlConstraints;
        }
    }

    private static String required(String value, String field) {
        Objects.requireNonNull(value, field);
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return normalized;
    }

    private static List<String> normalizedStrings(List<String> values, String field) {
        Objects.requireNonNull(values, field);
        List<String> normalized = values.stream().map(value -> required(value, field)).toList();
        if (normalized.stream().distinct().count() != normalized.size()) {
            throw new IllegalArgumentException(field + " must not contain duplicates");
        }
        return normalized;
    }
}
