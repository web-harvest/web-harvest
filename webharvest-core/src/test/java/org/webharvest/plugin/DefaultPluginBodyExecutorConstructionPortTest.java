package org.webharvest.plugin;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.core.EmptyPlugin;
import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.PluginInstanceLease;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Verifies framework-neutral construction for nested plugins on the legacy
 * registry path, without requiring Guice on the caller path.
 */
public class DefaultPluginBodyExecutorConstructionPortTest {

    @BeforeClass
    public void registerCorePlugins() {
        CorePluginsRegistrar.registerCorePlugins();
    }

    @Test
    public void explicitConstructionPortCreatesNestedPluginWithoutGuiceCallerDependency() {
        AtomicReference<Class<? extends Plugin>> requestedClass = new AtomicReference<>();
        PluginConstructionPort constructionPort = pluginClass -> {
            requestedClass.set(pluginClass);
            return new EmptyPlugin();
        };
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("construction-port-test");
        RuntimePluginFactory factory =
                RuntimePluginFactory.forRegistryGeneration(generation, constructionPort);
        DefaultPluginBodyExecutor executor = new DefaultPluginBodyExecutor(factory, constructionPort);

        Plugin child = executor.createChildPlugin(
            new DefaultPluginConfiguration(
                "child", "http://org.webharvest/schema/2.1/core", "empty"),
            null);

        assertNotNull(child);
        assertTrue(child instanceof PluginInstanceLease);
        assertSame(requestedClass.get(), EmptyPlugin.class);
        assertTrue(child.isInitialized());
    }
}
