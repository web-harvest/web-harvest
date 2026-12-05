package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.*;

public class PluginProviderDescriptorTest {

    @Test
    public void descriptorDefensivelyCopiesContributionCollections() {
        var aliases = new java.util.ArrayList<PluginProviderDescriptor.XmlName>();
        var component = new PluginProviderDescriptor.Component(
                "http.fetch", "http.fetch.factory",
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http"),
                aliases, List.of("network.http"), List.of(), Set.of("network"), 
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
        aliases.add(new PluginProviderDescriptor.XmlName("", "legacy-http"));

        var descriptor = descriptor("provider.http", List.of(component));

        assertTrue(component.aliases().isEmpty());
        assertEquals(descriptor.components().size(), 1);
        expectThrows(UnsupportedOperationException.class,
                () -> descriptor.components().add(component));
    }

    @Test
    public void descriptorRejectsBlankIdentityAndEmptyComponents() {
        expectThrows(IllegalArgumentException.class,
                () -> new PluginProviderDescriptor(" ", "1.0.0", "1", "1",
                        new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                        "http-provider", "sha256:abc", List.of(component("http.fetch", "http"))));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginProviderDescriptor("provider.http", "1.0.0", "1", "1",
                        new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                        "http-provider", "sha256:abc", List.of()));
    }

    @Test
    public void componentRejectsDuplicateCapabilitiesAndDependencies() {
        expectThrows(IllegalArgumentException.class,
                () -> new PluginProviderDescriptor.Component("http.fetch", "factory",
                        new PluginProviderDescriptor.XmlName("", "http"),
                        List.of(), List.of("network", "network"), List.of(),
                        Set.of(), PluginProviderDescriptor.InvocationMode.SERIALIZED));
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

    private static PluginProviderDescriptor descriptor(
            String providerId, List<PluginProviderDescriptor.Component> components) {
        return new PluginProviderDescriptor(providerId, "1.0.0", "1", "1",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                providerId, "sha256:abc", components);
    }

    private static PluginProviderDescriptor.Component component(String id, String localName) {
        return new PluginProviderDescriptor.Component(id, id + ".factory",
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", localName),
                List.of(), List.of(), List.of(), Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }
}
