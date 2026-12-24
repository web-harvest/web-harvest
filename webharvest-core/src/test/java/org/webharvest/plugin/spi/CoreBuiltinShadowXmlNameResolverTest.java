package org.webharvest.plugin.spi;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.CorePluginsRegistrar;

import java.util.LinkedHashSet;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/** Shadow XML name resolution parity against current Core dispatch. */
public class CoreBuiltinShadowXmlNameResolverTest {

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
    public void shadowResolverMatchesDispatchForEveryNameAndAlias() {
        CoreBuiltinShadowXmlNameResolver resolver =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();
        Set<String> dispatchNames = registry.getPublishedGeneration().getElementNames();

        assertEquals(dispatchNames.size(), CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT);
        assertTrue(dispatchNames.containsAll(
                Set.of("set-var", "set", "then", "var-def", "var", "body", "def", "get")));

        for (String name : dispatchNames) {
            assertTrue(registry.getPluginClass(name) != null, "Dispatch must map " + name);
            CoreBuiltinShadowXmlNameResolver.Resolution resolution =
                    resolver.resolve(name).orElseThrow(() ->
                            new AssertionError("Shadow resolver missed dispatch name " + name));
            assertEquals(resolution.localName(), name);
            assertFalse(resolution.pluginId().isBlank());
        }

        for (String name : CoreBuiltinDescriptorCatalog.xmlLocalNames()) {
            assertTrue(dispatchNames.contains(name), "Dispatch missed catalog name " + name);
            assertTrue(resolver.resolve(name).isPresent(), "Shadow resolver missed " + name);
        }
    }

    @Test
    public void aliasesResolveToTheSameLogicalPluginAsPrimaryNames() {
        CoreBuiltinShadowXmlNameResolver resolver =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog();

        assertSamePlugin(resolver, "set-var", "set", "core.set-var");
        assertSamePlugin(resolver, "body", "then", "core.body");
        assertSamePlugin(resolver, "def", "var-def", "core.def");
        assertSamePlugin(resolver, "get", "var", "core.get");
        assertFalse(resolver.resolve("set-var").orElseThrow().alias());
        assertTrue(resolver.resolve("set").orElseThrow().alias());
        assertEquals(resolver.resolve("set").orElseThrow().primaryLocalName(), "set-var");
    }

    @Test
    public void unknownAndNullNamesAreUnresolvedInShadowAndDispatch() {
        CoreBuiltinShadowXmlNameResolver resolver =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();

        assertTrue(resolver.resolve("missing-plugin").isEmpty());
        assertNull(registry.getPluginClass("missing-plugin"));
        assertTrue(resolver.resolve(null).isEmpty());
        assertNull(registry.getPluginClass(null));
    }

    @Test
    public void shadowResolverPublishesCatalogWithoutRegistrarBootstrap() {
        CorePluginsRegistrar.reset();
        CoreBuiltinShadowXmlNameResolver resolver =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog();

        assertTrue(resolver.resolve("http").isPresent());
        assertEquals(resolver.resolve("http").orElseThrow().pluginId(), "core.http");
        assertFalse(resolver.generationId().isBlank());
        assertEquals(
                resolvedNames(resolver),
                CoreBuiltinDescriptorCatalog.xmlLocalNames());
    }

    private static void assertSamePlugin(
            CoreBuiltinShadowXmlNameResolver resolver,
            String primary,
            String alias,
            String pluginId) {
        CoreBuiltinShadowXmlNameResolver.Resolution primaryResolution =
                resolver.resolve(primary).orElseThrow();
        CoreBuiltinShadowXmlNameResolver.Resolution aliasResolution =
                resolver.resolve(alias).orElseThrow();
        assertEquals(primaryResolution.pluginId(), pluginId);
        assertEquals(aliasResolution.pluginId(), pluginId);
        assertEquals(primaryResolution.primaryLocalName(), primary);
        assertEquals(aliasResolution.primaryLocalName(), primary);
    }

    private static Set<String> resolvedNames(CoreBuiltinShadowXmlNameResolver resolver) {
        Set<String> names = new LinkedHashSet<>();
        for (String name : CoreBuiltinDescriptorCatalog.xmlLocalNames()) {
            assertTrue(resolver.resolve(name).isPresent(), "Unresolved catalog name " + name);
            names.add(name);
        }
        return names;
    }
}
