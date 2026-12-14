package org.webharvest.ioc;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.WebScraper;

import com.google.inject.Guice;
import com.google.inject.Injector;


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
            Scraper scraper = injector.getInstance(Scraper.class);
            assertNotNull(scraper);
            assertSame(scraper, injector.getInstance(WebScraper.class),
                "Both host-facing types must resolve to the same adapter-composed scraper");
        } finally {
            scope.exit();
        }
    }
}
