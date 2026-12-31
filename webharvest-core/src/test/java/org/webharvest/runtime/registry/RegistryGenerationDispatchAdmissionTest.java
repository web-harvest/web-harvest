package org.webharvest.runtime.registry;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.testng.annotations.Test;
import org.webharvest.definition.CoreBuiltinSnapshotDispatch;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.WHConstants;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

public class RegistryGenerationDispatchAdmissionTest {

    private static final String CSV_NS = "urn:example:csv";
    private static final String ALT_NS = "urn:example:alt";

    @Test
    public void admitsComponentWhenDispatchBindsMatchingPluginClass() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        PluginDescriptorProjection.ProjectedComponent csv = generation.getMetadataCatalog()
                .components()
                .stream()
                .filter(c -> "csv.read".equals(c.pluginId()))
                .findFirst()
                .orElseThrow();
        assertTrue(RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                csv,
                generation.getDispatchGeneration(),
                generation.getClassesByPluginId()));
    }

    @Test
    public void rejectsSameLocalNameWhenDispatchBindsDifferentPlugin() {
        PluginProviderDescriptor alt = new PluginProviderDescriptor(
                "com.example.alt",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "alt",
                "sha256:alt",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "alt"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "alt.read",
                        "alt.read.factory",
                        new PluginProviderDescriptor.XmlName(ALT_NS, "csv"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        ImmutablePluginDispatchGeneration dispatch =
                CoreBuiltinSnapshotDispatch.dispatchBuilderFromSnapshot(
                        PluginDescriptorRegistryComposer.composeWithExternal(
                                null, List.of(externalCsv()), List.of(), null).snapshot(),
                        bindings)
                        .buildForRuntime("admission-qualified");
        PluginDescriptorProjection.ProjectedComponent altComponent =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(alt), List.of(), null)
                        .snapshot()
                        .projection()
                        .components()
                        .get(0);
        assertFalse(RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                altComponent, dispatch, bindings));
    }

    @Test
    public void resolveExecutablePluginClass_rejectsForeignNamespaceSameLocalName() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        assertNull(RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                ALT_NS,
                "csv",
                generation.getDispatchGeneration(),
                generation.getClassesByPluginId(),
                generation.getSnapshot(),
                org.webharvest.semantic.NamespaceAliasTable.coreDefaults()));
        assertSame(
                SetVarPlugin.class,
                RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                        CSV_NS,
                        "csv",
                        generation.getDispatchGeneration(),
                        generation.getClassesByPluginId(),
                        generation.getSnapshot(),
                        org.webharvest.semantic.NamespaceAliasTable.coreDefaults()));
    }

    @Test
    public void builtInElementsResolveAcrossLegacyCoreNamespaces() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("legacy-sweep");
        String[] namespaces = {
                WHConstants.XMLNS_CORE,
                WHConstants.XMLNS_CORE_10,
                "http://web-harvest.sourceforge.net/schema/2.0/core",
                "http://web-harvest/schema/2.0/core"
        };
        String[] elements = {"set-var", "def", "get", "template", "http"};
        for (String namespace : namespaces) {
            for (String localName : elements) {
                assertNotNull(
                        RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                                namespace,
                                localName,
                                generation.getDispatchGeneration(),
                                generation.getClassesByPluginId(),
                                generation.getSnapshot(),
                                org.webharvest.semantic.NamespaceAliasTable.coreDefaults()),
                        namespace + " " + localName);
            }
        }
    }

    @Test
    public void resolveExecutablePluginClass_matchesCore10DescriptorToCore21Document() {
        PluginProviderDescriptor core10Only = new PluginProviderDescriptor(
                "com.example.core10",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "core10-probe",
                "sha256:core10",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "core10-probe"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "core10.probe",
                        "core10.probe.factory",
                        new PluginProviderDescriptor.XmlName(WHConstants.XMLNS_CORE_10, "probe"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
        var composed = PluginDescriptorRegistryComposer.composeWithExternal(
                null, List.of(core10Only), List.of(), null);
        assertTrue(composed.accepted());
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("core10.probe", SetVarPlugin.class);
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.fromSnapshot(
                        "core10-qualified-match", composed.snapshot(), bindings);
        assertSame(
                SetVarPlugin.class,
                RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                        WHConstants.XMLNS_CORE,
                        "probe",
                        generation.getDispatchGeneration(),
                        generation.getClassesByPluginId(),
                        generation.getSnapshot(),
                        org.webharvest.semantic.NamespaceAliasTable.coreDefaults()));
    }

    @Test
    public void resolveExecutablePluginClass_admitsLegacyCoreNamespacesForBuiltIns() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("legacy-core-admission");
        assertSame(
                SetVarPlugin.class,
                RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                        WHConstants.XMLNS_CORE_10,
                        "set-var",
                        generation.getDispatchGeneration(),
                        generation.getClassesByPluginId(),
                        generation.getSnapshot(),
                        org.webharvest.semantic.NamespaceAliasTable.coreDefaults()));
        assertSame(
                SetVarPlugin.class,
                RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                        "http://web-harvest/schema/2.0/core",
                        "set-var",
                        generation.getDispatchGeneration(),
                        generation.getClassesByPluginId(),
                        generation.getSnapshot(),
                        org.webharvest.semantic.NamespaceAliasTable.coreDefaults()));
    }

    @Test
    public void admitsAliasWhenDispatchBindsAliasLocalName() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        PluginDescriptorProjection.ProjectedComponent component = generation.getMetadataCatalog()
                .components()
                .stream()
                .filter(c -> "csv.read".equals(c.pluginId()))
                .findFirst()
                .orElseThrow();
        ImmutablePluginDispatchGeneration aliasOnly =
                ImmutablePluginDispatchGeneration.builder()
                        .put("read-csv", SetVarPlugin.class)
                        .buildForRuntime("alias-admission");
        assertTrue(RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                component, aliasOnly, generation.getClassesByPluginId()));
    }

    @Test
    public void admitsConfigComponentWithoutImplementationBinding() {
        PluginDescriptorProjection.ProjectedComponent config = new PluginDescriptorProjection.ProjectedComponent(
                "core",
                "config",
                new PluginProviderDescriptor.XmlName(WHConstants.XMLNS_CORE, "config"),
                List.of(),
                null,
                null,
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN, "core"),
                null,
                List.of());
        ImmutablePluginDispatchGeneration emptyDispatch =
                ImmutablePluginDispatchGeneration.empty();
        assertTrue(RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                config, emptyDispatch, Map.of()));
    }

    @Test
    public void rejectsComponentWhenBindingMissing() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        PluginDescriptorProjection.ProjectedComponent csv = generation.getMetadataCatalog()
                .components()
                .stream()
                .filter(c -> "csv.read".equals(c.pluginId()))
                .findFirst()
                .orElseThrow();
        Map<String, Class<? extends Plugin>> withoutCsv = new HashMap<>(
                generation.getClassesByPluginId());
        withoutCsv.remove("csv.read");
        assertFalse(RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                csv, generation.getDispatchGeneration(), withoutCsv));
    }

    @Test
    public void resolveExecutablePluginClass_rejectsBlankLocalNames() {
        RuntimePluginRegistryGeneration generation = generationWithCsvExternal();
        var aliases = org.webharvest.semantic.NamespaceAliasTable.coreDefaults();
        assertNull(RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                CSV_NS,
                null,
                generation.getDispatchGeneration(),
                generation.getClassesByPluginId(),
                generation.getSnapshot(),
                aliases));
        assertNull(RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                CSV_NS,
                "   ",
                generation.getDispatchGeneration(),
                generation.getClassesByPluginId(),
                generation.getSnapshot(),
                aliases));
    }

    @Test
    public void deprecatedOverloadAdmitsConfigWithoutBindings() {
        PluginDescriptorProjection.ProjectedComponent config = new PluginDescriptorProjection.ProjectedComponent(
                "core",
                "config",
                new PluginProviderDescriptor.XmlName(WHConstants.XMLNS_CORE, "config"),
                List.of(),
                null,
                null,
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN, "core"),
                null,
                List.of());
        assertTrue(RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                config, ImmutablePluginDispatchGeneration.empty()));
    }

    private static RuntimePluginRegistryGeneration generationWithCsvExternal() {
        var composed = PluginDescriptorRegistryComposer.composeWithExternal(
                null, List.of(externalCsv()), List.of(), null);
        assertTrue(composed.accepted());
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        return RuntimePluginRegistryGeneration.fromSnapshot(
                "admission-test", composed.snapshot(), bindings);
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
                        new PluginProviderDescriptor.XmlName(CSV_NS, "csv"),
                        List.of(new PluginProviderDescriptor.XmlName(CSV_NS, "read-csv")),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}