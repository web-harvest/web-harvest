package org.webharvest.plugin.spi;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Canonical SHA-256 digest of descriptor schema and composition metadata.
 *
 * <p>The digest is computed only from descriptor values. It never loads provider
 * classes or reads artifact bytes.</p>
 */
public final class PluginDescriptorDigest {

    private PluginDescriptorDigest() {
    }

    /**
     * Computes the canonical schema digest for one provider descriptor.
     *
     * @param descriptor provider descriptor whose schema metadata is digested
     * @return {@code sha256:} plus lowercase hex digest
     */
    public static String sha256(PluginProviderDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        return sha256(
                descriptor.providerId(),
                descriptor.descriptorVersion(),
                descriptor.spiVersion(),
                descriptor.provenance(),
                descriptor.components());
    }

    static String sha256(
            String providerId,
            String descriptorVersion,
            String spiVersion,
            PluginDescriptorProvenance provenance,
            List<PluginProviderDescriptor.Component> components) {
        String canonical = canonicalize(
                providerId, descriptorVersion, spiVersion, provenance, components);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return "sha256:" + hex;
        } catch (NoSuchAlgorithmException missingSha) {
            throw new IllegalStateException("SHA-256 is required for descriptor schema digests", missingSha);
        }
    }

    static String canonicalize(PluginProviderDescriptor descriptor) {
        return canonicalize(
                descriptor.providerId(),
                descriptor.descriptorVersion(),
                descriptor.spiVersion(),
                descriptor.provenance(),
                descriptor.components());
    }

    static String canonicalize(
            String providerId,
            String descriptorVersion,
            String spiVersion,
            PluginDescriptorProvenance provenance,
            List<PluginProviderDescriptor.Component> sourceComponents) {
        StringBuilder canonical = new StringBuilder();
        canonical.append("provider=").append(providerId).append('\n');
        canonical.append("descriptorVersion=").append(descriptorVersion).append('\n');
        canonical.append("spiVersion=").append(spiVersion).append('\n');
        canonical.append("provenance=")
                .append(provenance.sourceKind()).append(':')
                .append(provenance.sourceId()).append('\n');

        List<PluginProviderDescriptor.Component> components = new ArrayList<>(sourceComponents);
        components.sort(Comparator.comparing(PluginProviderDescriptor.Component::pluginId));
        for (PluginProviderDescriptor.Component component : components) {
            canonical.append("component=").append(component.pluginId()).append('\n');
            canonical.append("xml=").append(xml(component.xmlName())).append('\n');
            List<PluginProviderDescriptor.XmlName> aliases = new ArrayList<>(component.aliases());
            aliases.sort(Comparator.comparing(PluginProviderDescriptor.XmlName::namespaceUri)
                    .thenComparing(PluginProviderDescriptor.XmlName::localName));
            for (PluginProviderDescriptor.XmlName alias : aliases) {
                canonical.append("alias=").append(xml(alias)).append('\n');
            }
            appendSchema(canonical, component.configurationSchema());
            appendConstraints(canonical, component.xmlConstraints());
        }
        return canonical.toString();
    }

    private static void appendSchema(
            StringBuilder canonical, PluginDescriptorConfigurationSchema schema) {
        canonical.append("schemaVersion=").append(schema.schemaVersion()).append('\n');
        List<PluginDescriptorConfigurationSchema.Property> properties =
                new ArrayList<>(schema.properties());
        properties.sort(Comparator.comparing(PluginDescriptorConfigurationSchema.Property::name));
        for (PluginDescriptorConfigurationSchema.Property property : properties) {
            canonical.append("property=")
                    .append(property.name()).append('|')
                    .append(property.valueType()).append('|')
                    .append(property.required()).append('|')
                    .append(property.allowedSources()).append('|')
                    .append(property.defaultValue() == null ? "" : property.defaultValue())
                    .append('\n');
        }
    }

    private static void appendConstraints(
            StringBuilder canonical, PluginXmlCompositionConstraints constraints) {
        canonical.append("childPolicy=").append(constraints.childPolicy()).append('\n');
        canonical.append("bodyPolicy=").append(constraints.bodyPolicy()).append('\n');
        appendNames(canonical, "requiredParent", constraints.requiredParents());
        appendNames(canonical, "allowedChild", constraints.allowedChildren());
        appendNames(canonical, "requiredChild", constraints.requiredChildren());
    }

    private static void appendNames(
            StringBuilder canonical,
            String label,
            List<PluginProviderDescriptor.XmlName> names) {
        List<PluginProviderDescriptor.XmlName> ordered = new ArrayList<>(names);
        ordered.sort(Comparator.comparing(PluginProviderDescriptor.XmlName::namespaceUri)
                .thenComparing(PluginProviderDescriptor.XmlName::localName));
        for (PluginProviderDescriptor.XmlName name : ordered) {
            canonical.append(label).append('=').append(xml(name)).append('\n');
        }
    }

    private static String xml(PluginProviderDescriptor.XmlName name) {
        return "{" + name.namespaceUri() + "}" + name.localName();
    }
}
