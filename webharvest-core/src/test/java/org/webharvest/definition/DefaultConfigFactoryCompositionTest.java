package org.webharvest.definition;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.testng.annotations.Test;
import org.webharvest.ioc.ScraperModule;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class DefaultConfigFactoryCompositionTest {

    @Test
    public void scraperModuleProvidesSingletonFactoryThatCreatesAndReloadsXmlConfigs() {
        Injector injector = Guice.createInjector(new ScraperModule("target"));

        ConfigFactory firstFactory = injector.getInstance(ConfigFactory.class);
        ConfigFactory secondFactory = injector.getInstance(ConfigFactory.class);

        assertSame(firstFactory, secondFactory, "ConfigFactory should remain singleton-scoped");

        ConfigSource firstSource = new BufferConfigSource(
                "<config xmlns=\"http://org.webharvest/schema/2.1/core\"/>");
        ConfigSource secondSource = new BufferConfigSource(
                "<config xmlns=\"http://org.webharvest/schema/2.1/core\"/>");

        Config firstConfig = firstFactory.create(firstSource);
        Config secondConfig = firstFactory.create(secondSource);

        assertTrue(firstConfig instanceof XMLConfig, "Guice factory should create XMLConfig");
        assertTrue(secondConfig instanceof XMLConfig, "Guice factory should create XMLConfig");
        assertTrue(firstConfig != secondConfig, "Each create call should return a distinct config");
        assertSame(firstSource, firstConfig.getConfigSource());
        assertSame(secondSource, secondConfig.getConfigSource());

        firstConfig.reload();
        secondConfig.reload();

        assertNotNull(firstConfig.getConfigurationTree(), "First XMLConfig should reload through Guice composition");
        assertNotNull(secondConfig.getConfigurationTree(), "Second XMLConfig should reload through Guice composition");
    }
}
