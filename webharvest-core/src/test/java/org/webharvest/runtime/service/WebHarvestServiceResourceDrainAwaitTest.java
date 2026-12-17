/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.service;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.session.ResourceDrainTrackedSession;
import org.webharvest.runtime.session.ScraperSessionImpl;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.events.SessionStartedEvent;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Separates observed worker exit from completion of owner-resource cleanup. */
public class WebHarvestServiceResourceDrainAwaitTest {

    @Test
    public void directlyConstructedSessionDoesNotClaimServiceOwnedDrainCapability() {
        ScraperSessionImpl manual = new ScraperSessionImpl("manual-session", null, mock(Config.class));
        assertFalse(manual instanceof ResourceDrainTrackedSession,
            "Only sessions whose drain is owned by WebHarvestService may expose the drain wait");
    }

    @Test
    public void hostCanAwaitResourceDrainAfterWorkerExit() throws Exception {
        EventBus eventBus = new EventBus();
        BlockingResourceCloseListener listener = new BlockingResourceCloseListener();
        eventBus.register(listener);
        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            try {
                tracked.awaitResourceDrainCompletion(-1);
                org.testng.Assert.fail("Negative resource-drain wait timeout must be rejected");
            } catch (IllegalArgumentException expected) {
                // Invalid timeout is rejected before waiting.
            }

            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(5000), "Worker invocation should exit");
            assertTrue(listener.closeEntered.await(5, TimeUnit.SECONDS),
                "The detached cleanup coordinator should enter resource close");

            assertFalse(tracked.isResourceDrainComplete(),
                "Worker exit must not be reported as resource-drain completion");
            assertFalse(tracked.awaitResourceDrainCompletion(50),
                "The host wait must remain pending while resource close is blocked");

            listener.releaseClose.countDown();
            assertTrue(tracked.awaitResourceDrainCompletion(5000),
                "The host wait should complete after diagnostics are published");
            tracked.awaitResourceDrainCompletion();
            assertTrue(tracked.isResourceDrainComplete());
            assertEquals(tracked.getResourceDiagnostics().get(0).getState(), "CLOSED");

            service.shutdown();
        } finally {
            listener.releaseClose.countDown();
            service.shutdown();
        }
    }

    @Test
    public void resourceDrainWaitCompletesAfterFatalDrainFailureIsPublished() throws Exception {
        EventBus eventBus = new EventBus();
        eventBus.register(new FatalResourceCloseListener());
        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;

            assertTrue(tracked.awaitExecutionCompletion(5000),
                "Worker invocation should exit before the detached drain reports its fatal failure");
            assertTrue(tracked.awaitResourceDrainCompletion(5000),
                "The drain wait must complete even when the drain coordinator records a fatal failure");
            assertTrue(tracked.isResourceDrainComplete());
            assertEquals(tracked.getResourceDiagnostics().get(0).getState(), "DRAIN_FAILED",
                "The failure diagnostic must be published before the completion signal");

        } finally {
            service.shutdown();
        }
    }

    private static final class FatalResourceCloseListener {
        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/fatal-close", null, () -> {
                    throw new AssertionError("controlled fatal close failure");
                });
        }
    }

    private static final class BlockingResourceCloseListener {
        private final CountDownLatch closeEntered = new CountDownLatch(1);
        private final CountDownLatch releaseClose = new CountDownLatch(1);

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/blocking-close", null, () -> {
                    closeEntered.countDown();
                    releaseClose.await();
                });
        }
    }
}
