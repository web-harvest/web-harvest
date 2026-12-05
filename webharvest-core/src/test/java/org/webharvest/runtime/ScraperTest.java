package org.webharvest.runtime;

import static org.testng.Assert.*;

import org.testng.annotations.Test;

/**
 * Test class for Scraper component - responsible for executing scraping sessions.
 * This test verifies basic Scraper functionality without complex mocking.
 */
public class ScraperTest {

    @Test
    public void testScraperExists() {
        Class<?> clazz = Scraper.class;

        assertNotNull(clazz, "Scraper class should exist");
        assertTrue(org.webharvest.runtime.WebScraper.class.isAssignableFrom(clazz),
                   "Scraper should implement WebScraper interface");
    }

    @Test
    public void testScraperConstructor() {
        Scraper scraper = new Scraper();

        assertNotNull(scraper, "Scraper should be created successfully");
    }
}
