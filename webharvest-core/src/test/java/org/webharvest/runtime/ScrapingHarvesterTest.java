package org.webharvest.runtime;

import static org.testng.Assert.*;
import static org.mockito.Mockito.mock;

import java.util.concurrent.atomic.AtomicBoolean;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.ioc.ScraperScope;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.Harvester.ContextInitCallback;

/**
 * Test class for ScrapingHarvester component - responsible for creating and executing harvesters.
 * This test verifies basic functionality of the ScrapingHarvester component.
 */
public class ScrapingHarvesterTest {

    @Test
    public void testScrapingHarvesterExists() {
        Class<?> clazz = ScrapingHarvester.class;

        assertNotNull(clazz, "ScrapingHarvester class should exist");
        assertTrue(org.webharvest.Harvester.class.isAssignableFrom(clazz),
                   "ScrapingHarvester should implement Harvester interface");
    }

    @Test
    public void testContextInitCallbackInterface() {
        Class<?> clazz = ContextInitCallback.class;

        assertNotNull(clazz, "ContextInitCallback interface should exist");
        assertTrue(clazz.isInterface(), "ContextInitCallback should be an interface");
    }

    @Test
    public void testExecutionCompletesSessionOnTheContextEventPort() {
        SynchronousRuntimeEventPort eventPort = new SynchronousRuntimeEventPort();
        AtomicBoolean completionEventReceived = new AtomicBoolean(false);
        eventPort.subscribe(SessionCompletedEvent.class, event -> completionEventReceived.set(true));

        Config config = mock(Config.class);
        ScrapingHarvester harvester = new ScrapingHarvester(
                () -> mock(WebScraper.class),
                ignored -> new ScraperContext(),
                () -> eventPort,
                new ScraperScope(),
                config);

        DynamicScopeContext context = harvester.execute(ignored -> { });

        assertNotNull(context.getSession());
        assertEquals(context.getSession().getStatus(), SessionStatus.COMPLETED);
        assertTrue(completionEventReceived.get(),
                "The session completion event must be published on the context event port");
        assertSame(context.getEventPort(), eventPort);
    }

}
