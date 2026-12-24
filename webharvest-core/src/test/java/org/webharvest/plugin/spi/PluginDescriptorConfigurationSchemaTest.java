package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Tests for the immutable plugin configuration schema contract. */
public class PluginDescriptorConfigurationSchemaTest {

    @Test
    public void distinguishesInitializationRuntimeGlobalAndSecretSources() {
        var schema = new PluginDescriptorConfigurationSchema("1", List.of(
                property("endpoint", PluginDescriptorConfigurationSchema.ValueType.URI,
                        PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE),
                property("token", PluginDescriptorConfigurationSchema.ValueType.STRING,
                        PluginDescriptorConfigurationSchema.ValueSource.SECRET_REFERENCE),
                property("page-size", PluginDescriptorConfigurationSchema.ValueType.INTEGER,
                        PluginDescriptorConfigurationSchema.ValueSource.RUNTIME_VARIABLE_REFERENCE),
                property("tenant", PluginDescriptorConfigurationSchema.ValueType.STRING,
                        PluginDescriptorConfigurationSchema.ValueSource.VERSIONED_GLOBAL_PARAMETER_REFERENCE)));

        assertEquals(schema.properties().get(0).allowedSources(),
                Set.of(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE));
        assertEquals(schema.properties().get(1).allowedSources(),
                Set.of(PluginDescriptorConfigurationSchema.ValueSource.SECRET_REFERENCE));
        assertEquals(schema.properties().get(2).allowedSources(),
                Set.of(PluginDescriptorConfigurationSchema.ValueSource.RUNTIME_VARIABLE_REFERENCE));
        assertEquals(schema.properties().get(3).allowedSources(),
                Set.of(PluginDescriptorConfigurationSchema.ValueSource.VERSIONED_GLOBAL_PARAMETER_REFERENCE));
    }

    @Test
    public void schemaAndPropertiesDefensivelyCopyCollections() {
        var sources = new java.util.HashSet<PluginDescriptorConfigurationSchema.ValueSource>();
        sources.add(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE);
        var property = new PluginDescriptorConfigurationSchema.Property(
                "endpoint", PluginDescriptorConfigurationSchema.ValueType.URI, true, sources, null);
        sources.clear();

        var properties = new ArrayList<>(List.of(property));
        var schema = new PluginDescriptorConfigurationSchema("1", properties);
        properties.clear();

        assertEquals(property.allowedSources(),
                Set.of(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE));
        assertEquals(schema.properties().size(), 1);
        expectThrows(UnsupportedOperationException.class,
                () -> schema.properties().add(property));
    }

    @Test
    public void rejectsDuplicatePropertyNamesAndEmptySourceSets() {
        var endpoint = property("endpoint", PluginDescriptorConfigurationSchema.ValueType.URI,
                PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE);

        expectThrows(IllegalArgumentException.class,
                () -> new PluginDescriptorConfigurationSchema("1", List.of(endpoint, endpoint)));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginDescriptorConfigurationSchema.Property("endpoint",
                        PluginDescriptorConfigurationSchema.ValueType.URI, true, Set.of(), null));
    }

    @Test
    public void literalDefaultsRequireInitializationValueSource() {
        var withDefault = new PluginDescriptorConfigurationSchema.Property(
                "timeout", PluginDescriptorConfigurationSchema.ValueType.DURATION, false,
                Set.of(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE), "PT5S");

        assertTrue(withDefault.hasDefaultValue());
        assertEquals(withDefault.defaultValue(), "PT5S");

        expectThrows(IllegalArgumentException.class,
                () -> new PluginDescriptorConfigurationSchema.Property("password",
                        PluginDescriptorConfigurationSchema.ValueType.STRING, true,
                        Set.of(PluginDescriptorConfigurationSchema.ValueSource.SECRET_REFERENCE), "do-not-store"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginDescriptorConfigurationSchema.Property("credential",
                        PluginDescriptorConfigurationSchema.ValueType.STRING, true,
                        Set.of(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE,
                                PluginDescriptorConfigurationSchema.ValueSource.SECRET_REFERENCE), "do-not-store"));
    }

    @Test
    public void legacyComponentConstructorUsesAnExplicitEmptySchema() {
        var component = new PluginProviderDescriptor.Component(
                "http.fetch", "http.fetch.factory",
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http"),
                List.of(), List.of("network.http"), List.of(), Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);

        assertEquals(component.configurationSchema(), PluginDescriptorConfigurationSchema.empty());
        assertTrue(component.configurationSchema().properties().isEmpty());
    }

    @Test
    public void descriptorSchemaTypeDoesNotReuseLegacyRuntimeSchemaName() {
        assertEquals(PluginDescriptorConfigurationSchema.class.getSimpleName(),
                "PluginDescriptorConfigurationSchema");
        assertEquals(org.webharvest.plugin.PluginConfigurationSchema.class.getName(),
                "org.webharvest.plugin.PluginConfigurationSchema");
    }

    @Test
    public void schemaVersionAndPropertyNamesMustBeNonBlank() {
        expectThrows(IllegalArgumentException.class,
                () -> new PluginDescriptorConfigurationSchema(" ", List.of()));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginDescriptorConfigurationSchema.Property(" ",
                        PluginDescriptorConfigurationSchema.ValueType.STRING, false,
                        Set.of(PluginDescriptorConfigurationSchema.ValueSource.INITIALIZATION_VALUE), null));
    }

    private static PluginDescriptorConfigurationSchema.Property property(
            String name,
            PluginDescriptorConfigurationSchema.ValueType type,
            PluginDescriptorConfigurationSchema.ValueSource source) {
        return new PluginDescriptorConfigurationSchema.Property(name, type, true, Set.of(source), null);
    }

    private static <T extends Throwable> void expectThrows(Class<T> expectedType, Runnable action) {
        Throwable actual = null;
        try {
            action.run();
        } catch (Throwable thrown) {
            actual = thrown;
        }
        if (actual == null) {
            fail("Expected " + expectedType.getName() + " to be thrown");
        }
        assertTrue(expectedType.isInstance(actual),
                "Expected " + expectedType.getName() + " but caught " + actual.getClass().getName());
    }
}
