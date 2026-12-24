package org.webharvest.plugin.spi;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.CorePluginsRegistrar;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/** Bidirectional parity between the built-in catalog snapshot and Core dispatch. */
public class CoreBuiltinDispatchParityTest {

    @BeforeMethod
    public void setUp() {
        CorePluginsRegistrar.reset();
        CorePluginsRegistrar.registerCorePlugins();
    }

    @AfterMethod
    public void tearDown() {
        CorePluginsRegistrar.reset();
    }

    @Test
    public void catalogSnapshotMatchesDispatchGenerationInBothDirections() {
        ImmutablePluginDescriptorRegistry.Snapshot snapshot = publishedCatalogSnapshot();
        Set<String> dispatchNames =
                CorePluginRegistry.getInstance().getPublishedGeneration().getElementNames();

        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics =
                CoreBuiltinDispatchParity.compare(snapshot, dispatchNames);

        assertEquals(diagnostics, List.of(), diagnostics.toString());
        assertEquals(catalogLocalNames(snapshot), dispatchNames);
        assertTrue(dispatchNames.contains("set-var"));
        assertTrue(catalogLocalNames(snapshot).containsAll(
                Set.of("set-var", "set", "then", "var-def", "var")));
        for (String name : dispatchNames) {
            assertTrue(
                    snapshot.findByXmlName(new PluginProviderDescriptor.XmlName("", name))
                            .isPresent(),
                    "Catalog snapshot must resolve dispatch name " + name);
        }
    }

    @Test
    public void missingDispatchNameProducesDeterministicDiagnostic() {
        ImmutablePluginDescriptorRegistry.Snapshot snapshot = publishedCatalogSnapshot();
        Set<String> dispatchNames = new LinkedHashSet<>(
                CorePluginRegistry.getInstance().getPublishedGeneration().getElementNames());
        dispatchNames.add("missing-plugin");

        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics =
                CoreBuiltinDispatchParity.compare(snapshot, dispatchNames);

        assertEquals(diagnostics.size(), 1);
        assertEquals(diagnostics.get(0).code(), "MISSING_IN_CATALOG");
        assertEquals(diagnostics.get(0).subject(), "missing-plugin");
    }

    @Test
    public void extraCatalogNameProducesDeterministicDiagnostic() {
        ImmutablePluginDescriptorRegistry.Snapshot snapshot = publishedCatalogSnapshot();
        Set<String> dispatchNames = new LinkedHashSet<>(
                CorePluginRegistry.getInstance().getPublishedGeneration().getElementNames());
        dispatchNames.remove("set-var");

        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics =
                CoreBuiltinDispatchParity.compare(snapshot, dispatchNames);

        assertEquals(diagnostics.size(), 1);
        assertEquals(diagnostics.get(0).code(), "EXTRA_IN_CATALOG");
        assertEquals(diagnostics.get(0).subject(), "set-var");
    }

    @Test
    public void aliasCollisionProducesDeterministicDiagnostic() {
        PluginProviderDescriptor first = descriptor("provider.one", "plugin.one", "dup-name");
        PluginProviderDescriptor.Component colliding = new PluginProviderDescriptor.Component(
                "plugin.two",
                "plugin.two.factory",
                new PluginProviderDescriptor.XmlName("", "other"),
                List.of(new PluginProviderDescriptor.XmlName("", "dup-name")),
                List.of(),
                List.of(),
                Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
        PluginProviderDescriptor collidingProvider = new PluginProviderDescriptor(
                "provider.two",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-two",
                "sha256:two",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-two"),
                null,
                List.of(colliding));

        PluginDescriptorProjection.Result projection = PluginDescriptorProjection.project(
                List.of(first, collidingProvider), List.of());
        ImmutablePluginDescriptorRegistry.Snapshot snapshot =
                new ImmutablePluginDescriptorRegistry.Snapshot(
                        "sha256:collision", List.of(first, collidingProvider), projection);

        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics =
                CoreBuiltinDispatchParity.compare(snapshot, Set.of("dup-name", "other"));

        assertEquals(diagnostics.size(), 1);
        assertEquals(diagnostics.get(0).code(), "ALIAS_COLLISION");
        assertEquals(diagnostics.get(0).subject(), "dup-name");
    }

    private static ImmutablePluginDescriptorRegistry.Snapshot publishedCatalogSnapshot() {
        ImmutablePluginDescriptorRegistry.Publication publication =
                ImmutablePluginDescriptorRegistry.publish(
                        null,
                        List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                        List.of(),
                        null);
        assertTrue(publication.accepted(), publication.diagnostics().toString());
        return publication.snapshot();
    }

    private static Set<String> catalogLocalNames(ImmutablePluginDescriptorRegistry.Snapshot snapshot) {
        Set<String> names = new LinkedHashSet<>();
        for (PluginDescriptorProjection.ProjectedComponent component : snapshot.projection().components()) {
            names.add(component.xmlName().localName());
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                names.add(alias.localName());
            }
        }
        return names;
    }

    private static PluginProviderDescriptor descriptor(String providerId, String pluginId, String localName) {
        return new PluginProviderDescriptor(
                providerId,
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                providerId,
                "sha256:" + providerId,
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, providerId),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        pluginId,
                        pluginId + ".factory",
                        new PluginProviderDescriptor.XmlName("", localName),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}
