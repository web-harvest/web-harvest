package org.webharvest.ioc;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.OutOfScopeException;
import org.testng.annotations.Test;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.WebScraper;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNotSame;
import static org.testng.Assert.expectThrows;

/**
 * Verifies the boundary between the stateless scraper facade and legacy
 * execution-owned Guice scope.
 */
public class ScraperProvisioningLifecycleTest {

    @Test
    public void concreteScraperCanBeRequestedOutsideLegacyScrapingScope() {
        Injector injector = Guice.createInjector(new ScraperModule("."));

        Scraper first = injector.getInstance(Scraper.class);
        Scraper second = injector.getInstance(Scraper.class);

        assertNotNull(first);
        assertNotNull(second);
        assertNotSame(first, second,
                "The unscoped facade must remain fresh rather than becoming runtime-global");
    }

    @Test
    public void webScraperBindingRemainsOwnedByLegacyScrapingScope() {
        Injector injector = Guice.createInjector(new ScraperModule("."));

        expectThrows(OutOfScopeException.class,
                () -> injector.getInstance(WebScraper.class));
    }
}
