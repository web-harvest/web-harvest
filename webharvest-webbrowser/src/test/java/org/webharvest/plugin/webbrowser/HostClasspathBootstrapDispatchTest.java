package org.webharvest.plugin.webbrowser;

import static org.testng.Assert.assertNotNull;

import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.Test;
import org.webharvest.WHConstants;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.runtime.extension.host.HostClasspathExtensionBootstrap;
import org.webharvest.runtime.registry.RegistryGenerationDispatchAdmission;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.semantic.NamespaceAliasTable;

public class HostClasspathBootstrapDispatchTest {

    @Test
    public void bootstrap_preservesNestedConfigQualifiedDispatch() {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("webbrowser-bootstrap-test");
        HostClasspathExtensionBootstrap.bootstrapHostClasspathModules(publication);
        RuntimePluginRegistryGeneration generation = publication.captureCurrent();
        List<String> configOwners = new ArrayList<>();
        for (PluginDescriptorProjection.ProjectedComponent component
                : generation.getSnapshot().projection().components()) {
            if ("config".equals(component.xmlName().localName())) {
                configOwners.add(component.pluginId());
            }
        }
        Class<? extends Plugin> configClass = RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                WHConstants.XMLNS_CORE,
                "config",
                generation.getDispatchGeneration(),
                generation.getClassesByPluginId(),
                generation.getSnapshot(),
                NamespaceAliasTable.coreDefaults());
        assertNotNull(
                configClass,
                "Nested core config must remain admitted after host classpath bootstrap; "
                        + "configOwners=" + configOwners
                        + " bindingsHasConfig="
                        + generation.getClassesByPluginId().keySet().stream()
                                .filter(id -> id.contains("config"))
                                .toList());
    }
}