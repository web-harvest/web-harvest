package org.webharvest.runtime.registry;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;

import org.testng.annotations.Test;
import org.webharvest.WHConstants;
import org.webharvest.plugin.core.SetVarPlugin;

public class PluginGenerationDispatchResolverTest {

    @Test
    public void forBuiltInCatalog_resolvesCore10AndCore20Namespaces() {
        PluginGenerationDispatchResolver resolver =
                PluginGenerationDispatchResolver.forBuiltInCatalog("resolver-legacy-ns");
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("resolver-legacy-ns");
        assertSame(
                SetVarPlugin.class,
                resolver.resolveClass(
                        WHConstants.XMLNS_CORE_10,
                        "set-var",
                        generation.getDispatchGeneration()));
        assertSame(
                SetVarPlugin.class,
                resolver.resolveClass(
                        "http://web-harvest.sourceforge.net/schema/2.0/core",
                        "set-var",
                        generation.getDispatchGeneration()));
    }

    @Test
    public void forPinnedLocalDispatch_usesDispatchTableRegardlessOfNamespace() {
        ImmutablePluginDispatchGeneration dispatch =
                ImmutablePluginDispatchGeneration.builder()
                        .put("probe", SetVarPlugin.class)
                        .buildForRuntime("local-dispatch-resolver");
        PluginGenerationDispatchResolver resolver =
                PluginGenerationDispatchResolver.forPinnedLocalDispatch(dispatch);
        assertSame(
                SetVarPlugin.class,
                resolver.resolveClass("urn:foreign", "probe", dispatch));
        assertNull(resolver.resolveClass("urn:foreign", "missing", dispatch));
    }
}