package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Proves the built-in catalog is complete, data-only and publishable. */
public class CoreBuiltinDescriptorCatalogTest {

    @Test
    public void catalogUsesBuiltInProvenanceAndDoesNotLoadProviderClasses() {
        PluginProviderDescriptor descriptor = CoreBuiltinDescriptorCatalog.descriptor();

        assertEquals(descriptor.providerId(), CoreBuiltinDescriptorCatalog.PROVIDER_ID);
        assertEquals(descriptor.provenance().sourceKind(),
                PluginDescriptorProvenance.SourceKind.BUILT_IN);
        assertEquals(descriptor.provenance().sourceId(), "webharvest-core");
        for (PluginProviderDescriptor.Component component : descriptor.components()) {
            assertFalse(component.factoryId().contains("Plugin"),
                    "Factory identifiers must not encode implementation class names");
            assertFalse(component.pluginId().contains("org.webharvest"),
                    "Logical plugin identities must not encode implementation packages");
        }
    }

    @Test
    public void catalogDeclaresEveryReviewedDispatchNameIncludingAliases() {
        Set<String> names = CoreBuiltinDescriptorCatalog.xmlLocalNames();

        assertEquals(names.size(), CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT);
        assertTrue(names.containsAll(Set.of(
                "body", "then", "def", "var-def", "get", "var", "set-var", "set")));
        assertEquals(uniqueXmlNames(CoreBuiltinDescriptorCatalog.descriptor()).size(), names.size());
    }

    @Test
    public void catalogPublishesWithoutDiagnostics() {
        ImmutablePluginDescriptorRegistry.Publication publication =
                ImmutablePluginDescriptorRegistry.publish(
                        null,
                        List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                        List.of(),
                        null);

        assertTrue(publication.accepted(), publication.diagnostics().toString());
        assertEquals(publication.diagnostics(), List.of());
        assertEquals(
                publication.snapshot().findByXmlName(
                        new PluginProviderDescriptor.XmlName("", "set-var"))
                        .orElseThrow()
                        .pluginId(),
                "core.set-var");
        assertEquals(
                publication.snapshot().findByXmlName(
                        new PluginProviderDescriptor.XmlName("", "set"))
                        .orElseThrow()
                        .pluginId(),
                "core.set-var");
        assertEquals(
                publication.snapshot().findByXmlName(
                        new PluginProviderDescriptor.XmlName("", "then"))
                        .orElseThrow()
                        .pluginId(),
                "core.body");
    }

    private static Set<PluginProviderDescriptor.XmlName> uniqueXmlNames(
            PluginProviderDescriptor descriptor) {
        Set<PluginProviderDescriptor.XmlName> names = new HashSet<>();
        for (PluginProviderDescriptor.Component component : descriptor.components()) {
            assertTrue(names.add(component.xmlName()), "duplicate primary name");
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                assertTrue(names.add(alias), "duplicate alias");
            }
        }
        return names;
    }
}
