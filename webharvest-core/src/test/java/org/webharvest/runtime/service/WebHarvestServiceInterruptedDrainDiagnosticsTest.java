/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.service;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ResourceDrainTrackedSession;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.SessionResourceDiagnostic;
import org.webharvest.runtime.session.events.SessionStartedEvent;

import com.google.common.eventbus.EventBus;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/** Verifies partial interrupted-drain evidence through the embedding-host session API. */
public class WebHarvestServiceInterruptedDrainDiagnosticsTest {

    @Test
    public void hostCanQueryPartialResourceReportsAfterInterruptedDrain() throws Exception {
        EventBus eventBus = new EventBus();
        InterruptingDrainListener listener = new InterruptingDrainListener();
        eventBus.register(listener);

        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus)) {
                @Override
                void beforeResourceDrain() {
                    Thread.currentThread().interrupt();
                }
            };
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(5000), "Worker invocation should exit");
            assertTrue(tracked.awaitResourceDrainCompletion(10000),
                "The drain wait should complete after interrupted-drain diagnostics are published");

            // Shutdown must still complete after the detached resource-drain continuation.
            service.shutdown();

            List<SessionResourceDiagnostic> diagnostics = tracked.getResourceDiagnostics();
            SessionResourceDiagnostic closed = diagnostics.stream()
                .filter(item -> "test/interrupt-cleanup".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);
            SessionResourceDiagnostic quarantined = diagnostics.stream()
                .filter(item -> "test/leased-resource".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);
            SessionResourceDiagnostic interrupted = diagnostics.stream()
                .filter(item -> "<owner-drain>".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);

            assertEquals(closed.getState(), "CLOSED");
            assertEquals(quarantined.getState(), "QUARANTINED");
            assertEquals(quarantined.getActiveLeaseCount(), 1);
            assertEquals(interrupted.getState(), "DRAIN_INTERRUPTED");
            assertNotNull(interrupted.getDrainFailureType());
            assertEquals(interrupted.getCloseFailureType(), null);
        } finally {
            service.shutdown();
            ExecutionResourceAccess.Lease lease = listener.retainedLease.get();
            if (lease != null) {
                lease.close();
            }
        }
    }

    private static final class InterruptingDrainListener {
        private final AtomicReference<ExecutionResourceAccess.Lease> retainedLease =
            new AtomicReference<>();

        @com.google.common.eventbus.Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            ExecutionResourceAccess access = event.getSession().getContext().getResourceAccess();
            access.registerSessionResource("test/interrupt-cleanup", null, null);
            ExecutionResourceAccess.ResourceHandle leased =
                access.registerSessionResource("test/leased-resource", null, null);
            retainedLease.set(leased.acquire());
        }
    }
}
