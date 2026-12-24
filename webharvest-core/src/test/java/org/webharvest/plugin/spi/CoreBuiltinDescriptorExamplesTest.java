package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/** Proves built-in and external-style descriptors share one validation contract. */
public class CoreBuiltinDescriptorExamplesTest {

    @Test
    public void builtInAndExternalDescriptorsValidateTogether() {
        PluginProviderDescriptor builtIn = CoreBuiltinDescriptorExamples.httpProvider();
        PluginProviderDescriptor external = new PluginProviderDescriptor(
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

        var validation = PluginProviderDescriptorValidator.validate(List.of(builtIn, external));
        assertTrue(validation.isValid(), validation.issues().toString());
        assertEquals(builtIn.provenance().sourceKind(),
                PluginDescriptorProvenance.SourceKind.BUILT_IN);
        assertEquals(external.provenance().sourceKind(),
                PluginDescriptorProvenance.SourceKind.EXTERNAL);

        PluginDescriptorProjection.Result projection = PluginDescriptorProjection.project(
                List.of(builtIn, external),
                List.of(new PluginCapabilityDescriptor(
                        "webharvest.core.http", "http.fetch", "network.http", "source",
                        List.of(), List.of())));
        assertEquals(projection.components().size(), 3);
    }
}
