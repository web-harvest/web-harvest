package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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
    public void acceptsXml10NcNamesIncludingUnicode() {
        var descriptor = descriptor("provider.names", List.of(
                component("ascii", "valid-name_2", List.of()),
                component("latin", "café", List.of()),
                component("cjk", "東京", List.of())));

        var result = PluginProviderDescriptorValidator.validate(List.of(descriptor));

        assertTrue(result.isValid(), result.issues().toString());
    }

    @Test
    public void rejectsInvalidPrimaryAndAliasLocalNamesWithStableCode() {
        var descriptor = descriptor("provider.invalid-names", List.of(
                component("primary-leading-digit", "1leading", List.of()),
                component("primary-colon", "has:colon", List.of()),
                component("primary-whitespace", "has space", List.of()),
                component("primary-invalid-start", "-invalid", List.of()),
                component("alias-leading-digit", "alias-valid-1",
                        List.of(xmlName("9alias")), List.of()),
                component("alias-colon", "alias-valid-2",
                        List.of(xmlName("bad:alias")), List.of()),
                component("alias-whitespace", "alias-valid-3",
                        List.of(xmlName("bad alias")), List.of()),
                component("alias-invalid-start", "alias-valid-4",
                        List.of(xmlName("-alias")), List.of())));

        var result = PluginProviderDescriptorValidator.validate(List.of(descriptor));
        var invalidNames = result.issues().stream()
                .filter(issue -> issue.code().equals("INVALID_XML_LOCAL_NAME"))
                .toList();

        assertEquals(invalidNames.size(), 8);
        assertTrue(invalidNames.stream()
                .allMatch(issue -> issue.code().equals("INVALID_XML_LOCAL_NAME")));
        assertEquals(invalidNames.stream()
                .map(PluginProviderDescriptorValidator.ValidationIssue::subject)
                .collect(Collectors.toSet()),
                Set.of("primary-leading-digit", "primary-colon", "primary-whitespace",
                        "primary-invalid-start", "alias-leading-digit", "alias-colon",
                        "alias-whitespace", "alias-invalid-start"));
    }

    @Test
    public void acceptsSameLocalNameInDistinctNamespaces() {
        var descriptor = descriptor("provider.namespaces", List.of(
                component("first", new PluginProviderDescriptor.XmlName("urn:first", "entry"),
                        List.of(), List.of()),
                component("second", new PluginProviderDescriptor.XmlName("urn:second", "entry"),
                        List.of(), List.of())));

        var result = PluginProviderDescriptorValidator.validate(List.of(descriptor));

        assertTrue(result.isValid(), result.issues().toString());
    }

    @Test
    public void reportsPrimaryAliasAndAliasAliasCollisions() {
        var descriptor = descriptor("provider.alias-collisions", List.of(
                component("primary-owner", "shared", List.of()),
                component("alias-owner", "alias-primary",
                        List.of(xmlName("shared")), List.of()),
                component("alias-one", "alias-one-primary",
                        List.of(xmlName("shared-alias")), List.of()),
                component("alias-two", "alias-two-primary",
                        List.of(xmlName("shared-alias")), List.of())));

        var collisions = PluginProviderDescriptorValidator.validate(List.of(descriptor))
                .issues().stream()
                .filter(issue -> issue.code().equals("XML_NAME_COLLISION"))
                .toList();

        assertEquals(collisions.size(), 2);
        assertTrue(collisions.stream().anyMatch(issue ->
                issue.message().contains("shared")
                        && issue.message().contains("alias-owner")
                        && issue.message().contains("primary-owner")));
        assertTrue(collisions.stream().anyMatch(issue ->
                issue.message().contains("shared-alias")
                        && issue.message().contains("alias-one")
                        && issue.message().contains("alias-two")));
    }

    @Test
    public void reportsRepeatedAliasesWithinOneComponentIncludingPrimaryAliasCollision() {
        var descriptor = descriptor("provider.repeated-aliases",
                component("repeat-owner", "root",
                        List.of(xmlName("root"), xmlName("repeat"), xmlName("repeat")),
                        List.of()));

        var collisions = PluginProviderDescriptorValidator.validate(List.of(descriptor))
                .issues().stream()
                .filter(issue -> issue.code().equals("XML_NAME_COLLISION"))
                .toList();

        assertEquals(collisions.size(), 2);
        assertTrue(collisions.stream().allMatch(issue -> issue.subject().equals("repeat-owner")));
        assertTrue(collisions.stream().anyMatch(issue -> issue.message().contains("{urn:webharvest:core}root")));
        assertTrue(collisions.stream().anyMatch(issue -> issue.message().contains("{urn:webharvest:core}repeat")));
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
    public void reportsSelfCycleAndThreePluginCycle() {
        var descriptor = descriptor("provider.cycles", List.of(
                component("self", "self", List.of("self")),
                component("cycle-a", "cycle-a", List.of("cycle-b")),
                component("cycle-b", "cycle-b", List.of("cycle-c")),
                component("cycle-c", "cycle-c", List.of("cycle-a"))));

        var cycles = PluginProviderDescriptorValidator.validate(List.of(descriptor))
                .issues().stream()
                .filter(issue -> issue.code().equals("DEPENDENCY_CYCLE"))
                .map(PluginProviderDescriptorValidator.ValidationIssue::subject)
                .collect(Collectors.toSet());

        assertEquals(cycles, Set.of("cycle-a", "self"));
    }

    @Test
    public void validationDiagnosticsAreDeterministicWhenProviderAndComponentOrderAreReversed() {
        var first = descriptor("provider.one", List.of(
                component("a", "shared", List.of("b")),
                component("b", "beta", List.of("a"))));
        var second = descriptor("provider.two", List.of(
                component("c", "shared", List.of("missing")),
                component("d", "delta", List.of())));

        var reversedFirst = descriptor("provider.one", List.of(
                component("b", "beta", List.of("a")),
                component("a", "shared", List.of("b"))));
        var reversedSecond = descriptor("provider.two", List.of(
                component("d", "delta", List.of()),
                component("c", "shared", List.of("missing"))));

        var forward = PluginProviderDescriptorValidator.validate(List.of(first, second));
        var reverse = PluginProviderDescriptorValidator.validate(List.of(reversedSecond, reversedFirst));

        assertEquals(forward.issues(), reverse.issues());
    }

    @Test
    public void reportsEveryXmlCollisionIndependentOfThreeWayInputOrder() {
        var first = descriptor("provider.one", component("one", "shared", List.of()));
        var second = descriptor("provider.two", component("two", "shared", List.of()));
        var third = descriptor("provider.three", component("three", "shared", List.of()));

        var forward = PluginProviderDescriptorValidator.validate(List.of(first, second, third));
        var reverse = PluginProviderDescriptorValidator.validate(List.of(third, second, first));

        assertEquals(forward.issues(), reverse.issues());
        assertEquals(forward.issues().stream()
                .filter(issue -> issue.code().equals("XML_NAME_COLLISION")).count(), 3L);
    }

    @Test
    public void validatesDependenciesFromEveryDuplicatePluginDeclaration() {
        var first = descriptor("provider.one", component("duplicate", "first", List.of()));
        var second = descriptor("provider.two",
                component("duplicate", "second", List.of("missing")));

        var forward = PluginProviderDescriptorValidator.validate(List.of(first, second));
        var reverse = PluginProviderDescriptorValidator.validate(List.of(second, first));

        assertEquals(forward.issues(), reverse.issues());
        assertTrue(forward.issues().stream()
                .anyMatch(issue -> issue.code().equals("MISSING_DEPENDENCY")));
    }

    private static PluginProviderDescriptor descriptor(
            String providerId, PluginProviderDescriptor.Component component) {
        return descriptor(providerId, List.of(component));
    }

    private static PluginProviderDescriptor descriptor(
            String providerId, List<PluginProviderDescriptor.Component> components) {
        return new PluginProviderDescriptor(providerId, "1.0.0", "1", "1",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                providerId, "sha256:" + providerId, components);
    }

    private static PluginProviderDescriptor.Component component(
            String id, String localName, List<String> dependencies) {
        return component(id, xmlName(localName), List.of(), dependencies);
    }

    private static PluginProviderDescriptor.Component component(
            String id, String localName, List<PluginProviderDescriptor.XmlName> aliases,
            List<String> dependencies) {
        return component(id, xmlName(localName), aliases, dependencies);
    }

    private static PluginProviderDescriptor.Component component(
            String id, PluginProviderDescriptor.XmlName primary,
            List<PluginProviderDescriptor.XmlName> aliases, List<String> dependencies) {
        return new PluginProviderDescriptor.Component(id, id + ".factory", primary,
                aliases, List.of("capability." + id), dependencies, Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }

    private static PluginProviderDescriptor.XmlName xmlName(String localName) {
        return new PluginProviderDescriptor.XmlName("urn:webharvest:core", localName);
    }
}
