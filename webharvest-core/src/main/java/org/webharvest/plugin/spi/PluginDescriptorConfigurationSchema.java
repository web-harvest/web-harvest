package org.webharvest.plugin.spi;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Immutable, data-only declaration of a plugin component's initialization schema.
 *
 * <p>This descriptor type lives in {@code webharvest-core} with
 * {@link PluginProviderDescriptor}. It is intentionally distinct from the legacy
 * runtime interface {@code org.webharvest.plugin.PluginConfigurationSchema} and
 * from the public provider value type {@code org.webharvest.plugin.spi.PluginConfiguration}
 * in {@code webharvest-plugin-spi}. The contract is not duplicated into the SPI
 * module.</p>
 *
 * <p>The schema describes accepted value types and sources. It never contains resolved
 * runtime values, global parameter contents, or secret material. Secret references are
 * identifiers interpreted only by a host-supplied secret capability.</p>
 *
 * @param schemaVersion version of this configuration-schema contract
 * @param properties declared configuration properties
 */
public record PluginDescriptorConfigurationSchema(String schemaVersion, List<Property> properties) {

    /** Creates an immutable configuration schema. */
    public PluginDescriptorConfigurationSchema {
        schemaVersion = required(schemaVersion, "schemaVersion");
        properties = List.copyOf(Objects.requireNonNull(properties, "properties"));

        Set<String> names = new HashSet<>();
        for (Property property : properties) {
            Objects.requireNonNull(property, "properties must not contain null");
            if (!names.add(property.name())) {
                throw new IllegalArgumentException(
                        "Configuration property is declared more than once: " + property.name());
            }
        }
    }

    /**
     * Returns an explicit empty schema for components that currently declare no
     * initialization properties.
     *
     * @return empty schema using the initial schema contract version
     */
    public static PluginDescriptorConfigurationSchema empty() {
        return new PluginDescriptorConfigurationSchema("1", List.of());
    }

    /** Supported value types for plugin initialization and references. */
    public enum ValueType {
        /** UTF-8 text value. */
        STRING,
        /** Boolean value. */
        BOOLEAN,
        /** Signed integral value. */
        INTEGER,
        /** Decimal numeric value. */
        DECIMAL,
        /** URI value interpreted by the consuming plugin/host contract. */
        URI,
        /** ISO-8601 duration value. */
        DURATION
    }

    /**
     * Declares where a configured property may obtain its value.
     *
     * <p>These sources are intentionally distinct: an initialization literal is
     * captured as plugin-instance configuration, a runtime variable is resolved
     * from an execution context, a global parameter is resolved from a versioned
     * immutable parameter snapshot, and a secret reference is resolved through
     * a host-supplied secret capability.</p>
     */
    public enum ValueSource {
        /** Literal value captured when the plugin instance is initialized. */
        INITIALIZATION_VALUE,
        /** Reference resolved from the current execution's runtime variables. */
        RUNTIME_VARIABLE_REFERENCE,
        /** Reference resolved from a versioned global parameter context. */
        VERSIONED_GLOBAL_PARAMETER_REFERENCE,
        /** Opaque reference resolved by a host-supplied secret provider. */
        SECRET_REFERENCE
    }

    /**
     * One named configuration property declaration.
     *
     * @param name stable property name
     * @param valueType expected value type after host-side reference resolution
     * @param required whether the property must be supplied or have a declared default
     * @param allowedSources permitted sources for the property's value
     * @param defaultValue optional literal initialization default; never secret material
     */
    public record Property(
            String name,
            ValueType valueType,
            boolean required,
            Set<ValueSource> allowedSources,
            String defaultValue) {

        /** Creates a validated immutable property declaration. */
        public Property {
            name = PluginDescriptorConfigurationSchema.required(name, "name");
            valueType = Objects.requireNonNull(valueType, "valueType");
            allowedSources = Collections.unmodifiableSet(
                    new TreeSet<>(Objects.requireNonNull(allowedSources, "allowedSources")));
            if (allowedSources.isEmpty()) {
                throw new IllegalArgumentException("allowedSources must not be empty");
            }
            if (defaultValue != null && !allowedSources.contains(ValueSource.INITIALIZATION_VALUE)) {
                throw new IllegalArgumentException(
                        "defaultValue requires INITIALIZATION_VALUE to be an allowed source");
            }
            if (defaultValue != null && allowedSources.contains(ValueSource.SECRET_REFERENCE)) {
                throw new IllegalArgumentException(
                        "secret-reference properties must not declare a default value");
            }
        }

        /**
         * Returns whether a literal initialization default is declared.
         *
         * @return true when {@link #defaultValue()} is non-null
         */
        public boolean hasDefaultValue() {
            return defaultValue != null;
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
}
