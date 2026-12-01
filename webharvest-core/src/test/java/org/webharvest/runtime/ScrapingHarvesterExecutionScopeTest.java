package org.webharvest.runtime;

import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.definition.Config;
import org.webharvest.ioc.ContextFactory;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.ioc.ScraperScope;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Failure-path tests for the default Harvester execution-scope boundary. */
public class ScrapingHarvesterExecutionScopeTest {

    @Test
    public void executionGenerationsIncreaseAndRejectOverlappingRuns() {
        ScrapingHarvester harvester = createHarvester(
                new ExecutionScopeContext(), new EventBus(), new ThrowingSubscriber(
                    new IllegalStateException("unused")), mock(WebScraper.class));

        long first = harvester.beginExecutionGeneration();
        assertEquals(harvester.getExecutionGeneration(), first);
        try {
            harvester.beginExecutionGeneration();
            fail("Overlapping executions on one Harvester must be rejected");
        } catch (IllegalStateException expected) {
            // Expected: one Harvester instance has one active execution route.
        }
        harvester.endExecutionGeneration(first);

        long second = harvester.beginExecutionGeneration();
        assertTrue(second > first);
        harvester.endExecutionGeneration(second);
    }

    @Test
    public void directExecutionRejectsConcurrentUseOfTheSameHarvester() throws Exception {
        CountDownLatch scraperEntered = new CountDownLatch(1);
        CountDownLatch releaseScraper = new CountDownLatch(1);
        AtomicReference<Throwable> firstFailure = new AtomicReference<>();
        WebScraper scraper = mock(WebScraper.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            scraperEntered.countDown();
            releaseScraper.await();
            return null;
        }).when(scraper).execute(org.mockito.ArgumentMatchers.any(DynamicScopeContext.class));

        ScrapingHarvester harvester = new ScrapingHarvester(
                () -> scraper,
                config -> new ScraperContext(),
                null,
                new ScraperScope(),
                mock(Config.class),
                null);

        Thread firstExecution = new Thread(() -> {
            try {
                harvester.execute(context -> { });
            } catch (Throwable failure) {
                firstFailure.set(failure);
            }
        });
        firstExecution.start();
        try {
            assertTrue(scraperEntered.await(5, TimeUnit.SECONDS));
            try {
                harvester.execute(context -> { });
                fail("A second thread must not execute the same Harvester concurrently");
            } catch (IllegalStateException expected) {
                // Expected: the first execution owns this Harvester generation.
            }
        } finally {
            releaseScraper.countDown();
        }
        firstExecution.join(5000L);

        assertFalse(firstExecution.isAlive());
        assertNull(firstFailure.get());
    }

    @Test
    public void directFactoryExecutionOwnsAndAdvancesItsGeneration() {
        WebScraper scraper = mock(WebScraper.class);
        ScrapingHarvester harvester = new ScrapingHarvester(
                () -> scraper,
                config -> new ScraperContext(),
                null,
                new ScraperScope(),
                mock(Config.class),
                null);

        harvester.execute(context -> { });
        long first = harvester.getExecutionGeneration();
        assertTrue(first > 0L);

        harvester.execute(context -> { });
        long second = harvester.getExecutionGeneration();
        assertTrue(second > first);
    }

    @Test
    public void reportsScopeCleanupFailureAfterSuccessfulExecution() {
        EventBus eventBus = new EventBus();
        ExecutionScopeContext executionScope = new ExecutionScopeContext();
        IllegalStateException callbackFailure = new IllegalStateException("subscriber cleanup failed");
        ThrowingSubscriber subscriber = new ThrowingSubscriber(callbackFailure);
        WebScraper scraper = mock(WebScraper.class);

        ScrapingHarvester harvester = createHarvester(
                executionScope, eventBus, subscriber, scraper);

        try {
            harvester.execute(context -> { });
            fail("Expected execution-scope cleanup failure");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution subscribers could not be retired");
            assertSame(expected.getCause(), callbackFailure);
        }
    }

    @Test
    public void preservesExecutionFailureAndAttachesScopeCleanupFailure() {
        EventBus eventBus = new EventBus();
        ExecutionScopeContext executionScope = new ExecutionScopeContext();
        IllegalStateException callbackFailure = new IllegalStateException("subscriber cleanup failed");
        IllegalStateException executionFailure = new IllegalStateException("scraper failed");
        ThrowingSubscriber subscriber = new ThrowingSubscriber(callbackFailure);
        WebScraper scraper = mock(WebScraper.class);
        doThrow(executionFailure).when(scraper).execute(
                org.mockito.ArgumentMatchers.any(DynamicScopeContext.class));

        ScrapingHarvester harvester = createHarvester(
                executionScope, eventBus, subscriber, scraper);

        try {
            harvester.execute(context -> { });
            fail("Expected the primary scraper failure");
        } catch (IllegalStateException expected) {
            assertSame(expected, executionFailure);
            assertEquals(expected.getSuppressed().length, 1);
            Throwable cleanupFailure = expected.getSuppressed()[0];
            assertNotNull(cleanupFailure.getCause());
            assertSame(cleanupFailure.getCause(), callbackFailure);
        }
    }

    private static ScrapingHarvester createHarvester(
            final ExecutionScopeContext executionScope,
            final EventBus eventBus,
            final ThrowingSubscriber subscriber,
            final WebScraper scraper) {
        ContextFactory contextFactory = config -> new ScraperContext();
        return new ScrapingHarvester(
                () -> {
                    executionScope.register(eventBus, subscriber);
                    return scraper;
                },
                contextFactory,
                null,
                new ScraperScope(),
                mock(Config.class),
                () -> executionScope);
    }

    private static final class ThrowingSubscriber
            implements ExecutionScopeContext.ScopedSubscriber {
        private final RuntimeException failure;

        private ThrowingSubscriber(final RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public void onScopeClosed() {
            throw failure;
        }

        @Subscribe
        public void onEvent(final Object event) {
            // Registration is exercised; no event delivery is needed in this test.
        }
    }
}
