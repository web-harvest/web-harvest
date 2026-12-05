package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.*;

public class PluginProviderDescriptorValidatorTest {

    @Test
    public void acceptsDistinctProviderContributions() {
        var first = descriptor("provider.one", component("one", "one", List.of()));
        var second = descriptor("provider.two", component("two", "two", List.of("one")));

        var result = PluginProviderDescriptorValidator.validate(List.of(first, second));

        assertTrue(result.isValid(), result.issues().toString());
    }

    @Test
    public void rejectsDuplicateLogicalIdsAndXmlNames() {
        var first = descriptor("provider.one", component("same", "shared", List.of()));
        var second = descriptor("provider.two", component("same", "shared", List.of()));

        var result = PluginProviderDescriptorValidator.validate(List.of(first, second));

        assertFalse(result.isValid());
        assertTrue(result.issues().stream().anyMatch(i -> i.code().equals("DUPLICATE_PLUGIN_ID")));
        assertTrue(result.issues().stream().anyMatch(i -> i.code().equals("XML_NAME_COLLISION")));
    }

    @Test
    public void rejectsMissingDependenciesAndCycles() {
        var first = descriptor("provider.one", component("one", "one", List.of("two")));
        var second = descriptor("provider.two", component("two", "two", List.of("one")));

        var result = PluginProviderDescriptorValidator.validate(List.of(first, second));

        assertTrue(result.issues().stream().anyMatch(i -> i.code().equals("DEPENDENCY_CYCLE")));
        assertTrue(PluginProviderDescriptorValidator.validate(List.of(
                descriptor("provider.one", component("one", "one", List.of("missing")))))
                .issues().stream().anyMatch(i -> i.code().equals("MISSING_DEPENDENCY")));
    }

    @Test
    public void validationDiagnosticsAreDeterministicallyOrdered() {
        var first = descriptor("provider.one", component("same", "shared", List.of()));
        var second = descriptor("provider.two", component("same", "shared", List.of()));

        var forward = PluginProviderDescriptorValidator.validate(List.of(first, second));
        var reverse = PluginProviderDescriptorValidator.validate(List.of(second, first));

        assertEquals(forward.issues(), reverse.issues());
    }

    private static PluginProviderDescriptor descriptor(
            String providerId, PluginProviderDescriptor.Component component) {
        return new PluginProviderDescriptor(providerId, "1.0.0", "1", "1",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                providerId, "sha256:" + providerId, List.of(component));
    }

    private static PluginProviderDescriptor.Component component(
            String id, String localName, List<String> dependencies) {
        return new PluginProviderDescriptor.Component(id, id + ".factory",
                new PluginProviderDescriptor.XmlName("urn:webharvest:core", localName),
                List.of(), List.of("capability." + id), dependencies, Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }
}
