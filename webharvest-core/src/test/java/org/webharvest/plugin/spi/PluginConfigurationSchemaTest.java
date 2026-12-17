package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Tests for the immutable plugin configuration schema contract. */
public class PluginConfigurationSchemaTest {

    @Test
    public void distinguishesInitializationRuntimeGlobalAndSecretSources() {
        var schema = new PluginConfigurationSchema("1", List.of(
                property("endpoint", PluginConfigurationSchema.ValueType.URI,
                        PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE),
                property("token", PluginConfigurationSchema.ValueType.STRING,
                        PluginConfigurationSchema.ValueSource.SECRET_REFERENCE),
                property("page-size", PluginConfigurationSchema.ValueType.INTEGER,
                        PluginConfigurationSchema.ValueSource.RUNTIME_VARIABLE_REFERENCE),
                property("tenant", PluginConfigurationSchema.ValueType.STRING,
                        PluginConfigurationSchema.ValueSource.VERSIONED_GLOBAL_PARAMETER_REFERENCE)));

        assertEquals(schema.properties().get(0).allowedSources(),
                Set.of(PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE));
        assertEquals(schema.properties().get(1).allowedSources(),
                Set.of(PluginConfigurationSchema.ValueSource.SECRET_REFERENCE));
        assertEquals(schema.properties().get(2).allowedSources(),
                Set.of(PluginConfigurationSchema.ValueSource.RUNTIME_VARIABLE_REFERENCE));
        assertEquals(schema.properties().get(3).allowedSources(),
                Set.of(PluginConfigurationSchema.ValueSource.VERSIONED_GLOBAL_PARAMETER_REFERENCE));
    }

    @Test
    public void schemaAndPropertiesDefensivelyCopyCollections() {
        var sources = new java.util.HashSet<PluginConfigurationSchema.ValueSource>();
        sources.add(PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE);
        var property = new PluginConfigurationSchema.Property(
                "endpoint", PluginConfigurationSchema.ValueType.URI, true, sources, null);
        sources.clear();

        var properties = new ArrayList<>(List.of(property));
        var schema = new PluginConfigurationSchema("1", properties);
        properties.clear();

        assertEquals(property.allowedSources(),
                Set.of(PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE));
        assertEquals(schema.properties().size(), 1);
        expectThrows(UnsupportedOperationException.class,
                () -> schema.properties().add(property));
    }

    @Test
    public void rejectsDuplicatePropertyNamesAndEmptySourceSets() {
        var endpoint = property("endpoint", PluginConfigurationSchema.ValueType.URI,
                PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE);

        expectThrows(IllegalArgumentException.class,
                () -> new PluginConfigurationSchema("1", List.of(endpoint, endpoint)));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginConfigurationSchema.Property("endpoint",
                        PluginConfigurationSchema.ValueType.URI, true, Set.of(), null));
    }

    @Test
    public void literalDefaultsRequireInitializationValueSource() {
        var withDefault = new PluginConfigurationSchema.Property(
                "timeout", PluginConfigurationSchema.ValueType.DURATION, false,
                Set.of(PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE), "PT5S");

        assertTrue(withDefault.hasDefaultValue());
        assertEquals(withDefault.defaultValue(), "PT5S");

        expectThrows(IllegalArgumentException.class,
                () -> new PluginConfigurationSchema.Property("password",
                        PluginConfigurationSchema.ValueType.STRING, true,
                        Set.of(PluginConfigurationSchema.ValueSource.SECRET_REFERENCE), "do-not-store"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginConfigurationSchema.Property("credential",
                        PluginConfigurationSchema.ValueType.STRING, true,
                        Set.of(PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE,
                                PluginConfigurationSchema.ValueSource.SECRET_REFERENCE), "do-not-store"));
    }

    @Test
    public void legacyComponentConstructorUsesAnExplicitEmptySchema() {
        var component = new PluginProviderDescriptor.Component(
                "http.fetch", "http.fetch.factory",
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http"),
                List.of(), List.of("network.http"), List.of(), Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);

        assertEquals(component.configurationSchema(), PluginConfigurationSchema.empty());
        assertTrue(component.configurationSchema().properties().isEmpty());
    }

    @Test
    public void schemaVersionAndPropertyNamesMustBeNonBlank() {
        expectThrows(IllegalArgumentException.class,
                () -> new PluginConfigurationSchema(" ", List.of()));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginConfigurationSchema.Property(" ",
                        PluginConfigurationSchema.ValueType.STRING, false,
                        Set.of(PluginConfigurationSchema.ValueSource.INITIALIZATION_VALUE), null));
    }

    private static PluginConfigurationSchema.Property property(
            String name,
            PluginConfigurationSchema.ValueType type,
            PluginConfigurationSchema.ValueSource source) {
        return new PluginConfigurationSchema.Property(name, type, true, Set.of(source), null);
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
