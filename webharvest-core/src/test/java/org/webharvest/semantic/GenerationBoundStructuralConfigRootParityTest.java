package org.webharvest.semantic;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;
import org.webharvest.plugin.metadata.PluginDescriptor;
import org.webharvest.plugin.metadata.PluginMetadataCatalog;

/**
 * Locks the generation-bound structural {@code config} root to the catalog projection.
 */
public class GenerationBoundStructuralConfigRootParityTest {

    @Test
    public void structuralConfigRootMatchesCatalogProjection() {
        PluginDescriptor catalogDescriptor = PluginMetadataCatalog.getAllDescriptors().stream()
                .filter(descriptor -> "config".equals(descriptor.getElementName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("catalog missing config descriptor"));

        Stage1PluginDescriptor fromCatalog = Stage1PluginDescriptor.fromCatalog(catalogDescriptor);
        Stage1PluginDescriptor structural = Stage1PluginDescriptor.forStructuralConfigRoot();

        assertEquals(structural.getId(), fromCatalog.getId());
        assertEquals(structural.getNamespaceUri(), fromCatalog.getNamespaceUri());
        assertEquals(structural.getLocalName(), fromCatalog.getLocalName());
        assertEquals(structural.getClassName(), fromCatalog.getClassName());
        assertEquals(structural.hasReliableSchema(), fromCatalog.hasReliableSchema());
        assertEquals(structural.getOptionalAttributes(), fromCatalog.getOptionalAttributes());
        assertEquals(structural.getCanAppearAtRoot(), fromCatalog.getCanAppearAtRoot());
        assertEquals(structural.getChildPolicy(), fromCatalog.getChildPolicy());
        assertTrue(structural.getCanAppearAtRoot().orElse(false));
    }
}