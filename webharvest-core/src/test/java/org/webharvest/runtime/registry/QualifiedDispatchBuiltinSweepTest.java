package org.webharvest.runtime.registry;

import static org.testng.Assert.assertNotNull;

import org.testng.annotations.Test;
import org.webharvest.WHConstants;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.semantic.NamespaceAliasTable;

/**
 * Exhaustive qualified-dispatch resolution sweep for built-in catalog components.
 */
public class QualifiedDispatchBuiltinSweepTest {

    @Test
    public void everySnapshotComponentResolvesAcrossLegacyCoreNamespaces() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("builtin-qualified-sweep");
        String[] namespaces = {
                WHConstants.XMLNS_CORE,
                WHConstants.XMLNS_CORE_10,
                "http://web-harvest.sourceforge.net/schema/2.0/core",
                "http://web-harvest/schema/2.0/core"
        };
        for (PluginDescriptorProjection.ProjectedComponent component :
                generation.getSnapshot().projection().components()) {
            String localName = component.xmlName().localName();
            if ("config".equals(localName)) {
                continue;
            }
            for (String namespace : namespaces) {
                assertNotNull(
                        RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                                namespace,
                                localName,
                                generation.getDispatchGeneration(),
                                generation.getClassesByPluginId(),
                                generation.getSnapshot(),
                                NamespaceAliasTable.coreDefaults()),
                        namespace + " " + localName + " (" + component.pluginId() + ")");
            }
        }
    }
}