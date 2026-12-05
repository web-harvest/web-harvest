package org.webharvest.ioc;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNotSame;
import static org.testng.Assert.assertSame;

import org.testng.annotations.Test;
import org.webharvest.runtime.ContextFactory;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.composition.RuntimePluginFactory;

import com.google.inject.Guice;
import com.google.inject.Injector;

/**
 * Verifies that each Guice-backed scraper context receives its owning runtime
 * plugin factory rather than consulting a process-global injector.
 */
public class ScraperModuleRuntimePluginFactoryTest {

    @Test
    public void eachContextReceivesItsOwningRuntimePluginFactory() {
        Injector firstInjector = Guice.createInjector(
                new ScraperModule(System.getProperty("user.dir")));
        Injector secondInjector = Guice.createInjector(
                new ScraperModule(System.getProperty("user.dir")));

        DynamicScopeContext firstContext =
                firstInjector.getInstance(ContextFactory.class).create(null);
        DynamicScopeContext secondContext =
                secondInjector.getInstance(ContextFactory.class).create(null);

        RuntimePluginFactory firstFactory = firstContext.getPluginFactory();
        RuntimePluginFactory secondFactory = secondContext.getPluginFactory();

        assertNotNull(firstFactory, "The first context must receive a plugin factory");
        assertNotNull(secondFactory, "The second context must receive a plugin factory");
        assertSame(firstFactory, firstInjector.getInstance(RuntimePluginFactory.class));
        assertSame(secondFactory, secondInjector.getInstance(RuntimePluginFactory.class));
        assertNotSame(firstFactory, secondFactory,
                "Independent Guice runtimes must not share a plugin factory");
    }
}
