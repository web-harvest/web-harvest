package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class PluginDescriptorRegistryComposerTest {

    @Test
    public void builtInOnlyPublicationMatchesCatalog() {
        PluginDescriptorRegistryComposer.CompositionResult result =
                PluginDescriptorRegistryComposer.composeBuiltInOnly(null, List.of(), null);

        assertTrue(result.accepted(), result.diagnostics().toString());
        assertEquals(result.snapshot().providers().size(), 1);
        assertEquals(
                result.snapshot().providers().get(0).providerId(),
                CoreBuiltinDescriptorCatalog.PROVIDER_ID);
        assertEquals(
                result.snapshot().projection().components().size(),
                CoreBuiltinDescriptorCatalog.descriptor().components().size());
    }

    @Test
    public void externalCompositionRejectsCollisionAndPreservesLastKnownGood() {
        PluginDescriptorRegistryComposer.CompositionResult initial =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null,
                        List.of(externalCsv()),
                        List.of(),
                        null);
        assertTrue(initial.accepted(), initial.diagnostics().toString());

        PluginProviderDescriptor collidingHttp = new PluginProviderDescriptor(
                "com.example.http-shadow",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-http-shadow",
                "sha256:shadow",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-http-shadow"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "http.shadow",
                        "http.shadow.factory",
                        new PluginProviderDescriptor.XmlName("", "http"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));

        PluginDescriptorRegistryComposer.CompositionResult rejected =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        initial.snapshot(),
                        List.of(externalCsv(), collidingHttp),
                        List.of(),
                        null);

        assertFalse(rejected.accepted());
        assertEquals(rejected.snapshot().generationId(), initial.snapshot().generationId());
        assertTrue(rejected.diagnostics().stream()
                .anyMatch(diagnostic -> "XML_NAME_COLLISION".equals(diagnostic.code())));
    }

    @Test
    public void hostClasspathCompositionAcceptsHostClasspathProvenance() {
        PluginDescriptorRegistryComposer.CompositionResult result =
                PluginDescriptorRegistryComposer.composeWithHostClasspath(
                        null,
                        List.of(hostClasspathModule()),
                        List.of(),
                        null);

        assertTrue(result.accepted(), result.diagnostics().toString());
        assertEquals(result.snapshot().providers().size(), 2);
    }

    @Test
    public void hostClasspathCompositionRejectsNullDescriptor() {
        PluginDescriptorRegistryComposer.CompositionResult result =
                PluginDescriptorRegistryComposer.composeWithHostClasspath(
                        null,
                        java.util.Arrays.asList((PluginProviderDescriptor) null),
                        List.of(),
                        null);

        assertFalse(result.accepted());
        assertTrue(result.diagnostics().stream()
                .anyMatch(diagnostic -> "NULL_DESCRIPTOR".equals(diagnostic.code())));
    }

    @Test
    public void hostClasspathCompositionRejectsExternalProvenance() {
        PluginDescriptorRegistryComposer.CompositionResult result =
                PluginDescriptorRegistryComposer.composeWithHostClasspath(
                        null,
                        List.of(externalCsv()),
                        List.of(),
                        null);

        assertFalse(result.accepted());
        assertTrue(result.diagnostics().stream()
                .anyMatch(diagnostic -> "HOST_CLASSPATH_PROVENANCE_REQUIRED"
                        .equals(diagnostic.code())));
    }

    private static PluginProviderDescriptor hostClasspathModule() {
        return new PluginProviderDescriptor(
                "webharvest.tests.host",
                "1.0.0",
                "1",
                "1.0.0",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "webharvest-tests-host",
                "sha256:host",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH, "webharvest-tests-host"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "host.echo",
                        "host.echo.factory",
                        new PluginProviderDescriptor.XmlName("urn:test:host", "echo"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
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
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}
