package org.webharvest.ioc;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.WebScraper;

import com.google.inject.Guice;
import com.google.inject.Injector;

import static org.mockito.Mockito.mock;

/** Verifies the Guice adapter composes framework-neutral Core contracts explicitly. */
public class ScraperModuleCompositionTest {

    @Test
    public void contextAndScraperAreComposedThroughExplicitPorts() {
        Injector injector = Guice.createInjector(new ScraperModule("target"));

        Config config = mock(Config.class);
        DynamicScopeContext context = injector.getInstance(ContextFactory.class).create(config);
        assertNotNull(context.getScriptEngineFactory());
        assertSame(config, context.getConfig());

        ScraperScope scope = injector.getInstance(ScraperScope.class);
        scope.enter(new ScopeAttributeHolder());
        try {
            assertNotNull(injector.getInstance(WebScraper.class));
        } finally {
            scope.exit();
        }
    }
}
