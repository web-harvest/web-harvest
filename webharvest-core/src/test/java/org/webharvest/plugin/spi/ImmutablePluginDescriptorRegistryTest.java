package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/** Tests immutable descriptor registry publication without loading provider classes. */
public class ImmutablePluginDescriptorRegistryTest {

    @Test
    public void publishesBuiltInAndExternalDescriptorsInStableOrder() {
        PluginProviderDescriptor builtIn = CoreBuiltinDescriptorExamples.httpProvider();
        PluginProviderDescriptor external = externalCsv();
        PluginCapabilityDescriptor capability = httpCapability();

        ImmutablePluginDescriptorRegistry.Publication forward =
                ImmutablePluginDescriptorRegistry.publish(
                        null, List.of(builtIn, external), List.of(capability), null);
        ImmutablePluginDescriptorRegistry.Publication reverse =
                ImmutablePluginDescriptorRegistry.publish(
                        null, List.of(external, builtIn), List.of(capability), null);

        assertTrue(forward.accepted(), forward.diagnostics().toString());
        assertEquals(forward.snapshot().generationId(), reverse.snapshot().generationId());
        assertEquals(forward.snapshot().providers().get(0).providerId(), "com.example.csv");
        assertEquals(forward.snapshot().projection().components().size(), 3);
        assertEquals(
                forward.snapshot().findByXmlName(
                        new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http"))
                        .orElseThrow()
                        .pluginId(),
                "http.fetch");
    }

    @Test
    public void collisionRejectsCandidateAndPreservesLastKnownGood() {
        ImmutablePluginDescriptorRegistry.Publication initial =
                ImmutablePluginDescriptorRegistry.publish(
                        null,
                        List.of(CoreBuiltinDescriptorExamples.httpProvider()),
                        List.of(httpCapability()),
                        null);
        assertTrue(initial.accepted(), initial.diagnostics().toString());

        PluginProviderDescriptor colliding = new PluginProviderDescriptor(
                "com.example.http-clone",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-http-clone",
                "sha256:clone",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-http-clone"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "http.clone",
                        "http.clone.factory",
                        new PluginProviderDescriptor.XmlName("urn:webharvest:core", "http"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));

        ImmutablePluginDescriptorRegistry.Publication rejected =
                ImmutablePluginDescriptorRegistry.publish(
                        initial.snapshot(),
                        List.of(CoreBuiltinDescriptorExamples.httpProvider(), colliding),
                        List.of(httpCapability()),
                        null);

        assertFalse(rejected.accepted());
        assertEquals(rejected.snapshot().generationId(), initial.snapshot().generationId());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> diagnostic.code().equals("XML_NAME_COLLISION")));
    }

    @Test
    public void incompatibleCandidateFailsClosedWhenHostPolicyIsSupplied() {
        PluginProviderDescriptor descriptor = new PluginProviderDescriptor(
                "provider.semver",
                "1.0.0",
                "1.0.0",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "semver-provider",
                "sha256:semver",
                List.of(new PluginProviderDescriptor.Component(
                        "semver.plugin",
                        "semver.plugin.factory",
                        new PluginProviderDescriptor.XmlName("urn:example:semver", "semver"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));

        ImmutablePluginDescriptorRegistry.HostCompatibility policy =
                new ImmutablePluginDescriptorRegistry.HostCompatibility(
                        new PluginSemanticVersionRange("2.0.0", "3.0.0"),
                        new PluginSemanticVersionRange("1.0.0", "2.0.0"),
                        PluginSemanticVersion.parse("2.3.1"));

        ImmutablePluginDescriptorRegistry.Publication rejected =
                ImmutablePluginDescriptorRegistry.publish(
                        null, List.of(descriptor), List.of(), policy);

        assertFalse(rejected.accepted());
        assertNull(rejected.snapshot());
        assertTrue(rejected.diagnostics().stream().anyMatch(
                diagnostic -> diagnostic.code().equals("UNSUPPORTED_DESCRIPTOR_VERSION")));
    }

    @Test
    public void unboundCapabilityRejectsPublication() {
        ImmutablePluginDescriptorRegistry.Publication rejected =
                ImmutablePluginDescriptorRegistry.publish(
                        null,
                        List.of(CoreBuiltinDescriptorExamples.httpProvider()),
                        List.of(new PluginCapabilityDescriptor(
                                "missing.provider", "missing.plugin", "missing.cap", "source",
                                List.of(), List.of())),
                        null);

        assertFalse(rejected.accepted());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> diagnostic.code().equals("UNBOUND_CAPABILITY")));
    }

    private static PluginProviderDescriptor externalCsv() {
        return new PluginProviderDescriptor(
                "com.example.csv",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-csv",
                "sha256:csv",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-csv"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "csv.read",
                        "csv.read.factory",
                        new PluginProviderDescriptor.XmlName("urn:example:csv", "csv"),
                        List.of(),
                        List.of("data.csv"),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }

    private static PluginCapabilityDescriptor httpCapability() {
        return new PluginCapabilityDescriptor(
                "webharvest.core.http", "http.fetch", "network.http", "source",
                List.of(), List.of());
    }
}
