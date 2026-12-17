/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.service;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.google.common.eventbus.EventBus;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.ioc.RuntimeRegistrationCoordinator;
import org.webharvest.ioc.ScrapingInterceptor.ScrapingAwareHelper;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.session.ResourceDrainTrackedSession;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.session.SessionResourceDiagnostic;
import org.webharvest.runtime.session.events.SessionStartedEvent;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Verifies partial resource-drain evidence through the embedding-host session API. */
public class WebHarvestServiceDrainDiagnosticsTest {

    @Test
    public void hostCanQueryPartialResourceReportsAfterDrainBudgetExpires() throws Exception {
        EventBus eventBus = new EventBus();
        DrainBudgetListener listener = new DrainBudgetListener();
        eventBus.register(listener);

        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(5000), "Worker invocation should exit");
            assertTrue(tracked.awaitResourceDrainCompletion(10000),
                "The drain wait should complete after resource-drain diagnostics are published");

            // Shutdown must still complete after the detached resource-drain continuation.
            service.shutdown();

            List<SessionResourceDiagnostic> diagnostics = tracked.getResourceDiagnostics();
            SessionResourceDiagnostic closed = diagnostics.stream()
                .filter(item -> "test/interrupt-cleanup".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);
            SessionResourceDiagnostic quarantined = diagnostics.stream()
                .filter(item -> "test/leased-resource".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertEquals(closed.getState(), "CLOSED");
            assertEquals(quarantined.getState(), "QUARANTINED");
            assertEquals(quarantined.getActiveLeaseCount(), 1);
            assertEquals(quarantined.getOutstandingLeases().size(), 1,
                "The host must receive each unresolved lease, not only an aggregate count");
            SessionResourceDiagnostic.OutstandingLeaseDiagnostic outstanding =
                quarantined.getOutstandingLeases().get(0);
            assertTrue(outstanding.getLeaseId() > 0);
            assertEquals(outstanding.getOwner(), tracked.getExecutionOwner(),
                "The report must preserve runtime/session/generation ownership identity");
            assertEquals(diagnostics.size(), 2,
                "The host receives one point-in-time report for each registered resource");
        } finally {
            service.shutdown();
            ExecutionResourceAccess.Lease lease = listener.retainedLease.get();
            if (lease != null) {
                lease.close();
            }
        }
    }

    @Test
    public void hostSessionDiagnosticsAdvanceWhenProviderCloseFinishesLate() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        eventBus.register(new Object() {
            @com.google.common.eventbus.Subscribe
            public void onSessionStarted(SessionStartedEvent event) {
                event.getSession().getContext().getResourceAccess().registerSessionResource(
                    "test/late-provider-close", null, () -> {
                        closeStarted.countDown();
                        releaseClose.await();
                    });
            }
        });

        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(closeStarted.await(5, java.util.concurrent.TimeUnit.SECONDS),
                "Provider close should be dispatched");
            assertTrue(tracked.awaitResourceDrainCompletion(10000),
                "The initial bounded drain should publish its pending state");

            SessionResourceDiagnostic pending = tracked.getResourceDiagnostics().stream()
                .filter(item -> "test/late-provider-close".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertEquals(pending.getState(), "DRAINING",
                "The first host snapshot must not claim a still-running provider close is complete");
            RuntimeTerminationReport pendingReport = service.getTerminationReport();
            RuntimeTerminationReport.SessionSnapshot pendingSession = pendingReport.getSessions().stream()
                .filter(item -> session.getSessionId().equals(item.getSessionId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertEquals(pendingSession.getResourceDiagnostics().get(0).getState(), "DRAINING",
                "The unified report must preserve the pending provider-close state");

            releaseClose.countDown();
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            SessionResourceDiagnostic latest = pending;
            while (!"CLOSED".equals(latest.getState()) && System.nanoTime() < deadline) {
                latest = tracked.getResourceDiagnostics().stream()
                    .filter(item -> "test/late-provider-close".equals(item.getResourceId()))
                    .findFirst().orElse(latest);
                Thread.yield();
            }
            assertEquals(latest.getState(), "CLOSED",
                "The host-visible session snapshot must advance after late provider completion");
            RuntimeTerminationReport closedReport = service.getTerminationReport();
            RuntimeTerminationReport.SessionSnapshot closedSession = closedReport.getSessions().stream()
                .filter(item -> session.getSessionId().equals(item.getSessionId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertEquals(closedSession.getResourceDiagnostics().get(0).getState(), "CLOSED",
                "A fresh unified report must observe the late close completion");
            service.shutdown();
        } finally {
            releaseClose.countDown();
            service.shutdown();
        }
    }

    @Test
    public void terminationReportAggregatesSessionAndRuntimeRetirementScopes() throws Exception {
        EventBus eventBus = new EventBus();
        ExecutorService workers = Executors.newSingleThreadExecutor();
        SessionRegistryImpl sessionRegistry = new SessionRegistryImpl();
        ScraperSession legacySession = mock(ScraperSession.class);
        when(legacySession.getSessionId()).thenReturn("legacy-session");
        when(legacySession.getStatus()).thenReturn(SessionStatus.COMPLETED);
        sessionRegistry.register(legacySession);
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, sessionRegistry, org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(5000), "Worker invocation should exit");
            assertTrue(tracked.awaitResourceDrainCompletion(5000), "Session resource drain should finish");

            service.shutdown();
            RuntimeTerminationReport report = service.getTerminationReport();

            assertTrue(report.isShutdownRequested());
            assertEquals(report.getPendingSubmissionCount(), 0);
            assertEquals(report.getActiveTaskCount(), 0);
            assertTrue(report.isExecutorTerminated());
            assertEquals(report.getRegisteredSessionCount(), 2);
            assertTrue(report.isExecutionAdmissionClosed());
            assertEquals(report.getRetainedExecutionResourceCount(), 0);
            assertFalse(report.isExecutionRetirementPending());
            assertTrue(report.isExecutionResourcesRetired());
            assertFalse(report.isExecutionRetirementFailed());
            assertTrue(report.isRuntimeRegistrationCloseRequested());
            assertEquals(report.getRemainingRuntimeSubscriberRegistrations(), 0);
            assertEquals(report.getRemainingScrapingAwareRegistrations(), 0);
            assertTrue(report.isRuntimeResourceRetirementComplete());
            assertTrue(report.isComplete());
            assertTrue(report.isSuccessful());
            assertEquals(report.getSessions().size(), 2);

            RuntimeTerminationReport.SessionSnapshot legacyReport = report.getSessions().stream()
                .filter(item -> "legacy-session".equals(item.getSessionId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertFalse(legacyReport.isExecutionTracked());
            assertFalse(legacyReport.isWorkerExited());
            assertFalse(legacyReport.isResourceDrainTracked());
            assertFalse(legacyReport.isResourceDrainComplete());
            assertTrue(legacyReport.getResourceDiagnostics().isEmpty());

            RuntimeTerminationReport.SessionSnapshot sessionReport = report.getSessions().stream()
                .filter(item -> session.getSessionId().equals(item.getSessionId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertEquals(sessionReport.getSessionId(), session.getSessionId());
            assertEquals(sessionReport.getStatus(), session.getStatus().name());
            assertTrue(sessionReport.isExecutionTracked());
            assertTrue(sessionReport.isWorkerExited());
            assertTrue(sessionReport.isResourceDrainTracked());
            assertTrue(sessionReport.isResourceDrainComplete());
        } finally {
            service.shutdown();
        }
    }

    @Test
    public void terminationReportWaitsForServiceOwnedExecutorsToExit() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch schedulerCallbackStarted = new CountDownLatch(2);
        CountDownLatch releaseSchedulerCallback = new CountDownLatch(1);
        AtomicReference<WebHarvestServiceImpl> serviceReference = new AtomicReference<>();
        eventBus.register(new Object() {
            @com.google.common.eventbus.Subscribe
            public void onSessionStarted(SessionStartedEvent event) {
                try {
                    java.lang.reflect.Field field =
                        WebHarvestServiceImpl.class.getDeclaredField("timeoutScheduler");
                    field.setAccessible(true);
                    ScheduledExecutorService scheduler =
                        (ScheduledExecutorService) field.get(serviceReference.get());
                    java.lang.reflect.Field abortField =
                        WebHarvestServiceImpl.class.getDeclaredField("resourceAbortExecutor");
                    abortField.setAccessible(true);
                    ExecutorService abortExecutor = (ExecutorService) abortField.get(serviceReference.get());
                    Runnable blockedCallback = () -> {
                        schedulerCallbackStarted.countDown();
                        boolean interrupted = false;
                        while (true) {
                            try {
                                releaseSchedulerCallback.await();
                                break;
                            } catch (InterruptedException ignored) {
                                interrupted = true;
                            }
                        }
                        if (interrupted) {
                            Thread.currentThread().interrupt();
                        }
                    };
                    scheduler.execute(blockedCallback);
                    abortExecutor.execute(blockedCallback);
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Unable to hold the service timeout scheduler", failure);
                }
            }
        });

        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service =
            new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        serviceReference.set(service);
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(schedulerCallbackStarted.await(5, TimeUnit.SECONDS),
                "The controlled scheduler callback should start");
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(5000), "Worker invocation should exit");
            assertTrue(tracked.awaitResourceDrainCompletion(5000), "Session resource drain should finish");

            service.shutdownNow();
            RuntimeTerminationReport pending = service.getTerminationReport();
            assertTrue(pending.isExecutorTerminated());
            assertFalse(pending.isResourceAbortExecutorTerminated(),
                "The service-owned abort dispatcher must remain observable while its callback is still active");
            assertFalse(pending.isTimeoutSchedulerTerminated(),
                "The service-owned scheduler must remain observable while its callback is still running");
            assertFalse(pending.isComplete(),
                "The unified report must not claim completion while service-owned executor callbacks remain active");

            releaseSchedulerCallback.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            RuntimeTerminationReport latest = pending;
            while (!latest.isComplete() && System.nanoTime() < deadline) {
                latest = service.getTerminationReport();
                Thread.yield();
            }
            assertTrue(latest.isTimeoutSchedulerTerminated(),
                "The scheduler should eventually terminate after its active callback exits");
            assertTrue(latest.isResourceAbortExecutorTerminated(),
                "The abort dispatcher should eventually terminate after its active callback exits");
            assertTrue(latest.isComplete(),
                "A fresh report should become complete after every required executor has terminated");
        } finally {
            releaseSchedulerCallback.countDown();
            service.shutdownNow();
        }
    }

    @Test
    public void terminationReportSeparatesRuntimeCloseFailureFromCompletion() throws Exception {
        EventBus eventBus = new EventBus();
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        runtimeResources.register("test/runtime-close-failure", () -> {
            throw new IllegalStateException("injected runtime close failure");
        });
        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), runtimeResources);
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertTrue(tracked.awaitResourceDrainCompletion(5000));

            try {
                service.shutdown();
                throw new AssertionError("Runtime provider close failure must remain visible to the shutdown caller");
            } catch (RuntimeException expected) {
                // The report below preserves the terminal failure without the raw exception message.
            }

            RuntimeTerminationReport report = service.getTerminationReport();
            assertTrue(report.isComplete(),
                "All shutdown stages reached terminal outcomes even though one close failed");
            assertFalse(report.isSuccessful());
            assertTrue(report.isRuntimeResourceRetirementComplete());
            assertEquals(report.getRuntimeResourceFailures().size(), 1);
            assertEquals(report.getRuntimeResourceFailures().get(0).getFailureType(),
                IllegalStateException.class.getName());
            assertTrue(report.isExecutorTerminated());
        } finally {
            try {
                service.shutdown();
            } catch (RuntimeException expected) {
                // Preserve the original terminal outcome during cleanup.
            }
        }
    }

    @Test
    public void hostCanQueryProviderCloseFailureInResourceReport() throws Exception {
        EventBus eventBus = new EventBus();
        eventBus.register(new Object() {
            @com.google.common.eventbus.Subscribe
            public void onSessionStarted(SessionStartedEvent event) {
                event.getSession().getContext().getResourceAccess().registerSessionResource(
                    "test/failed-close", null, () -> {
                        throw new IllegalStateException("injected provider close failure");
                    });
            }
        });

        CountDownLatch runtimeResourceClosed = new CountDownLatch(1);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        runtimeResources.register("test/runtime-resource", runtimeResourceClosed::countDown);
        ExecutorService workers = Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(workers, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), runtimeResources);
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, null);
            ResourceDrainTrackedSession tracked = (ResourceDrainTrackedSession) session;
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(5000), "Worker invocation should exit");
            assertTrue(tracked.awaitResourceDrainCompletion(5000),
                "The resource report should publish after the failed close attempt");

            SessionResourceDiagnostic diagnostic = tracked.getResourceDiagnostics().stream()
                .filter(item -> "test/failed-close".equals(item.getResourceId()))
                .findFirst().orElseThrow(AssertionError::new);
            assertEquals(diagnostic.getState(), "CLOSE_FAILED");
            assertEquals(diagnostic.getCloseFailureType(), IllegalStateException.class.getName());
            assertEquals(diagnostic.getActiveLeaseCount(), 0);

            // A terminal resource-close failure is reported; it must not make
            // runtime shutdown wait forever or claim that the resource closed.
            service.shutdown();
            assertFalse(runtimeResources.isClosed(),
                "Runtime resources must remain retained while an execution resource close has failed");
            assertEquals(runtimeResourceClosed.getCount(), 1L,
                "A session close failure must not close a runtime-scoped dependency");
            RuntimeTerminationReport report = service.getTerminationReport();
            assertTrue(report.isExecutionRetirementFailed());
            assertFalse(report.isExecutionResourcesRetired());
            assertTrue(report.getRetainedExecutionResourceCount() > 0);
            assertFalse(report.isRuntimeResourceRetirementComplete());
            assertFalse(report.isComplete());
            assertFalse(report.isSuccessful());
        } finally {
            service.shutdown();
        }
    }

    private static final class DrainBudgetListener {
        private final AtomicReference<ExecutionResourceAccess.Lease> retainedLease =
            new AtomicReference<>();

        @com.google.common.eventbus.Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            ExecutionResourceAccess access = event.getSession().getContext().getResourceAccess();
            access.registerSessionResource("test/interrupt-cleanup", null, () -> { });
            ExecutionResourceAccess.ResourceHandle leased =
                access.registerSessionResource("test/leased-resource", null, null);
            retainedLease.set(leased.acquire());
        }
    }
}
