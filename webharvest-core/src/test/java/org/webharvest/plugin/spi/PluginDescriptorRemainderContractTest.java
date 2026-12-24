package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Tests remaining descriptor constraints, provenance, digest and projection. */
public class PluginDescriptorRemainderContractTest {

    @Test
    public void unspecifiedConstructorsPreserveCompatibilityDefaults() {
        PluginProviderDescriptor descriptor = descriptor("provider.http", component("http.fetch", "http"));

        assertEquals(descriptor.provenance().sourceKind(), PluginDescriptorProvenance.SourceKind.UNKNOWN);
        assertEquals(descriptor.provenance().sourceId(), "http-provider");
        assertTrue(descriptor.schemaDigest().startsWith("sha256:"));
        assertEquals(descriptor.components().get(0).xmlConstraints(),
                PluginXmlCompositionConstraints.unspecified());
    }

    @Test
    public void schemaDigestIsStableAndRejectsTampering() {
        PluginProviderDescriptor first = descriptor("provider.http", component("http.fetch", "http"));
        PluginProviderDescriptor second = descriptor("provider.http", component("http.fetch", "http"));

        assertEquals(first.schemaDigest(), second.schemaDigest());
        expectThrows(IllegalArgumentException.class, () -> new PluginProviderDescriptor(
                "provider.http", "1.0.0", "1", "1",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "http-provider", "sha256:abc",
                PluginDescriptorProvenance.unspecified("http-provider"),
                "sha256:deadbeef",
                List.of(component("http.fetch", "http"))));
    }

    @Test
    public void compositionConstraintsRejectInvalidClosedPolicies() {
        expectThrows(IllegalArgumentException.class, () -> new PluginXmlCompositionConstraints(
                List.of(), PluginXmlCompositionConstraints.ChildPolicy.ALLOW_LIST,
                List.of(), List.of(), PluginXmlCompositionConstraints.BodyPolicy.ELEMENTS_ONLY));
        expectThrows(IllegalArgumentException.class, () -> new PluginXmlCompositionConstraints(
                List.of(), PluginXmlCompositionConstraints.ChildPolicy.FORBID_CHILDREN,
                List.of(xml("http-header")), List.of(),
                PluginXmlCompositionConstraints.BodyPolicy.FORBID_BODY));
        expectThrows(IllegalArgumentException.class, () -> new PluginXmlCompositionConstraints(
                List.of(), PluginXmlCompositionConstraints.ChildPolicy.ALLOW_LIST,
                List.of(xml("http-header")), List.of(xml("http-param")),
                PluginXmlCompositionConstraints.BodyPolicy.ELEMENTS_ONLY));
    }

    @Test
    public void validatorRejectsMissingConstraintTargetsAndBodyConflicts() {
        PluginProviderDescriptor.Component http = new PluginProviderDescriptor.Component(
                "http.fetch", "http.fetch.factory", xml("http"), List.of(),
                List.of("network.http"), List.of(), Set.of("network"),
                PluginProviderDescriptor.InvocationMode.SERIALIZED,
                PluginDescriptorConfigurationSchema.empty(),
                new PluginXmlCompositionConstraints(
                        List.of(),
                        PluginXmlCompositionConstraints.ChildPolicy.ALLOW_LIST,
                        List.of(xml("missing-child")),
                        List.of(),
                        PluginXmlCompositionConstraints.BodyPolicy.ELEMENTS_ONLY));
        PluginProviderDescriptor.Component empty = new PluginProviderDescriptor.Component(
                "exit.now", "exit.factory", xml("exit"), List.of(),
                List.of(), List.of(), Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED,
                PluginDescriptorConfigurationSchema.empty(),
                new PluginXmlCompositionConstraints(
                        List.of(),
                        PluginXmlCompositionConstraints.ChildPolicy.ANY_CHILD,
                        List.of(),
                        List.of(),
                        PluginXmlCompositionConstraints.BodyPolicy.FORBID_BODY));

        var result = PluginProviderDescriptorValidator.validate(List.of(
                descriptor("provider.http", http),
                descriptor("provider.exit", empty)));

        assertFalse(result.isValid());
        assertTrue(result.issues().stream()
                .anyMatch(issue -> issue.code().equals("MISSING_XML_CONSTRAINT_TARGET")));
        assertTrue(result.issues().stream()
                .anyMatch(issue -> issue.code().equals("BODY_CHILD_POLICY_CONFLICT")));
    }

    @Test
    public void projectionUsesDescriptorDataWithoutLoadingFactories() {
        PluginProviderDescriptor.Component component = new PluginProviderDescriptor.Component(
                "http.fetch", "org.example.DoesNotExistFactory", xml("http"),
                List.of(xml("legacy-http")), List.of("network.http"), List.of(),
                Set.of("network"), PluginProviderDescriptor.InvocationMode.SERIALIZED,
                PluginDescriptorConfigurationSchema.empty(),
                new PluginXmlCompositionConstraints(
                        List.of(),
                        PluginXmlCompositionConstraints.ChildPolicy.ALLOW_LIST,
                        List.of(xml("http-header")),
                        List.of(),
                        PluginXmlCompositionConstraints.BodyPolicy.ELEMENTS_ONLY));
        PluginProviderDescriptor provider = new PluginProviderDescriptor(
                "provider.http", "1.0.0", "1", "1",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "http-provider", "sha256:abc",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN, "webharvest-core"),
                null,
                List.of(component, new PluginProviderDescriptor.Component(
                        "http.header", "http.header.factory", xml("http-header"),
                        List.of(), List.of(), List.of(), Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
        PluginCapabilityDescriptor capability = new PluginCapabilityDescriptor(
                "provider.http", "http.fetch", "network.http", "source",
                List.of(), List.of());

        PluginDescriptorProjection.Result projection = PluginDescriptorProjection.project(
                List.of(provider), List.of(capability));

        assertEquals(projection.components().size(), 2);
        PluginDescriptorProjection.ProjectedComponent projected = projection.components().stream()
                .filter(item -> item.pluginId().equals("http.fetch"))
                .findFirst()
                .orElseThrow();
        assertEquals(projected.xmlName().localName(), "http");
        assertEquals(projected.provenance().sourceKind(),
                PluginDescriptorProvenance.SourceKind.BUILT_IN);
        assertEquals(projected.schemaDigest(), provider.schemaDigest());
        assertEquals(projected.capabilities().get(0).capabilityId(), "network.http");
        assertEquals(projected.xmlConstraints().allowedChildren().get(0).localName(), "http-header");
    }

    private static PluginProviderDescriptor descriptor(
            String providerId, PluginProviderDescriptor.Component component) {
        return new PluginProviderDescriptor(providerId, "1.0.0", "1", "1",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "http-provider", "sha256:abc", List.of(component));
    }

    private static PluginProviderDescriptor.Component component(String id, String localName) {
        return new PluginProviderDescriptor.Component(id, id + ".factory", xml(localName),
                List.of(), List.of(), List.of(), Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }

    private static PluginProviderDescriptor.XmlName xml(String localName) {
        return new PluginProviderDescriptor.XmlName("urn:webharvest:core", localName);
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
