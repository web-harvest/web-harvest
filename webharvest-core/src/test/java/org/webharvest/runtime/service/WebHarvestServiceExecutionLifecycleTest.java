/*
 Copyright (c) 2006-2025 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.runtime.service;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.EventBus;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.common.eventbus.Subscribe;
import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.session.ExecutionControl;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionState;
import org.webharvest.runtime.session.ExecutionTrackedSession;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionRegistry;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.SessionResourceDiagnostic;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.session.TerminationDisposition;
import org.webharvest.runtime.session.events.SessionCreatedEvent;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.runtime.session.events.SessionCancelledEvent;
import org.webharvest.runtime.session.events.SessionFailedEvent;
import org.webharvest.runtime.session.events.SessionStartedEvent;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.ReflectivePluginConstructionPort;
import org.webharvest.plugin.services.HttpService;
import org.webharvest.ioc.RuntimeRegistrationCoordinator;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.ioc.ScrapingInterceptor.ScrapingAwareHelper;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.*;

/** Deterministic tests for service task ownership, deadlines and shutdown. */
public class WebHarvestServiceExecutionLifecycleTest {

    @Test(groups = {"unit", "service"}, expectedExceptions = IllegalArgumentException.class)
    public void testServiceRejectsNullExecutor() {
        new WebHarvestServiceImpl(null, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
    }

    @Test(groups = {"unit", "service"}, expectedExceptions = IllegalArgumentException.class)
    public void testServiceRejectsNullRegistry() {
        new WebHarvestServiceImpl(new InlineExecutorService(), null, org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
    }

    @Test(groups = {"unit", "service"}, expectedExceptions = IllegalArgumentException.class)
    public void testServiceRejectsNullRegistrationLifecycle() {
        new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), null, null);
    }

    @Test(groups = {"unit", "service"})
    public void concurrentSessionsShareServiceCoreRuntimeUntilBothWorkersQuiesce() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch releaseSecond = new CountDownLatch(1);
        AtomicInteger startIndex = new AtomicInteger();
        AtomicReference<ScraperSession> firstSession = new AtomicReference<>();
        AtomicReference<ScraperSession> secondSession = new AtomicReference<>();
        AtomicReference<ScraperContext> firstContext = new AtomicReference<>();
        AtomicReference<ScraperContext> secondContext = new AtomicReference<>();
        AtomicReference<Throwable> listenerFailure = new AtomicReference<>();
        eventBus.register(new Object() {
            @Subscribe
            @AllowConcurrentEvents
            public void onStarted(SessionStartedEvent event) {
                int index = startIndex.getAndIncrement();
                if (index == 0) {
                    firstSession.set(event.getSession());
                    firstContext.set((ScraperContext) event.getSession().getContext());
                } else {
                    secondSession.set(event.getSession());
                    secondContext.set((ScraperContext) event.getSession().getContext());
                }
                bothStarted.countDown();
                try {
                    (index == 0 ? releaseFirst : releaseSecond).await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    listenerFailure.compareAndSet(null, interrupted);
                }
            }
        });

        RuntimeResourceManager resources = new RuntimeResourceManager();
        PluginConstructionPort constructionPort =
            pluginClass -> new ReflectivePluginConstructionPort().create(pluginClass);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newFixedThreadPool(2), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), resources, constructionPort);

        CoreRuntime sharedRuntime = null;
        try {
            service.executeAsync(Mockito.mock(Config.class), null, null);
            service.executeAsync(Mockito.mock(Config.class), null, null);

            assertTrue(bothStarted.await(5, TimeUnit.SECONDS),
                "Both accepted sessions must reach the controlled concurrent execution point");
            assertNull(listenerFailure.get(), "Session-start listener must not fail");

            Field runtimeField = WebHarvestServiceImpl.class.getDeclaredField("coreRuntime");
            runtimeField.setAccessible(true);
            sharedRuntime = (CoreRuntime) runtimeField.get(service);
            assertNotNull(sharedRuntime, "Modern composition must create one service CoreRuntime");
            assertEquals(sharedRuntime.getRuntimeId(),
                ((ExecutionTrackedSession) firstSession.get()).getExecutionOwner().getRuntimeId());
            assertEquals(sharedRuntime.getRuntimeId(),
                ((ExecutionTrackedSession) secondSession.get()).getExecutionOwner().getRuntimeId());
            assertSame(sharedRuntime.getDispatchGeneration(),
                sharedRuntime.getPluginFactory().getGeneration(),
                "The shared factory must retain the runtime's pinned dispatch generation");
            assertNotSame(firstContext.get(), secondContext.get(),
                "Concurrent sessions must retain separate confined contexts");
            assertNotSame(firstContext.get().getResourceAccess(), secondContext.get().getResourceAccess(),
                "Concurrent sessions must retain separate execution resource access");
            assertNotSame(((ExecutionTrackedSession) firstSession.get()).getExecutionOwner(),
                ((ExecutionTrackedSession) secondSession.get()).getExecutionOwner(),
                "Concurrent sessions must retain separate execution owners");
            assertTrue(sharedRuntime.isOpen());

            releaseFirst.countDown();
            assertTrue(firstSession.get().awaitCompletion(5000),
                "The first session should finish while the second remains blocked");
            assertTrue(((ExecutionTrackedSession) firstSession.get())
                .awaitExecutionCompletion(5000));
            assertEquals(
                firstContext.get().getPluginFactory().getGeneration(),
                sharedRuntime.getPluginFactory().getGeneration(),
                "The first session factory must be pinned to the service dispatch generation");
            assertFalse(secondSession.get().awaitCompletion(100),
                "The second session must still be active");
            assertTrue(sharedRuntime.isOpen(),
                "One session's completion must not retire the service CoreRuntime");
            Field closeStartedField = WebHarvestServiceImpl.class.getDeclaredField("coreRuntimeCloseStarted");
            closeStartedField.setAccessible(true);
            AtomicBoolean closeStarted = (AtomicBoolean) closeStartedField.get(service);
            assertFalse(closeStarted.get(),
                "The shared runtime must remain unclosed while an accepted session is active");

            releaseSecond.countDown();
            assertTrue(secondSession.get().awaitCompletion(5000));
            assertTrue(((ExecutionTrackedSession) secondSession.get())
                .awaitExecutionCompletion(5000));
            assertEquals(
                secondContext.get().getPluginFactory().getGeneration(),
                sharedRuntime.getPluginFactory().getGeneration(),
                "The second session factory must be pinned to the service dispatch generation");
            service.shutdown();

            assertFalse(sharedRuntime.isOpen(),
                "Service shutdown must close the shared CoreRuntime after both workers quiesce");
            assertTrue(closeStarted.get(),
                "The service retirement path must claim exactly one CoreRuntime close");
            assertTrue(resources.isClosed(),
                "The service remains responsible for retiring its supplied resource manager");
        } finally {
            releaseFirst.countDown();
            releaseSecond.countDown();
            if (!service.isShutdown()) {
                service.shutdownNow();
            }
        }
    }


    @Test(groups = {"unit", "service"})
    public void gracefulShutdownKeepsSharedCoreRuntimeOpenUntilAcceptedWorkerAndLeaseQuiesce()
            throws Exception {
        EventBus eventBus = new EventBus();
        HeldSessionResourceListener listener = new HeldSessionResourceListener(1);
        eventBus.register(listener);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicInteger runtimeResourceCloseCount = new AtomicInteger();
        runtimeResources.register("test/shared-runtime-resource", runtimeResourceCloseCount::incrementAndGet);
        CountDownLatch executorShutdown = new CountDownLatch(1);
        ExecutorService executor = new DelegatingExecutorService(Executors.newSingleThreadExecutor()) {
            @Override
            public void shutdown() {
                executorShutdown.countDown();
                super.shutdown();
            }
        };
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), runtimeResources, pluginClass -> new ReflectivePluginConstructionPort().create(pluginClass));
        ExecutorService shutdownCaller = Executors.newSingleThreadExecutor();

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS),
                "The accepted session must hold its execution-resource lease before shutdown");

            Field runtimeField = WebHarvestServiceImpl.class.getDeclaredField("coreRuntime");
            runtimeField.setAccessible(true);
            CoreRuntime sharedRuntime = (CoreRuntime) runtimeField.get(service);
            assertNotNull(sharedRuntime);
            Field closeStartedField =
                WebHarvestServiceImpl.class.getDeclaredField("coreRuntimeCloseStarted");
            closeStartedField.setAccessible(true);
            AtomicBoolean closeStarted = (AtomicBoolean) closeStartedField.get(service);

            Future<?> shutdown = shutdownCaller.submit(() -> {
                try {
                    service.shutdown();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Graceful shutdown was interrupted", interrupted);
                }
            });
            assertTrue(executorShutdown.await(5, TimeUnit.SECONDS),
                "Graceful shutdown must close admission and signal the executor");
            assertTrue(service.isShutdown());
            assertTrue(sharedRuntime.isOpen(),
                "CoreRuntime must remain open while the accepted worker and its lease are held");
            assertFalse(closeStarted.get(),
                "The CoreRuntime close-once gate must remain unclaimed before worker quiescence");
            assertFalse(runtimeResources.isClosed());
            assertEquals(runtimeResourceCloseCount.get(), 0);

            listener.releaseFirst.countDown();
            assertTrue(session.awaitCompletion(5_000));
            assertTrue(tracked.awaitExecutionCompletion(5_000),
                "The worker must exit and release its execution-resource lease");
            shutdown.get(10, TimeUnit.SECONDS);

            assertFalse(sharedRuntime.isOpen(),
                "CoreRuntime must close after the accepted worker and lease quiesce");
            assertTrue(closeStarted.get(),
                "The service must claim the CoreRuntime close gate during final retirement");
            assertTrue(runtimeResources.isClosed());
            assertEquals(runtimeResourceCloseCount.get(), 1,
                "The service-owned runtime resource must close exactly once");
            assertEquals(listener.closeCount.get(), 1,
                "The session resource must close exactly once after its lease is released");
        } finally {
            listener.releaseFirst.countDown();
            shutdownCaller.shutdownNow();
            if (!service.isShutdown()) {
                service.shutdownNow();
            }
        }
    }

    @Test(groups = {"unit", "service"})
    public void cancellingOneSessionDoesNotRetireSharedCoreRuntimeWhileAnotherSessionRemainsActive()
            throws Exception {
        EventBus eventBus = new EventBus();
        HeldSessionResourceListener listener = new HeldSessionResourceListener(
                2, "lifecycle-first-session", "lifecycle-second-session");
        eventBus.register(listener);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicInteger runtimeResourceCloseCount = new AtomicInteger();
        runtimeResources.register("test/shared-runtime-resource", runtimeResourceCloseCount::incrementAndGet);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newFixedThreadPool(2), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), runtimeResources, pluginClass -> new ReflectivePluginConstructionPort().create(pluginClass));

        try {
            ScraperSession first = service.executeAsync(Mockito.mock(Config.class), null,
                    SessionOptions.builder().sessionId("lifecycle-first-session").build());
            ScraperSession second = service.executeAsync(Mockito.mock(Config.class), null,
                    SessionOptions.builder().sessionId("lifecycle-second-session").build());
            ExecutionTrackedSession firstTracked = (ExecutionTrackedSession) first;
            ExecutionTrackedSession secondTracked = (ExecutionTrackedSession) second;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS),
                "Both accepted sessions must hold independent execution-resource leases");

            Field runtimeField = WebHarvestServiceImpl.class.getDeclaredField("coreRuntime");
            runtimeField.setAccessible(true);
            CoreRuntime sharedRuntime = (CoreRuntime) runtimeField.get(service);
            assertNotNull(sharedRuntime);
            Field closeStartedField =
                WebHarvestServiceImpl.class.getDeclaredField("coreRuntimeCloseStarted");
            closeStartedField.setAccessible(true);
            AtomicBoolean closeStarted = (AtomicBoolean) closeStartedField.get(service);

            assertNotSame(first.getContext().getResourceAccess(), second.getContext().getResourceAccess(),
                "Each accepted session must retain its own execution-resource access");
            assertTrue(first.cancel(), "The first accepted session should transition to cancellation");
            assertTrue(listener.firstInterrupted.await(5, TimeUnit.SECONDS),
                "Cancellation must reach the first worker while its resource lease is held");
            assertEquals(first.getStatus(), SessionStatus.CANCELLED);
            assertFalse(firstTracked.awaitExecutionCompletion(0),
                "The cancelled worker remains active until its controlled callback is released");

            listener.releaseFirst.countDown();
            assertTrue(firstTracked.awaitExecutionCompletion(5_000),
                "The cancelled session must quiesce after its callback and lease are released");
            assertTrue(listener.firstClosed.await(5, TimeUnit.SECONDS),
                "The cancelled session resource must finish closing after its lease is released");
            assertEquals(listener.closeCount.get(), 1,
                "The cancelled session's resource must retire after its lease is released");
            assertFalse(secondTracked.awaitExecutionCompletion(0),
                "The second accepted session must remain active after the first is cancelled");
            assertTrue(sharedRuntime.isOpen(),
                "Cancelling one session must not retire the CoreRuntime used by another accepted session");
            assertFalse(closeStarted.get(),
                "The shared CoreRuntime close-once gate must remain unclaimed while the second session is active");
            assertFalse(runtimeResources.isClosed());
            assertEquals(runtimeResourceCloseCount.get(), 0);

            listener.releaseSecond.countDown();
            assertTrue(second.awaitCompletion(5_000));
            assertTrue(secondTracked.awaitExecutionCompletion(5_000));
            service.shutdown();

            assertFalse(sharedRuntime.isOpen(),
                "The shared CoreRuntime must retire after all accepted sessions have quiesced");
            assertTrue(closeStarted.get());
            assertTrue(runtimeResources.isClosed());
            assertEquals(runtimeResourceCloseCount.get(), 1,
                "The shared runtime resource must close exactly once after final session retirement");
            assertTrue(listener.secondClosed.await(5, TimeUnit.SECONDS),
                "The surviving session resource must finish closing after its lease is released");
            assertEquals(listener.closeCount.get(), 2,
                "Both session resources must close exactly once after their respective leases are released");
        } finally {
            listener.releaseFirst.countDown();
            listener.releaseSecond.countDown();
            if (!service.isShutdown()) {
                service.shutdownNow();
            }
        }
    }

    @Test(groups = {"unit", "service"})
    public void everyServiceCompositionCreatesOneCoreRuntime() throws Exception {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            new InlineExecutorService(), new SessionRegistryImpl(),
            org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        try {
            Field runtimeField = WebHarvestServiceImpl.class.getDeclaredField("coreRuntime");
            runtimeField.setAccessible(true);
            assertNotNull(runtimeField.get(service),
                "Every service composition must create one service-lifetime CoreRuntime");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void guiceRuntimeClosesSharedHttpClientAfterSessionRuntimeShutdown() throws Exception {
        Injector injector = Guice.createInjector(new ScraperModule(System.getProperty("user.dir")));
        RuntimeResourceManager resources = injector.getInstance(RuntimeResourceManager.class);
        injector.getInstance(HttpService.class);
        assertEquals(resources.getRegisteredCount(), 1,
            "The Guice-managed shared HTTP client must register as a runtime resource");

        WebHarvestService service = injector.getInstance(WebHarvestService.class);
        service.shutdown();

        assertTrue(resources.isClosed(), "Service shutdown must retire runtime-owned resources");
        assertEquals(resources.getRegisteredCount(), 0);
    }

    @Test(groups = {"unit", "service"})
    public void shutdownNowBoundsRuntimeResourceWaitAndExposesEventualRetirementOutcome() throws Exception {
        EventBus eventBus = new EventBus();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper());
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        runtimeResources.register("blocking-runtime-resource", () -> {
            closeStarted.countDown();
            releaseClose.await();
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);
        ExecutorService shutdownCaller = Executors.newSingleThreadExecutor();

        try {
            Future<?> shutdown = shutdownCaller.submit(service::shutdownNow);
            shutdown.get(3, TimeUnit.SECONDS);

            assertTrue(service.isShutdown(), "Shutdown must close admission");
            assertTrue(closeStarted.await(2, TimeUnit.SECONDS),
                "Runtime retirement must be dispatched independently of the bounded caller wait");
            RuntimeResourceManager.CloseResult pending =
                ((RuntimeResourceRetirementTracked) service).getRuntimeResourceRetirementResult();
            assertFalse(pending.isComplete(),
                "A blocked provider close must not be reported as completed retirement");
            assertEquals(runtimeResources.getRegisteredCount(), 0);

            releaseClose.countDown();
            RuntimeResourceManager.CloseResult completed = runtimeResources.close(Duration.ofSeconds(2));
            assertTrue(completed.isComplete());
            assertTrue(((RuntimeResourceRetirementTracked) service)
                .getRuntimeResourceRetirementResult().isComplete(),
                "The host must be able to observe eventual runtime-resource retirement");
        } finally {
            releaseClose.countDown();
            shutdownCaller.shutdownNow();
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void shutdownNowBoundsBlockedRegistrationRetirementAndDefersRuntimeResourceClose()
            throws Exception {
        final CountDownLatch unregisterStarted = new CountDownLatch(1);
        final CountDownLatch releaseUnregister = new CountDownLatch(1);
        final AtomicBoolean runtimeResourceClosed = new AtomicBoolean();
        final Object subscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                // No-op; the subscriber exists only to exercise runtime retirement.
            }
        };
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object object) {
                if (object == subscriber) {
                    unregisterStarted.countDown();
                    try {
                        releaseUnregister.await();
                    } catch (InterruptedException interruption) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Blocked unregister was interrupted", interruption);
                    }
                }
                super.unregister(object);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper());
        coordinator.registerSubscriber(subscriber);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        runtimeResources.register("registration-dependent-resource",
            () -> runtimeResourceClosed.set(true));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);

        try {
            long started = System.nanoTime();
            service.shutdownNow();
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

            assertTrue(unregisterStarted.await(2, TimeUnit.SECONDS),
                "Runtime registration retirement must start independently");
            assertTrue(elapsedMillis < 3000,
                "shutdownNow must honor its one-second caller deadline when unregister blocks");
            assertFalse(runtimeResourceClosed.get(),
                "Runtime dependencies must remain open while their registrations are still active");
            assertFalse(runtimeResources.isClosed(),
                "The resource manager must not begin retirement before registration retirement completes");

            releaseUnregister.countDown();
            long completionDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((!runtimeResources.isClosed() || !runtimeResourceClosed.get()
                    || coordinator.getSubscriberRegistrationCount() != 0)
                    && System.nanoTime() < completionDeadline) {
                Thread.yield();
            }
            assertTrue(runtimeResources.isClosed(),
                "Deferred retirement must close runtime resources after unregister completes");
            assertTrue(runtimeResourceClosed.get());
            assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
        } finally {
            releaseUnregister.countDown();
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void runtimeRetirementRetainsDependenciesAfterFatalRegistrationFailureAndRetries()
            throws Exception {
        final AssertionError registrationFailure =
            new AssertionError("fatal registration retirement failure");
        final AtomicBoolean failFirstUnregister = new AtomicBoolean(true);
        final AtomicInteger deliveries = new AtomicInteger();
        final Object subscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                deliveries.incrementAndGet();
            }
        };
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object object) {
                if (object == subscriber && failFirstUnregister.compareAndSet(true, false)) {
                    throw registrationFailure;
                }
                super.unregister(object);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper());
        coordinator.registerSubscriber(subscriber);

        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicBoolean runtimeResourceClosed = new AtomicBoolean();
        runtimeResources.register("registration-dependent-resource",
            () -> runtimeResourceClosed.set(true));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);

        try {
            service.shutdown();
            fail("Fatal registration retirement failure must remain observable");
        } catch (AssertionError actual) {
            assertSame(actual, registrationFailure);
            assertEquals(actual.getSuppressed().length, 0,
                "A resource close must not be attempted while its subscriber remains registered");
        }

        assertFalse(runtimeResourceClosed.get(),
            "Runtime dependencies must remain open while the failed subscriber is still active");
        assertFalse(runtimeResources.isClosed());
        assertEquals(runtimeResources.getRegisteredCount(), 1);
        assertEquals(coordinator.getSubscriberRegistrationCount(), 1);
        eventBus.post("subscriber-still-active");
        assertEquals(deliveries.get(), 1);

        service.shutdown();

        assertTrue(runtimeResourceClosed.get(),
            "A later successful registration retirement must allow dependent resources to close");
        assertTrue(runtimeResources.isClosed());
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
        eventBus.post("subscriber-retired");
        assertEquals(deliveries.get(), 1);
    }

    @Test(groups = {"unit", "service"})
    public void runtimeRetirementDoesNotAttemptFatalResourceCloseUntilRegistrationRetires()
            throws Exception {
        final RuntimeException registrationFailure =
            new RuntimeException("registration retirement failure");
        final AssertionError resourceFailure =
            new AssertionError("fatal resource retirement failure");
        final AtomicBoolean failFirstUnregister = new AtomicBoolean(true);
        final Object subscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                // No-op; the subscriber exists only to exercise registration retirement.
            }
        };
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object object) {
                if (object == subscriber && failFirstUnregister.compareAndSet(true, false)) {
                    throw registrationFailure;
                }
                super.unregister(object);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper());
        coordinator.registerSubscriber(subscriber);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicBoolean resourceCloseAttempted = new AtomicBoolean();
        runtimeResources.register("fatal-runtime-resource", () -> {
            resourceCloseAttempted.set(true);
            throw resourceFailure;
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);

        try {
            service.shutdown();
            fail("The registration retirement failure must remain observable");
        } catch (IllegalStateException actual) {
            assertSame(actual.getCause(), registrationFailure);
        }

        assertFalse(resourceCloseAttempted.get(),
            "A fatal resource close must not run while a subscriber can still use the resource");
        assertFalse(runtimeResources.isClosed());
        assertEquals(coordinator.getSubscriberRegistrationCount(), 1);

        try {
            service.shutdown();
            fail("The resource close failure must be observable after registration retirement succeeds");
        } catch (AssertionError actual) {
            assertSame(actual, resourceFailure);
        }

        assertTrue(resourceCloseAttempted.get());
        assertTrue(runtimeResources.isClosed());
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
    }

    @Test(groups = {"unit", "service"})
    public void runtimeRetirementKeepsSubscriberAndDependenciesAliveAfterOrdinaryUnregisterFailure()
            throws Exception {
        final RuntimeException registrationFailure =
            new RuntimeException("temporary registration retirement failure");
        final AtomicBoolean failFirstUnregister = new AtomicBoolean(true);
        final AtomicInteger deliveries = new AtomicInteger();
        final Object subscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                deliveries.incrementAndGet();
            }
        };
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object object) {
                if (object == subscriber && failFirstUnregister.compareAndSet(true, false)) {
                    throw registrationFailure;
                }
                super.unregister(object);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper());
        coordinator.registerSubscriber(subscriber);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicBoolean resourceClosed = new AtomicBoolean();
        runtimeResources.register("runtime-resource", () -> resourceClosed.set(true));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);

        try {
            service.shutdown();
            fail("An ordinary registration retirement failure must remain observable");
        } catch (IllegalStateException actual) {
            assertSame(actual.getCause(), registrationFailure);
        }

        assertFalse(resourceClosed.get(),
            "Runtime resources must remain available to a subscriber whose unregister failed");
        assertFalse(runtimeResources.isClosed());
        RuntimeTerminationReport failedReport = service.getTerminationReport();
        assertEquals(failedReport.getRuntimeRegistrationFailureType(),
            IllegalStateException.class.getName());
        assertFalse(failedReport.isComplete(),
            "A retained subscriber means runtime termination is not complete");
        assertFalse(failedReport.isSuccessful());
        eventBus.post("still-registered");
        assertEquals(deliveries.get(), 1);

        service.shutdown();

        assertTrue(resourceClosed.get());
        assertTrue(runtimeResources.isClosed());
        RuntimeTerminationReport completedReport = service.getTerminationReport();
        assertNull(completedReport.getRuntimeRegistrationFailureType());
        assertTrue(completedReport.isComplete());
        assertTrue(completedReport.isSuccessful());
        eventBus.post("after-successful-retry");
        assertEquals(deliveries.get(), 1);
    }

    @Test(groups = {"unit", "service"})
    public void externalShutdownDefersRetirementWhileExecutorShutdownSignalIsPending()
            throws Exception {
        EventBus eventBus = new EventBus();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper());
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        CountDownLatch cleanupEntered = new CountDownLatch(1);
        CountDownLatch releaseCleanup = new CountDownLatch(1);
        CountDownLatch executorShutdownEntered = new CountDownLatch(1);
        CountDownLatch releaseExecutorShutdown = new CountDownLatch(1);
        CountDownLatch runtimeResourceClosed = new CountDownLatch(1);
        AtomicInteger runtimeResourceCloseCount = new AtomicInteger();
        AtomicReference<Thread> cleanupThread = new AtomicReference<>();
        runtimeResources.register("external-shutdown-finalization", () -> {
            runtimeResourceCloseCount.incrementAndGet();
            runtimeResourceClosed.countDown();
        });

        ExecutorService executor = new DelegatingExecutorService(
                Executors.newSingleThreadExecutor()) {
            @Override
            public void shutdown() {
                executorShutdownEntered.countDown();
                try {
                    if (!releaseExecutorShutdown.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Controlled executor shutdown was not released");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Controlled executor shutdown was interrupted", interrupted);
                }
                super.shutdown();
            }
        };
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            executor, new SessionRegistryImpl(),
            org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus),
            coordinator, runtimeResources) {
            @Override
            void beforeResourceDrain() {
                cleanupThread.set(Thread.currentThread());
                cleanupEntered.countDown();
                try {
                    if (!releaseCleanup.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Test did not release detached resource cleanup");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Detached resource cleanup was interrupted", interrupted);
                }
            }
        };
        ExecutorService shutdownCaller = Executors.newSingleThreadExecutor();

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            assertTrue(cleanupEntered.await(5, TimeUnit.SECONDS),
                "The worker must exit and reach detached cleanup before external shutdown starts");

            Future<?> shutdown = shutdownCaller.submit(() -> {
                try {
                    service.shutdown();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("External graceful shutdown was interrupted", interrupted);
                }
            });
            assertTrue(executorShutdownEntered.await(5, TimeUnit.SECONDS),
                "The external shutdown caller must block inside the controlled executor signal");
            assertFalse(runtimeResources.isClosed(),
                "Runtime retirement must not begin while executor shutdown is still in progress");

            releaseCleanup.countDown();
            assertTrue(session.awaitCompletion(5_000),
                "The accepted session must publish its terminal result");
            assertTrue(((ExecutionTrackedSession) session).awaitExecutionCompletion(5_000),
                "The accepted task must leave termination accounting");
            Thread completedCleanup = cleanupThread.get();
            assertNotNull(completedCleanup,
                "The detached cleanup thread must be captured at the controlled seam");
            completedCleanup.join(TimeUnit.SECONDS.toMillis(5));
            assertFalse(completedCleanup.isAlive(),
                "The detached cleanup must finish its deferred-finalization check before assertions");

            assertFalse(runtimeResources.isClosed(),
                "The quiescent worker must not retire runtime resources while executorShutdownCompleted is nonzero");
            assertEquals(runtimeResourceCloseCount.get(), 0,
                "No runtime resource close may occur before the executor shutdown signal completes");
            assertFalse(coordinator.isCloseRequested(),
                "Runtime registrations must remain active while the executor shutdown signal is pending");

            releaseExecutorShutdown.countDown();
            shutdown.get(10, TimeUnit.SECONDS);

            assertTrue(runtimeResourceClosed.await(5, TimeUnit.SECONDS),
                "External graceful shutdown must retire runtime resources after the executor signal completes");
            assertTrue(coordinator.isCloseRequested(),
                "External shutdown must retire the runtime registration owner");
            assertEquals(coordinator.getSubscriberRegistrationCount(), 0,
                "Runtime retirement must leave no registered subscribers");
            assertTrue(runtimeResources.isClosed(),
                "External shutdown must close runtime-owned resources");
            assertEquals(runtimeResourceCloseCount.get(), 1,
                "The runtime-owned resource must close exactly once");
        } finally {
            releaseCleanup.countDown();
            releaseExecutorShutdown.countDown();
            shutdownCaller.shutdownNow();
            if (!service.isShutdown()) {
                service.shutdownNow();
            }
        }
    }

    @Test(groups = {"unit", "service"})
    public void workerInitiatedShutdownRetiresRuntimeRegistrationsAfterTaskExit() throws Exception {
        EventBus eventBus = new EventBus();
        ScrapingAwareHelper helper = new ScrapingAwareHelper();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, helper);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicBoolean runtimeResourceClosed = new AtomicBoolean();
        runtimeResources.register("worker-owned-resource", () -> runtimeResourceClosed.set(true));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);
        WorkerInitiatedShutdownListener listener = new WorkerInitiatedShutdownListener(service, false);
        coordinator.registerSubscriber(listener);

        try {
            service.executeAsync(Mockito.mock(Config.class), null, null);

            assertTrue(listener.shutdownReturned.await(5, TimeUnit.SECONDS),
                "The session worker must return from its own shutdown request");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while ((!coordinator.isCloseRequested() || !runtimeResources.isClosed()
                    || !runtimeResourceClosed.get()) && System.nanoTime() < deadline) {
                Thread.yield();
            }

            assertNull(listener.shutdownFailure.get(),
                "Worker-initiated graceful shutdown must not fail");
            assertTrue(coordinator.isCloseRequested(),
                "Deferred finalization must close the runtime registration owner after worker exit");
            assertEquals(coordinator.getSubscriberRegistrationCount(), 0,
                "Deferred finalization must unregister the worker's subscriber");
            assertTrue(runtimeResources.isClosed(),
                "Deferred finalization must close runtime-owned resources after worker exit");
            assertTrue(runtimeResourceClosed.get(),
                "Runtime resource close action must run after worker exit");
        } finally {
            if (!coordinator.isCloseRequested()) {
                service.shutdownNow();
            }
        }
    }

    @Test(groups = {"unit", "service"})
    public void workerInitiatedShutdownNowRetiresRuntimeRegistrationsAfterTaskExit() throws Exception {
        EventBus eventBus = new EventBus();
        ScrapingAwareHelper helper = new ScrapingAwareHelper();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, helper);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        AtomicBoolean runtimeResourceClosed = new AtomicBoolean();
        runtimeResources.register("worker-owned-resource", () -> runtimeResourceClosed.set(true));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), coordinator, runtimeResources);
        WorkerInitiatedShutdownListener listener = new WorkerInitiatedShutdownListener(service, true);
        coordinator.registerSubscriber(listener);

        try {
            service.executeAsync(Mockito.mock(Config.class), null, null);

            assertTrue(listener.shutdownReturned.await(5, TimeUnit.SECONDS),
                "The session worker must return from its own forced-shutdown request");
            assertTrue(listener.abortStarted.await(5, TimeUnit.SECONDS),
                "The resource abort callback must be active before runtime retirement");
            assertFalse(coordinator.isCloseRequested(),
                "Runtime registrations must remain while an asynchronous abort callback is active");

            listener.releaseAbort.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while ((!coordinator.isCloseRequested() || !runtimeResources.isClosed()
                    || !runtimeResourceClosed.get()) && System.nanoTime() < deadline) {
                Thread.yield();
            }

            assertTrue(coordinator.isCloseRequested(),
                "Deferred finalization must close the runtime registration owner after abort quiescence");
            assertEquals(listener.resourceCloseCount.get(), 1,
                "Resource close must complete before runtime registration retirement");
            assertEquals(coordinator.getSubscriberRegistrationCount(), 0,
                "Deferred finalization must unregister the worker's subscriber after shutdownNow");
            assertTrue(runtimeResources.isClosed(),
                "Deferred shutdownNow finalization must close runtime-owned resources");
            assertTrue(runtimeResourceClosed.get(),
                "Runtime resource close action must run after abort quiescence");
        } finally {
            listener.releaseAbort.countDown();
            if (!coordinator.isCloseRequested()) {
                service.shutdownNow();
            }
        }
    }

    @Test(groups = {"unit", "service"})
    public void executionContextBindingsAreFrozenBeforeSessionStartedCallbacks() throws Exception {
        EventBus eventBus = new EventBus();
        AtomicInteger rejectedMutations = new AtomicInteger();
        eventBus.register(new Object() {
            @Subscribe
            public void onStarted(SessionStartedEvent event) {
                ScraperContext context = (ScraperContext) event.getSession().getContext();
                assertFrozenMutation(() -> context.setConfig(Mockito.mock(Config.class)), rejectedMutations);
                assertFrozenMutation(() -> context.setEventPort(
                    new org.webharvest.runtime.composition.SynchronousRuntimeEventPort()), rejectedMutations);
                assertFrozenMutation(() -> context.setSession(Mockito.mock(ScraperSession.class)), rejectedMutations);
                ExecutionTrackedSession tracked = (ExecutionTrackedSession) event.getSession();
                assertNotNull(context.getExecutionDeadline(),
                    "Service-managed contexts must publish their execution deadline");
                assertSame(context.getExecutionDeadline().getOwner(), tracked.getExecutionOwner(),
                    "The published deadline must belong to the exact execution generation");
                assertFalse(context.getExecutionDeadline().isBounded(),
                    "Default session options must publish an explicit unbounded deadline");
                assertFrozenMutation(() -> context.setExecutionOwner(tracked.getExecutionOwner()),
                    rejectedMutations);
                assertFrozenMutation(() -> context.setExecutionDeadline(context.getExecutionDeadline()),
                    rejectedMutations);
                assertFrozenMutation(() -> context.setResourceAccess(context.getResourceAccess()),
                    rejectedMutations);
            }
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            service.executeAsync(Mockito.mock(Config.class), null, null);
            assertEquals(rejectedMutations.get(), 6,
                "All service-managed execution bindings, including the deadline, must reject mutation after publication");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void servicePublishesBoundedDeadlineForTimedExecution() throws Exception {
        EventBus eventBus = new EventBus();
        AtomicReference<ExecutionDeadline> publishedDeadline = new AtomicReference<>();
        eventBus.register(new Object() {
            @Subscribe
            public void onStarted(SessionStartedEvent event) {
                publishedDeadline.set(event.getSession().getContext().getExecutionDeadline());
            }
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession executed = service.executeAsync(Mockito.mock(Config.class), null,
                SessionOptions.builder().timeout(Duration.ofSeconds(30)).build());
            assertNotNull(publishedDeadline.get());
            assertTrue(publishedDeadline.get().isBounded());
            assertTrue(publishedDeadline.get().remainingNanos() > 0L);
            assertEquals(publishedDeadline.get().getOwner(),
                ((ExecutionTrackedSession) executed).getExecutionOwner());
        } finally {
            service.shutdown();
        }
    }

    private static void assertFrozenMutation(Runnable mutation, AtomicInteger rejectedMutations) {
        try {
            mutation.run();
            fail("Published execution context must reject binding mutation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("frozen"),
                "Mutation must fail specifically because the context was published");
            rejectedMutations.incrementAndGet();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testServiceAssignsRuntimeScopedMonotonicExecutionOwners() throws InterruptedException {
        WebHarvestServiceImpl firstRuntime = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        WebHarvestServiceImpl secondRuntime = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));

        try {
            ScraperSession first = firstRuntime.executeAsync(Mockito.mock(Config.class), null, null);
            ScraperSession second = firstRuntime.executeAsync(Mockito.mock(Config.class), null, null);
            ScraperSession otherRuntime = secondRuntime.executeAsync(Mockito.mock(Config.class), null, null);

            ExecutionTrackedSession firstTracked = (ExecutionTrackedSession) first;
            ExecutionTrackedSession secondTracked = (ExecutionTrackedSession) second;
            ExecutionTrackedSession otherTracked = (ExecutionTrackedSession) otherRuntime;

            assertEquals(firstTracked.getExecutionOwner().getSessionId(), first.getSessionId());
            assertEquals(secondTracked.getExecutionOwner().getSessionId(), second.getSessionId());
            assertEquals(firstTracked.getExecutionOwner().getRuntimeId(),
                secondTracked.getExecutionOwner().getRuntimeId());
            assertEquals(firstTracked.getExecutionOwner().getExecutionGeneration(), 1L);
            assertEquals(secondTracked.getExecutionOwner().getExecutionGeneration(), 2L);
            assertFalse(firstTracked.getExecutionOwner().getRuntimeId().equals(
                otherTracked.getExecutionOwner().getRuntimeId()),
                "Independent runtime instances must have distinct owner identities");
            assertEquals(otherTracked.getExecutionOwner().getExecutionGeneration(), 1L);
        } finally {
            firstRuntime.shutdown();
            secondRuntime.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void resourceCloseRunsOnBoundedCloseWorkerAfterSessionWorkerInvocationReturns()
            throws Exception {
        EventBus eventBus = new EventBus();
        AtomicReference<Thread> workerThread = new AtomicReference<>();
        AtomicReference<Thread> closeThread = new AtomicReference<>();
        CountDownLatch resourceClosed = new CountDownLatch(1);
        eventBus.register(new Object() {
            @Subscribe
            public void onStarted(SessionStartedEvent event) {
                Thread worker = Thread.currentThread();
                workerThread.set(worker);
                event.getSession().getContext().getResourceAccess().registerSessionResource(
                    "test/worker-exit-before-drain", null, () -> {
                        closeThread.set(Thread.currentThread());
                        resourceClosed.countDown();
                    });
            }
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            service.executeAsync(Mockito.mock(Config.class), null, null);
            assertTrue(resourceClosed.await(5, TimeUnit.SECONDS),
                "Resource drain must complete after the submitted worker invocation returns");
            assertNotNull(workerThread.get());
            assertNotNull(closeThread.get());
            assertTrue(workerThread.get() != closeThread.get(),
                "Resource close must run on the separate cleanup coordinator, not the session worker");
            assertTrue(closeThread.get().getName().startsWith("webharvest-resource-close-"),
                "Provider close must run on the bounded resource-close executor");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void runtimeResourcesStayOpenUntilLateSessionResourceCloseCompletes() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch sessionCloseStarted = new CountDownLatch(1);
        CountDownLatch releaseSessionClose = new CountDownLatch(1);
        CountDownLatch runtimeCloseCompleted = new CountDownLatch(1);
        eventBus.register(new Object() {
            @Subscribe
            public void onStarted(SessionStartedEvent event) {
                event.getSession().getContext().getResourceAccess().registerSessionResource(
                    "test/blocked-session-close", null, () -> {
                        sessionCloseStarted.countDown();
                        releaseSessionClose.await();
                    });
            }
        });

        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        runtimeResources.register("test/runtime-resource", runtimeCloseCompleted::countDown);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), runtimeResources);

        try {
            service.executeAsync(Mockito.mock(Config.class), null, null);
            assertTrue(sessionCloseStarted.await(5, TimeUnit.SECONDS),
                "Session resource close should be in progress before runtime shutdown");

            service.shutdownNow();
            assertFalse(runtimeResources.isClosed(),
                "Runtime resources must remain open while a session close action is still running");
            assertEquals(runtimeCloseCompleted.getCount(), 1L);

            releaseSessionClose.countDown();
            assertTrue(runtimeCloseCompleted.await(5, TimeUnit.SECONDS),
                "Deferred runtime finalization should continue after the session resource retires");
        } finally {
            releaseSessionClose.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void deferredRuntimeRetirementResumesAfterAnUnresolvedLeaseIsReleased() throws Exception {
        EventBus eventBus = new EventBus();
        AtomicReference<ExecutionResourceAccess.Lease> retainedLease = new AtomicReference<>();
        eventBus.register(new Object() {
            @Subscribe
            public void onStarted(SessionStartedEvent event) {
                ExecutionResourceAccess access = event.getSession().getContext().getResourceAccess();
                ExecutionResourceAccess.ResourceHandle resource =
                    access.registerSessionResource("test/late-lease", null, null);
                retainedLease.set(resource.acquire());
            }
        });

        CountDownLatch runtimeClosed = new CountDownLatch(1);
        RuntimeResourceManager runtimeResources = new RuntimeResourceManager();
        runtimeResources.register("test/runtime-resource", runtimeClosed::countDown);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus), new RuntimeRegistrationCoordinator(eventBus, new ScrapingAwareHelper()), runtimeResources);

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(session.awaitCompletion(5000), "Business execution should complete");
            assertTrue(tracked.awaitExecutionCompletion(10000), "The worker invocation should exit");

            service.shutdown();
            assertFalse(runtimeResources.isClosed(),
                "Runtime resources must remain open while the session lease is unresolved");
            assertEquals(runtimeClosed.getCount(), 1L);

            ExecutionResourceAccess.Lease lease = retainedLease.get();
            assertNotNull(lease, "The session must retain its resource lease");
            lease.close();

            assertTrue(runtimeClosed.await(5, TimeUnit.SECONDS),
                "Late lease release must resume deferred runtime retirement");
            assertTrue(runtimeResources.close(Duration.ofSeconds(2)).isComplete(),
                "The runtime close result must be fully published after the close callback returns");
            assertTrue(service.getRuntimeResourceRetirementResult().isComplete(),
                "The host must observe the eventual runtime-resource retirement");
        } finally {
            ExecutionResourceAccess.Lease lease = retainedLease.get();
            if (lease != null) {
                lease.close();
            }
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testCancellationAbortsSessionResourcesBeforeWorkerExit() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingResourceListener listener = new BlockingResourceListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));

            assertTrue(session.cancel());
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED,
                "Cancellation must quarantine resources until the owner exits");
            assertTrue(listener.interrupted.await(5, TimeUnit.SECONDS));
            assertTrue(listener.abortStarted.await(5, TimeUnit.SECONDS),
                "The asynchronous abort callback must start while the worker is still active");
            assertEquals(listener.abortCount.get(), 1);
            assertFalse(tracked.awaitExecutionCompletion(0),
                "The non-cooperative callback must remain active after interruption");
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED,
                "A resource must remain quarantined while its execution owner is still active");

            assertTrue(tracked.awaitExecutionUnresponsive(7000),
                "A non-cooperative worker must transition from GRACE to KILL_UNRESPONSIVE");
            assertEquals(tracked.getExecutionState(), ExecutionState.UNRESPONSIVE);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.KILL_UNRESPONSIVE);
            assertEquals(listener.abortCount.get(), 1,
                "GRACE-to-KILL escalation must not redispatch an already-claimed abort callback");
            assertFalse(tracked.awaitExecutionCompletion(0),
                "KILL_UNRESPONSIVE must not be reported as worker exit");
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED,
                "KILL_UNRESPONSIVE must retain resources until the worker actually exits");

            listener.release.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.WORKER_EXIT_CONFIRMED);
            assertTrue(listener.closed.await(5, TimeUnit.SECONDS),
                "Resource cleanup follows the observed execution-exit signal");
            assertEquals(listener.closeCount.get(), 1);
            // The close callback signals before drainAndClose publishes CLOSED.
            // Wait for the ledger's post-callback state transition rather than
            // racing that final publication.
            long closeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (listener.resource.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                && System.nanoTime() < closeDeadline) {
                Thread.yield();
            }
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        } finally {
            listener.release.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testFatalResourceDrainFailureRemainsObservableThroughSubmittedFuture() throws InterruptedException {
        EventBus eventBus = new EventBus();
        FatalCloseResourceListener listener = new FatalCloseResourceListener();
        eventBus.register(listener);
        CapturingInlineExecutorService executor = new CapturingInlineExecutorService();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;

            assertTrue(tracked.awaitExecutionCompletion(0),
                "Worker exit is published before resource draining");
            assertNotNull(listener.resource, "SessionStarted must register the test resource");
            assertNotNull(executor.submittedFuture, "The executor must retain the submitted Future");

            try {
                executor.submittedFuture.get();
                fail("A fatal resource-close failure must remain attached to the submitted Future");
            } catch (java.util.concurrent.ExecutionException expected) {
                assertSame(expected.getCause(), listener.fatalFailure,
                    "The original fatal cleanup failure must be propagated unchanged");
            }

            assertEquals(session.getStatus(), SessionStatus.COMPLETED,
                "A post-execution cleanup failure must not rewrite the business outcome");
            assertEquals(listener.resource.getCloseFailure(), listener.fatalFailure);
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testRuntimeCloseFailureIsRetainedInDrainReport() throws InterruptedException,
        java.util.concurrent.ExecutionException {
        EventBus eventBus = new EventBus();
        RuntimeCloseFailureListener listener = new RuntimeCloseFailureListener();
        eventBus.register(listener);
        CapturingInlineExecutorService executor = new CapturingInlineExecutorService();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            assertNotNull(executor.submittedFuture);
            assertNull(executor.submittedFuture.get(),
                "A non-fatal close failure is recorded in the drain report, not thrown from the task");
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertNotNull(listener.resource);
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.CLOSE_FAILED);
            assertSame(listener.resource.getCloseFailure(), listener.closeFailure);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertEquals(tracked.getResourceDiagnostics().size(), 1);
            SessionResourceDiagnostic diagnostic = tracked.getResourceDiagnostics().get(0);
            assertEquals(diagnostic.getState(), "CLOSE_FAILED");
            assertEquals(diagnostic.getCloseFailureType(), listener.closeFailure.getClass().getName());
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testAbortFailureIsRetainedEvenWhenResourceCloseSucceeds() throws InterruptedException {
        EventBus eventBus = new EventBus();
        AbortFailureResourceListener listener = new AbortFailureResourceListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));
            assertTrue(session.cancel());
            assertTrue(listener.interrupted.await(5, TimeUnit.SECONDS));
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertNotNull(listener.resource);
            long closeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (listener.resource.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                && System.nanoTime() < closeDeadline) {
                Thread.yield();
            }
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertEquals(listener.closeCount.get(), 1);
            assertTrue(listener.resource.getAbortFailure() instanceof IllegalStateException,
                "Abort failure must remain observable even when the later close succeeds");
            service.shutdown();
            SessionResourceDiagnostic diagnostic =
                tracked.getResourceDiagnostics().stream()
                    .filter(item -> "test/abort-failure".equals(item.getResourceId()))
                    .findFirst().orElseThrow(AssertionError::new);
            assertEquals(diagnostic.getState(), "CLOSED");
            assertEquals(diagnostic.getAbortFailureType(), IllegalStateException.class.getName());
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testInterruptedDrainKeepsLeasedResourceQuarantinedUntilLeaseRelease() throws InterruptedException {
        EventBus eventBus = new EventBus();
        InterruptDuringDrainListener listener = new InterruptDuringDrainListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertNotNull(listener.resource);
            assertNotNull(listener.lease);

            // The worker exit signal precedes the asynchronous cleanup coordinator;
            // allow its bounded five-second drain budget plus scheduling margin.
            long quarantineDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (listener.resource.getState() != ExecutionResourceAccess.ResourceState.QUARANTINED
                && System.nanoTime() < quarantineDeadline) {
                Thread.yield();
            }
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
            assertEquals(listener.resource.getActiveLeaseCount(), 1,
                "Interrupted drain must not close a resource while its lease is active");
            service.shutdown();
            SessionResourceDiagnostic diagnostic =
                tracked.getResourceDiagnostics().stream()
                    .filter(item -> "test/interrupted-drain".equals(item.getResourceId()))
                    .findFirst().orElseThrow(AssertionError::new);
            assertEquals(diagnostic.getState(), "QUARANTINED");
            assertEquals(diagnostic.getActiveLeaseCount(), 1);

            listener.lease.close();
            long closeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (listener.resource.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                && System.nanoTime() < closeDeadline) {
                Thread.yield();
            }
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED,
                "Lease release must retry the now-quiescent resource drain");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testSessionResourcesAreClosedAfterObservedWorkerExit() throws InterruptedException {
        EventBus eventBus = new EventBus();
        SessionResourceRegistrationListener listener = new SessionResourceRegistrationListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;

            assertTrue(tracked.awaitExecutionCompletion(0));
            // Execution exit is published before asynchronous owner-resource drain.
            service.shutdown();
            assertNotNull(listener.resource);
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertEquals(listener.closeCount.get(), 1);
            assertEquals(listener.abortCount.get(), 0);
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownIsIdempotent() throws InterruptedException {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        service.shutdown();
        service.shutdown();
        assertTrue(service.isShutdown());
    }

    @Test(groups = {"unit", "service"})
    public void testSessionCompletedSubscriberRunsOutsideSessionTaskMonitor() throws Exception {
        EventBus eventBus = new EventBus();
        BlockingCompletedListener listener = new BlockingCompletedListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        AtomicReference<Throwable> submitFailure = new AtomicReference<>();
        Thread submitter = new Thread(() -> {
            try {
                service.executeAsync(Mockito.mock(Config.class), null, null);
            } catch (Throwable failure) {
                submitFailure.set(failure);
            }
        }, "inline-session-completion");

        try {
            submitter.start();
            assertTrue(listener.entered.await(5, TimeUnit.SECONDS));

            Field tasksField = WebHarvestServiceImpl.class.getDeclaredField("executionTasks");
            tasksField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Object> tasks = (Map<String, Object>) tasksField.get(service);
            Object task = tasks.get(listener.session.getSessionId());
            assertNotNull(task, "The completing task remains registered during event delivery");

            CountDownLatch taskMonitorAcquired = new CountDownLatch(1);
            Thread monitorProbe = new Thread(() -> {
                synchronized (task) {
                    taskMonitorAcquired.countDown();
                }
            }, "session-task-monitor-probe");
            monitorProbe.start();

            assertTrue(taskMonitorAcquired.await(5, TimeUnit.SECONDS),
                "SessionCompletedEvent subscribers must not run while holding the SessionTask monitor");

            listener.release.countDown();
            submitter.join(5000);
            monitorProbe.join(5000);
            assertFalse(submitter.isAlive());
            assertFalse(monitorProbe.isAlive());
            assertNull(submitFailure.get());
            assertEquals(listener.session.getStatus(), SessionStatus.COMPLETED);
        } finally {
            listener.release.countDown();
            submitter.join(5000);
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownRejectionDoesNotPublishSessionCreatedEvent() throws InterruptedException {
        EventBus eventBus = new EventBus();
        CreatedEventCounter listener = new CreatedEventCounter();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            service.shutdown();
            try {
                service.executeAsync(Mockito.mock(Config.class), null, null);
                fail("A shut down service must reject new sessions");
            } catch (IllegalStateException expected) {
                // Expected: rejected before admission, so no creation event is observable.
            }
            assertEquals(listener.count.get(), 0,
                "Rejected post-shutdown submissions must not publish SessionCreatedEvent");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testRegistryAdmissionFailureDoesNotPublishSessionCreatedEvent() throws InterruptedException {
        EventBus eventBus = new EventBus();
        CreatedEventCounter listener = new CreatedEventCounter();
        eventBus.register(listener);
        SessionRegistry registry = Mockito.mock(SessionRegistry.class);
        Mockito.doThrow(new IllegalStateException("registry unavailable"))
            .when(registry).register(Mockito.any(ScraperSession.class));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), registry, org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            try {
                service.executeAsync(Mockito.mock(Config.class), null, null);
                fail("A registry failure must reject admission");
            } catch (IllegalStateException expected) {
                assertEquals(expected.getMessage(), "registry unavailable");
            }
            assertEquals(listener.count.get(), 0,
                "A failed registry admission must not publish SessionCreatedEvent");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testAcceptedSessionPublishesCreatedEventExactlyOnceOutsideAdmissionLock()
            throws InterruptedException, ReflectiveOperationException {
        EventBus eventBus = new EventBus();
        CreatedEventAdmissionProbe listener = new CreatedEventAdmissionProbe();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        Field lockField = WebHarvestServiceImpl.class.getDeclaredField("admissionLock");
        lockField.setAccessible(true);
        listener.admissionLock = lockField.get(service);

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            assertTrue(listener.probeCompleted.await(5, TimeUnit.SECONDS),
                "The creation subscriber must be able to acquire admissionLock from another thread");
            assertTrue(listener.lockAcquired.get(),
                "SessionCreatedEvent subscribers must not run under admissionLock");
            assertEquals(listener.count.get(), 1,
                "An accepted session must publish exactly one creation event");

            ((org.webharvest.runtime.session.ScraperSessionImpl) session).publishCreatedEvent();
            assertEquals(listener.count.get(), 1,
                "Repeated publication attempts must remain exactly-once");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testCancellationDuringSessionCreatedEventPreventsWorkerEntry() throws InterruptedException {
        EventBus eventBus = new EventBus();
        eventBus.register(new CancelOnCreatedListener());
        InlineExecutorService executor = new InlineExecutorService();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;

            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.CANCELLED_BEFORE_START);
            assertTrue(tracked.awaitExecutionCompletion(0));
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testCreatedEventCancellationFinishesBeforeExecutorDispatch() throws InterruptedException {
        EventBus eventBus = new EventBus();
        eventBus.register(new CancelOnCreatedListener());
        ExecutorService executor = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0, TimeUnit.MILLISECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        executor.submit(() -> {
            blockerStarted.countDown();
            try {
                releaseBlocker.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS));
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.CANCELLED_BEFORE_START);
            assertTrue(tracked.awaitExecutionCompletion(0));
        } finally {
            releaseBlocker.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownNowMarksExecutorDrainedQueuedTaskExited() throws InterruptedException {
        java.util.concurrent.ThreadPoolExecutor delegate = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0, TimeUnit.MILLISECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
        CountDownLatch blockerStarted = new CountDownLatch(1);
        delegate.submit(() -> {
            blockerStarted.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        ExecutorService wrappedExecutor = new DelegatingExecutorService(delegate);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(wrappedExecutor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));

        try {
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS));
            delegate.submit(() -> { });
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;

            service.shutdownNow();
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertTrue(tracked.awaitExecutionCompletion(0));
        } finally {
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testCancellationBeforeFutureAttachmentInterruptsActiveWorker() throws InterruptedException {
        EventBus eventBus = new EventBus();
        CancelAndHoldStartedListener listener = new CancelAndHoldStartedListener();
        eventBus.register(listener);
        ExecutorService executor = new StartAndCancelExecutorService(listener.cancelled);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.GRACE_IN_PROGRESS);
            assertFalse(tracked.awaitExecutionCompletion(50),
                "The worker remains active in its controlled callback after cancellation");
            listener.release.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.GRACEFUL);
        } finally {
            listener.release.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testRejectedSubmissionRollsBackRegistryAndExitsSession() throws InterruptedException {
        EventBus eventBus = new EventBus();
        CapturingCreatedListener capture = new CapturingCreatedListener();
        eventBus.register(capture);
        SessionRegistryImpl registry = new SessionRegistryImpl();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new RejectingExecutorService(), registry, org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            try {
                service.executeAsync(Mockito.mock(Config.class), null, null);
                fail("Rejected executor submission must not be accepted");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getCause() instanceof RejectedExecutionException);
            }

            assertEquals(registry.size(), 0);
            assertNotNull(capture.session);
            assertEquals(capture.session.getStatus(), SessionStatus.FAILED);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) capture.session;
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertTrue(tracked.awaitExecutionCompletion(0));
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testTimeoutDeadlineIsRetiredAfterSuccessfulCompletion() throws InterruptedException {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl();
        try {
            SessionOptions options = SessionOptions.builder()
                .timeout(Duration.ofMinutes(1))
                .build();
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, options);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;

            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.NOT_REQUESTED);
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testTimeoutInterruptsWorkerAndWaitsForObservedExit() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingStartedListener listener = new BlockingStartedListener();
        eventBus.register(listener);
        ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            SessionOptions options = SessionOptions.builder()
                .timeout(Duration.ofMillis(200))
                .build();
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, options);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;

            assertTrue(listener.started.await(5, TimeUnit.SECONDS));
            assertTrue(listener.interrupted.await(5, TimeUnit.SECONDS),
                "Deadline should interrupt the active worker");
            assertEquals(session.getStatus(), SessionStatus.RUNNING,
                "A timeout request is not itself a terminal business result");
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.GRACE_IN_PROGRESS);
            assertFalse(tracked.awaitExecutionCompletion(50),
                "The worker is still executing its non-cooperative callback");

            listener.release.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.GRACEFUL);
            assertTrue(session.getError() instanceof TimeoutException);
        } finally {
            listener.release.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testSubmitDoesNotHoldAdmissionLockAndShutdownWaitsForReservation() throws InterruptedException {
        CountDownLatch submitEntered = new CountDownLatch(1);
        CountDownLatch releaseSubmit = new CountDownLatch(1);
        BlockingSubmitExecutorService executor = new BlockingSubmitExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor(), submitEntered, releaseSubmit);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        AtomicReference<ScraperSession> accepted = new AtomicReference<>();
        AtomicReference<Throwable> submitFailure = new AtomicReference<>();
        AtomicReference<Throwable> shutdownFailure = new AtomicReference<>();
        AtomicReference<Throwable> rejectedAdmission = new AtomicReference<>();

        Thread submitter = new Thread(() -> {
            try {
                accepted.set(service.executeAsync(Mockito.mock(Config.class), null, null));
            } catch (Throwable failure) {
                submitFailure.set(failure);
            }
        }, "blocked-executor-submission");
        Thread shutdownThread = new Thread(() -> {
            try {
                service.shutdown();
            } catch (Throwable failure) {
                shutdownFailure.set(failure);
            }
        }, "bounded-graceful-shutdown");

        try {
            submitter.start();
            assertTrue(submitEntered.await(5, TimeUnit.SECONDS));
            shutdownThread.start();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!service.isShutdown() && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertTrue(service.isShutdown(), "Shutdown must close admission before waiting for dispatch");

            Thread admissionProbe = new Thread(() -> {
                try {
                    service.executeAsync(Mockito.mock(Config.class), null, null);
                } catch (Throwable failure) {
                    rejectedAdmission.set(failure);
                }
            }, "post-shutdown-admission-probe");
            admissionProbe.start();
            admissionProbe.join(1000);
            assertFalse(admissionProbe.isAlive(),
                "A blocked executor submission must not hold admissionLock");
            assertTrue(rejectedAdmission.get() instanceof IllegalStateException,
                "New submissions must be rejected promptly after admission closes");

            releaseSubmit.countDown();
            submitter.join(5000);
            shutdownThread.join(5000);
            assertFalse(submitter.isAlive());
            assertFalse(shutdownThread.isAlive());
            assertNull(submitFailure.get(),
                "A reservation accepted before shutdown must be allowed to reach the executor");
            assertNull(shutdownFailure.get());
            assertNotNull(accepted.get());
            assertTrue(accepted.get().awaitCompletion(5000));
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) accepted.get();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(accepted.get().getStatus(), SessionStatus.COMPLETED);
        } finally {
            releaseSubmit.countDown();
            submitter.join(5000);
            shutdownThread.join(5000);
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void shutdownNowSignalsExecutorWhileProviderAbortRemainsBlocked() throws Exception {
        EventBus eventBus = new EventBus();
        BlockingAbortResourceListener listener = new BlockingAbortResourceListener();
        eventBus.register(listener);
        CountDownLatch executorShutdownSignal = new CountDownLatch(1);
        ShutdownSignalExecutorService executor = new ShutdownSignalExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor(), executorShutdownSignal);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
        ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
        Thread shutdownCaller = new Thread(service::shutdownNow, "blocked-provider-abort-shutdown");
        try {
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));
            shutdownCaller.start();
            assertTrue(listener.abortEntered.await(5, TimeUnit.SECONDS));
            assertTrue(executorShutdownSignal.await(2, TimeUnit.SECONDS),
                "A blocked provider abort must not prevent the session executor shutdown signal");
            shutdownCaller.join(3000);
            assertFalse(shutdownCaller.isAlive(),
                "shutdownNow must return within its bounded wait while the provider callback remains blocked");
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
            assertEquals(listener.closeCount.get(), 0);
            assertEquals(listener.workerInterrupted.getCount(), 0L);
            // Let the execution owner exit first while the provider abort remains blocked.
            // The first drain must quarantine and return; late abort completion must
            // independently trigger the retained drain without a second service call.
            listener.releaseWorker.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
            assertEquals(listener.closeCount.get(), 0);

            listener.releaseAbort.countDown();
            assertTrue(listener.closed.await(5, TimeUnit.SECONDS));
            long closedDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (listener.resource.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                && System.nanoTime() < closedDeadline) {
                Thread.yield();
            }
            assertEquals(listener.resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertEquals(listener.closeCount.get(), 1);
        } finally {
            listener.releaseAbort.countDown();
            listener.releaseWorker.countDown();
            shutdownCaller.join(5000);
        }
        service.shutdownNow();
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownNowCancelsActiveTaskWhileAnotherSubmissionIsBlocked() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingStartedListener listener = new BlockingStartedListener();
        eventBus.register(listener);
        CountDownLatch secondSubmitEntered = new CountDownLatch(1);
        CountDownLatch releaseSecondSubmit = new CountDownLatch(1);
        BlockSecondSubmitExecutorService executor = new BlockSecondSubmitExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor(),
            secondSubmitEntered, releaseSecondSubmit);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        AtomicReference<Throwable> secondSubmitFailure = new AtomicReference<>();
        Thread secondSubmitter = null;
        ScraperSession activeSession = null;

        try {
            activeSession = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession activeTracked = (ExecutionTrackedSession) activeSession;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));

            secondSubmitter = new Thread(() -> {
                try {
                    service.executeAsync(Mockito.mock(Config.class), null, null);
                } catch (Throwable failure) {
                    secondSubmitFailure.set(failure);
                }
            }, "blocked-second-submission");
            secondSubmitter.start();
            assertTrue(secondSubmitEntered.await(5, TimeUnit.SECONDS));

            service.shutdownNow();

            assertEquals(activeSession.getStatus(), SessionStatus.CANCELLED);
            assertTrue(listener.interrupted.await(5, TimeUnit.SECONDS),
                "shutdownNow must interrupt the active worker without waiting for the blocked submitter");
            assertEquals(activeTracked.getExecutionState(), ExecutionState.UNRESPONSIVE,
                "The active non-cooperative worker remains explicitly unresponsive");

            releaseSecondSubmit.countDown();
            secondSubmitter.join(5000);
            assertFalse(secondSubmitter.isAlive());
            assertTrue(secondSubmitFailure.get() instanceof IllegalStateException,
                "The in-flight submission must settle as rejected after executor shutdown");

            listener.release.countDown();
            assertTrue(activeTracked.awaitExecutionCompletion(5000));
            assertEquals(activeTracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            releaseSecondSubmit.countDown();
            listener.release.countDown();
            if (secondSubmitter != null) {
                secondSubmitter.join(5000);
            }
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownTimeoutIsSurfacedAndDoesNotClaimSuccess() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingStartedListener listener = new BlockingStartedListener();
        eventBus.register(listener);
        FirstWaitTimesOutExecutorService executor = new FirstWaitTimesOutExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor());
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));

            try {
                service.shutdown();
                fail("Shutdown must surface an executor that did not terminate");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("did not terminate"));
            }

            assertTrue(service.isShutdown());
            assertEquals(tracked.getExecutionState(), ExecutionState.UNRESPONSIVE);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.NOT_REQUESTED);
            assertEquals(session.getStatus(), SessionStatus.RUNNING);

            listener.release.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            service.shutdown();
        } finally {
            listener.release.countDown();
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testWorkerMarksExecutionExitedWhenSessionTurnsTerminalBeforeEntry()
            throws InterruptedException {
        ExecutorService executor = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0, TimeUnit.MILLISECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        executor.submit(() -> {
            blockerStarted.countDown();
            try {
                releaseBlocker.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));

        try {
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS));
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            ((org.webharvest.runtime.session.ScraperSessionImpl) session)
                .markFailed(new IllegalStateException("terminal transition before worker entry"));

            releaseBlocker.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            releaseBlocker.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testSuccessfulCompletionGateRejectsExternallyTerminalSession() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingStartedListener listener = new BlockingStartedListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));

            IllegalStateException externalFailure =
                new IllegalStateException("session terminated while scraper was entering");
            ((org.webharvest.runtime.session.ScraperSessionImpl) session).markFailed(externalFailure);
            listener.release.countDown();

            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertSame(session.getError(), externalFailure);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            listener.release.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void cancelVersusSuccessBarrierPublishesOneAgreedTerminalOutcome() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch successReserved = new CountDownLatch(1);
        CountDownLatch publishRelease = new CountDownLatch(1);
        AtomicInteger completedEvents = new AtomicInteger();
        AtomicInteger cancelledEvents = new AtomicInteger();
        eventBus.register(new Object() {
            @Subscribe
            public void onCompleted(SessionCompletedEvent event) {
                completedEvents.incrementAndGet();
            }

            @Subscribe
            public void onCancelled(SessionCancelledEvent event) {
                cancelledEvents.incrementAndGet();
            }
        });

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus)) {
            @Override
            void afterSuccessCommittedBeforeSessionPublish() {
                successReserved.countDown();
                boolean waiting = true;
                while (waiting) {
                    try {
                        assertTrue(publishRelease.await(5, TimeUnit.SECONDS));
                        waiting = false;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        fail("Success publication barrier must not be interrupted away", interrupted);
                    }
                }
            }
        };

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(successReserved.await(5, TimeUnit.SECONDS));
            assertEquals(session.getStatus(), SessionStatus.RUNNING,
                "Session must still be RUNNING after task-local success commit and before publication");

            boolean cancelAccepted = session.cancel();
            assertFalse(cancelAccepted,
                "Ordinary cancel must yield once successful completion has been reserved");
            assertEquals(session.getStatus(), SessionStatus.RUNNING);

            publishRelease.countDown();
            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));

            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(completedEvents.get(), 1);
            assertEquals(cancelledEvents.get(), 0);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            publishRelease.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void timeoutVersusSuccessBarrierYieldsToCommittedSuccess() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch successReserved = new CountDownLatch(1);
        CountDownLatch publishRelease = new CountDownLatch(1);
        AtomicInteger completedEvents = new AtomicInteger();
        AtomicInteger failedEvents = new AtomicInteger();
        eventBus.register(new Object() {
            @Subscribe
            public void onCompleted(SessionCompletedEvent event) {
                completedEvents.incrementAndGet();
            }

            @Subscribe
            public void onFailed(SessionFailedEvent event) {
                failedEvents.incrementAndGet();
            }
        });

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus)) {
            @Override
            void afterSuccessCommittedBeforeSessionPublish() {
                successReserved.countDown();
                boolean waiting = true;
                while (waiting) {
                    try {
                        assertTrue(publishRelease.await(5, TimeUnit.SECONDS));
                        waiting = false;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        fail("Success publication barrier must not be interrupted away", interrupted);
                    }
                }
            }
        };

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(successReserved.await(5, TimeUnit.SECONDS));
            assertEquals(session.getStatus(), SessionStatus.RUNNING);

            boolean timeoutAccepted = service.invokeTimeoutForTest(session.getSessionId());
            assertFalse(timeoutAccepted,
                "Timeout must not reserve once successful completion has been committed");
            assertEquals(session.getStatus(), SessionStatus.RUNNING);

            publishRelease.countDown();
            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));

            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(completedEvents.get(), 1);
            assertEquals(failedEvents.get(), 0);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            publishRelease.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void cancelWinsOverTimeoutReservationBeforeFailedPublish() throws Exception {
        EventBus eventBus = new EventBus();
        BlockingStartedListener holdWorker = new BlockingStartedListener();
        eventBus.register(holdWorker);

        CountDownLatch timeoutReserved = new CountDownLatch(1);
        CountDownLatch timeoutRelease = new CountDownLatch(1);
        AtomicInteger cancelledEvents = new AtomicInteger();
        AtomicInteger failedEvents = new AtomicInteger();
        eventBus.register(new Object() {
            @Subscribe
            public void onCancelled(SessionCancelledEvent event) {
                cancelledEvents.incrementAndGet();
            }

            @Subscribe
            public void onFailed(SessionFailedEvent event) {
                failedEvents.incrementAndGet();
            }
        });

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus)) {
            @Override
            void afterTimeoutReservedBeforeTerminalPublish() {
                timeoutReserved.countDown();
                boolean waiting = true;
                while (waiting) {
                    try {
                        assertTrue(timeoutRelease.await(5, TimeUnit.SECONDS));
                        waiting = false;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        fail("Timeout reservation barrier must not be interrupted away", interrupted);
                    }
                }
            }
        };

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(holdWorker.started.await(5, TimeUnit.SECONDS));

            Thread timeoutDriver = new Thread(new Runnable() {
                public void run() {
                    service.invokeTimeoutForTest(session.getSessionId());
                }
            }, "timeout-reservation-driver");
            timeoutDriver.start();

            assertTrue(timeoutReserved.await(5, TimeUnit.SECONDS),
                "Timeout reservation barrier must be reached");
            assertEquals(session.getStatus(), SessionStatus.RUNNING,
                "Timeout reservation alone must not publish a terminal session status");

            boolean cancelAccepted = session.cancel();
            assertTrue(cancelAccepted,
                "Ordinary cancel may publish CANCELLED after timeout reservation and before FAILED");
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);

            timeoutRelease.countDown();
            holdWorker.release.countDown();
            timeoutDriver.join(5000);
            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));

            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(cancelledEvents.get(), 1);
            assertEquals(failedEvents.get(), 0,
                "markFailed must no-op once cancel already published CANCELLED");
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            timeoutRelease.countDown();
            holdWorker.release.countDown();
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testPendingSubmissionWaitHonorsExpiredMonotonicDeadline() throws Exception {
        CountDownLatch submitEntered = new CountDownLatch(1);
        CountDownLatch releaseSubmit = new CountDownLatch(1);
        BlockingSubmitExecutorService executor = new BlockingSubmitExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor(), submitEntered, releaseSubmit);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        AtomicReference<Throwable> submitFailure = new AtomicReference<>();
        Thread submitter = new Thread(() -> {
            try {
                service.executeAsync(Mockito.mock(Config.class), null, null);
            } catch (Throwable failure) {
                submitFailure.set(failure);
            }
        }, "deadline-expired-submission");

        try {
            submitter.start();
            assertTrue(submitEntered.await(5, TimeUnit.SECONDS));
            java.lang.reflect.Method awaitPending = WebHarvestServiceImpl.class
                .getDeclaredMethod("awaitPendingSubmissions", long.class);
            awaitPending.setAccessible(true);
            Object result = awaitPending.invoke(service, System.nanoTime() - 1L);
            assertEquals(result, Boolean.FALSE,
                "An expired monotonic deadline must not wait for the blocked executor call");
        } finally {
            releaseSubmit.countDown();
            submitter.join(5000);
            assertFalse(submitter.isAlive());
            assertNull(submitFailure.get());
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testGracefulShutdownFromSessionWorkerDefersFinalization() throws InterruptedException {
        EventBus eventBus = new EventBus();
        GracefulShutdownFromStartedListener listener = new GracefulShutdownFromStartedListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        listener.service = service;

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.shutdownReturned.await(5, TimeUnit.SECONDS));
            assertTrue(session.awaitCompletion(5000));
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertTrue(service.isShutdown());
            service.shutdown();
        } finally {
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testForcedShutdownFromSessionWorkerDefersFinalization() throws InterruptedException {
        EventBus eventBus = new EventBus();
        ForcedShutdownFromStartedListener listener = new ForcedShutdownFromStartedListener();
        eventBus.register(listener);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(java.util.concurrent.Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));
        listener.service = service;

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.shutdownReturned.await(5, TimeUnit.SECONDS));
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertTrue(service.isShutdown());
        } finally {
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testGracefulShutdownInterruptionPropagatesAndReservationStillResolves()
            throws InterruptedException {
        CountDownLatch submitEntered = new CountDownLatch(1);
        CountDownLatch releaseSubmit = new CountDownLatch(1);
        BlockingSubmitExecutorService executor = new BlockingSubmitExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor(), submitEntered, releaseSubmit);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        AtomicReference<ScraperSession> accepted = new AtomicReference<>();
        AtomicReference<Throwable> submitFailure = new AtomicReference<>();
        AtomicReference<Throwable> shutdownFailure = new AtomicReference<>();

        Thread submitter = new Thread(() -> {
            try {
                accepted.set(service.executeAsync(Mockito.mock(Config.class), null, null));
            } catch (Throwable failure) {
                submitFailure.set(failure);
            }
        }, "interruptible-blocked-submission");
        Thread shutdownThread = new Thread(() -> {
            try {
                service.shutdown();
            } catch (Throwable failure) {
                shutdownFailure.set(failure);
            }
        }, "interrupted-graceful-shutdown");

        try {
            submitter.start();
            assertTrue(submitEntered.await(5, TimeUnit.SECONDS));
            shutdownThread.start();
            awaitTimedWaiting(shutdownThread);
            shutdownThread.interrupt();
            shutdownThread.join(5000);
            assertFalse(shutdownThread.isAlive());
            assertTrue(shutdownFailure.get() instanceof InterruptedException,
                "Graceful shutdown must propagate interruption instead of continuing to wait");

            releaseSubmit.countDown();
            submitter.join(5000);
            assertFalse(submitter.isAlive());
            assertNull(submitFailure.get());
            assertNotNull(accepted.get());
            assertTrue(accepted.get().awaitCompletion(5000));
            service.shutdown();
        } finally {
            releaseSubmit.countDown();
            submitter.join(5000);
            shutdownThread.join(5000);
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownNowInterruptionRestoresInterruptAndResolvesReservation()
            throws InterruptedException {
        CountDownLatch submitEntered = new CountDownLatch(1);
        CountDownLatch releaseSubmit = new CountDownLatch(1);
        BlockingSubmitExecutorService executor = new BlockingSubmitExecutorService(
            java.util.concurrent.Executors.newSingleThreadExecutor(), submitEntered, releaseSubmit);
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(new EventBus()));
        AtomicReference<Throwable> submitFailure = new AtomicReference<>();
        AtomicBoolean interruptRestored = new AtomicBoolean();

        Thread submitter = new Thread(() -> {
            try {
                service.executeAsync(Mockito.mock(Config.class), null, null);
            } catch (Throwable failure) {
                submitFailure.set(failure);
            }
        }, "forced-interruptible-submission");
        Thread shutdownThread = new Thread(() -> {
            service.shutdownNow();
            interruptRestored.set(Thread.currentThread().isInterrupted());
        }, "interrupted-forced-shutdown");

        try {
            submitter.start();
            assertTrue(submitEntered.await(5, TimeUnit.SECONDS));
            shutdownThread.start();
            awaitTimedWaiting(shutdownThread);
            shutdownThread.interrupt();
            shutdownThread.join(5000);
            assertFalse(shutdownThread.isAlive());
            assertTrue(interruptRestored.get(),
                "shutdownNow must restore the caller's interrupt flag");

            releaseSubmit.countDown();
            submitter.join(5000);
            assertFalse(submitter.isAlive());
            assertTrue(submitFailure.get() instanceof IllegalStateException);
        } finally {
            releaseSubmit.countDown();
            submitter.join(5000);
            shutdownThread.join(5000);
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownNowDoesNotMarkWorkerUnresponsiveWhenOnlyResourceDrainIsBlocked()
            throws Exception {
        EventBus eventBus = new EventBus();
        BlockingCloseResourceListener listener = new BlockingCloseResourceListener();
        eventBus.register(listener);
        ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.closeEntered.await(5, TimeUnit.SECONDS),
                "The worker should have exited execution and entered resource drain");

            service.shutdownNow();

            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED,
                "A blocked resource close is not an unresponsive execution worker");

            Field tasksField = WebHarvestServiceImpl.class.getDeclaredField("executionTasks");
            tasksField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Object> tasks = (Map<String, Object>) tasksField.get(service);
            assertTrue(tasks.containsKey(session.getSessionId()),
                "The service task remains tracked until resource cleanup returns");

            listener.release.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (tasks.containsKey(session.getSessionId()) && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertFalse(tasks.containsKey(session.getSessionId()),
                "The service task is removed only after resource cleanup returns");
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
        } finally {
            listener.release.countDown();
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testGraceEscalatesToKillUnresponsiveAndLaterConfirmsWorkerExit() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingStartedListener listener = new BlockingStartedListener();
        eventBus.register(listener);
        ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));
            assertTrue(session.cancel());
            assertTrue(listener.interrupted.await(5, TimeUnit.SECONDS));

            assertTrue(tracked.awaitExecutionUnresponsive(7000),
                "The bounded GRACE period should escalate a non-cooperative worker");
            assertEquals(tracked.getExecutionState(), ExecutionState.UNRESPONSIVE);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.KILL_UNRESPONSIVE);
            assertFalse(tracked.awaitExecutionCompletion(0));

            listener.release.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.WORKER_EXIT_CONFIRMED);
        } finally {
            listener.release.countDown();
            service.shutdownNow();
        }
    }

    @Test(groups = {"unit", "service"})
    public void testShutdownNowReportsUnresponsiveWorkerUntilItActuallyExits() throws InterruptedException {
        EventBus eventBus = new EventBus();
        BlockingStartedListener listener = new BlockingStartedListener();
        eventBus.register(listener);
        ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
        ExecutionTrackedSession tracked = (ExecutionTrackedSession) session;
        try {
            assertTrue(listener.started.await(5, TimeUnit.SECONDS));
            service.shutdownNow();
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            assertEquals(tracked.getExecutionState(), ExecutionState.UNRESPONSIVE);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.KILL_UNRESPONSIVE);
            assertFalse(tracked.awaitExecutionCompletion(0));

            listener.release.countDown();
            assertTrue(tracked.awaitExecutionCompletion(5000));
            assertEquals(tracked.getExecutionState(), ExecutionState.EXITED);
            assertEquals(tracked.getTerminationDisposition(), TerminationDisposition.WORKER_EXIT_CONFIRMED);
        } finally {
            listener.release.countDown();
            service.shutdownNow();
        }
    }

    private static void awaitTimedWaiting(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) {
            Thread.yield();
        }
        assertEquals(thread.getState(), Thread.State.TIMED_WAITING,
            "The shutdown thread should be waiting on the pending-submission condition");
    }

    private static class GracefulShutdownFromStartedListener {
        private final CountDownLatch shutdownReturned = new CountDownLatch(1);
        private volatile WebHarvestServiceImpl service;

        @Subscribe
        public void onStarted(SessionStartedEvent event) {
            try {
                service.shutdown();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                shutdownReturned.countDown();
            }
        }
    }

    private static class ForcedShutdownFromStartedListener {
        private final CountDownLatch shutdownReturned = new CountDownLatch(1);
        private volatile WebHarvestServiceImpl service;

        @Subscribe
        public void onStarted(SessionStartedEvent event) {
            try {
                service.shutdownNow();
            } finally {
                shutdownReturned.countDown();
            }
        }
    }

    private static class BlockingCompletedListener {
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private volatile ScraperSession session;

        @Subscribe
        public void onCompleted(org.webharvest.runtime.session.events.SessionCompletedEvent event) {
            session = event.getSession();
            entered.countDown();
            try {
                release.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static class BlockingAbortResourceListener {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch abortEntered = new CountDownLatch(1);
        private final CountDownLatch releaseAbort = new CountDownLatch(1);
        private final CountDownLatch releaseWorker = new CountDownLatch(1);
        private final CountDownLatch workerInterrupted = new CountDownLatch(1);
        private final CountDownLatch closed = new CountDownLatch(1);
        private final AtomicInteger closeCount = new AtomicInteger();
        private volatile ExecutionResourceAccess.ResourceHandle resource;
        private volatile ExecutionResourceAccess.Lease lease;
        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/blocked-provider-abort", () -> {
                    abortEntered.countDown();
                    releaseAbort.await();
                }, () -> {
                    closeCount.incrementAndGet();
                    closed.countDown();
                });
            lease = resource.acquire();
            started.countDown();
            boolean waiting = true;
            while (waiting) {
                try {
                    releaseWorker.await();
                    waiting = false;
                } catch (InterruptedException expected) {
                    workerInterrupted.countDown();
                }
            }
            lease.close();
        }
    }

    private static class ShutdownSignalExecutorService extends DelegatingExecutorService {
        private final CountDownLatch shutdownSignal;
        private ShutdownSignalExecutorService(ExecutorService delegate, CountDownLatch shutdownSignal) {
            super(delegate);
            this.shutdownSignal = shutdownSignal;
        }
        @Override
        public List<Runnable> shutdownNow() {
            shutdownSignal.countDown();
            return super.shutdownNow();
        }
    }

    private static class BlockingResourceListener {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch interrupted = new CountDownLatch(1);
        private final CountDownLatch abortStarted = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch closed = new CountDownLatch(1);
        private final java.util.concurrent.atomic.AtomicInteger abortCount =
            new java.util.concurrent.atomic.AtomicInteger();
        private final java.util.concurrent.atomic.AtomicInteger closeCount =
            new java.util.concurrent.atomic.AtomicInteger();
        private volatile ExecutionResourceAccess.ResourceHandle resource;
        private volatile ExecutionResourceAccess.Lease lease;

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/cancellable-session-resource", () -> {
                    abortCount.incrementAndGet();
                    abortStarted.countDown();
                }, () -> {
                    closeCount.incrementAndGet();
                    closed.countDown();
                });
            // Model active I/O: cancellation must abort it, but the lease stays held
            // until the simulated operation explicitly exits.
            lease = resource.acquire();
            started.countDown();
            boolean waiting = true;
            while (waiting) {
                try {
                    release.await();
                    waiting = false;
                } catch (InterruptedException expected) {
                    interrupted.countDown();
                    // Keep the simulated I/O operation active until explicitly released.
                }
            }
            lease.close();
        }
    }

    private static class BlockingCloseResourceListener {
        private final CountDownLatch closeEntered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/blocking-resource-close", null, () -> {
                    closeEntered.countDown();
                    boolean waiting = true;
                    while (waiting) {
                        try {
                            release.await();
                            waiting = false;
                        } catch (InterruptedException expected) {
                            // Keep close blocked to distinguish resource drain from worker execution.
                        }
                    }
                });
        }
    }

    private static class InterruptDuringDrainListener {
        private volatile ExecutionResourceAccess.ResourceHandle resource;
        private volatile ExecutionResourceAccess.Lease lease;

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/interrupted-drain", null, () -> { });
            lease = resource.acquire();
        }

        @Subscribe
        public void onSessionCompleted(SessionCompletedEvent event) {
            Thread.currentThread().interrupt();
        }
    }

    private static class RuntimeCloseFailureListener {
        private final IllegalStateException closeFailure =
            new IllegalStateException("recoverable resource close failure");
        private volatile ExecutionResourceAccess.ResourceHandle resource;

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/runtime-close-failure", null, () -> {
                    throw closeFailure;
                });
        }
    }

    private static class AbortFailureResourceListener {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch interrupted = new CountDownLatch(1);
        private final java.util.concurrent.atomic.AtomicInteger closeCount =
            new java.util.concurrent.atomic.AtomicInteger();
        private volatile ExecutionResourceAccess.ResourceHandle resource;

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/abort-failure",
                () -> { throw new IllegalStateException("resource abort failure"); },
                closeCount::incrementAndGet);
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException expected) {
                interrupted.countDown();
            }
        }
    }

    private static class FatalCloseResourceListener {
        private final AssertionError fatalFailure =
            new AssertionError("fatal resource close failure");
        private volatile ExecutionResourceAccess.ResourceHandle resource;

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/fatal-close-resource", null, () -> {
                    throw fatalFailure;
                });
        }
    }

    private static class CapturingInlineExecutorService extends InlineExecutorService {
        private volatile java.util.concurrent.Future<?> submittedFuture;

        @Override
        public void execute(Runnable command) {
            if (command instanceof java.util.concurrent.Future<?>) {
                submittedFuture = (java.util.concurrent.Future<?>) command;
            }
            super.execute(command);
        }
    }

    private static class SessionResourceRegistrationListener {
        private final java.util.concurrent.atomic.AtomicInteger abortCount =
            new java.util.concurrent.atomic.AtomicInteger();
        private final java.util.concurrent.atomic.AtomicInteger closeCount =
            new java.util.concurrent.atomic.AtomicInteger();
        private volatile ExecutionResourceAccess.ResourceHandle resource;

        @Subscribe
        public void onSessionStarted(SessionStartedEvent event) {
            resource = event.getSession().getContext().getResourceAccess().registerSessionResource(
                "test/session-resource", abortCount::incrementAndGet, closeCount::incrementAndGet);
        }
    }

    private static class CreatedEventCounter {
        private final AtomicInteger count = new AtomicInteger();

        @Subscribe
        public void onCreated(SessionCreatedEvent event) {
            count.incrementAndGet();
        }
    }

    private static class CreatedEventAdmissionProbe {
        private final AtomicInteger count = new AtomicInteger();
        private final AtomicBoolean lockAcquired = new AtomicBoolean();
        private final CountDownLatch probeCompleted = new CountDownLatch(1);
        private volatile Object admissionLock;

        @Subscribe
        public void onCreated(SessionCreatedEvent event) {
            count.incrementAndGet();
            Thread probe = new Thread(() -> {
                synchronized (admissionLock) {
                    lockAcquired.set(true);
                    probeCompleted.countDown();
                }
            }, "session-created-admission-lock-probe");
            probe.start();
            try {
                if (!probeCompleted.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("SessionCreatedEvent subscriber ran while admissionLock was held");
                }
                probe.join(5000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while probing admissionLock", interrupted);
            }
        }
    }

    private static class CancelOnCreatedListener {
        @Subscribe
        public void onCreated(SessionCreatedEvent event) {
            event.getSession().cancel();
        }
    }

    private static class CapturingCreatedListener {
        private ScraperSession session;

        @Subscribe
        public void onCreated(SessionCreatedEvent event) {
            session = event.getSession();
        }
    }

    private static class BlockingStartedListener {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch interrupted = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        @Subscribe
        public void onStarted(SessionStartedEvent event) {
            started.countDown();
            boolean waiting = true;
            while (waiting) {
                try {
                    release.await();
                    waiting = false;
                } catch (InterruptedException cancellation) {
                    interrupted.countDown();
                    // Remain active until the test releases this operation.
                }
            }
        }
    }

    private static class CancelAndHoldStartedListener {
        final CountDownLatch cancelled = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        @Subscribe
        public void onStarted(SessionStartedEvent event) {
            event.getSession().cancel();
            cancelled.countDown();
            boolean waiting = true;
            while (waiting) {
                try {
                    release.await();
                    waiting = false;
                } catch (InterruptedException cancellation) {
                    // Remain active until the test releases this operation.
                }
            }
        }
    }

    private static class StartAndCancelExecutorService extends DelegatingExecutorService {
        private final CountDownLatch cancellationObserved;

        private StartAndCancelExecutorService(CountDownLatch cancellationObserved) {
            super(java.util.concurrent.Executors.newSingleThreadExecutor());
            this.cancellationObserved = cancellationObserved;
        }

        @Override
        public void execute(Runnable command) {
            super.execute(command);
            try {
                if (!cancellationObserved.await(5, TimeUnit.SECONDS)) {
                    throw new RejectedExecutionException("Worker did not reach cancellation callback");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new RejectedExecutionException("Submission wait interrupted", interrupted);
            }
        }
    }

    private static class DelegatingExecutorService extends AbstractExecutorService {
        private final ExecutorService delegate;

        private DelegatingExecutorService(ExecutorService delegate) {
            this.delegate = delegate;
        }

        @Override
        public void shutdown() {
            delegate.shutdown();
        }

        @Override
        public List<Runnable> shutdownNow() {
            return delegate.shutdownNow();
        }

        @Override
        public boolean isShutdown() {
            return delegate.isShutdown();
        }

        @Override
        public boolean isTerminated() {
            return delegate.isTerminated();
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            return delegate.awaitTermination(timeout, unit);
        }

        @Override
        public void execute(Runnable command) {
            delegate.execute(command);
        }
    }

    private static class BlockingSubmitExecutorService extends DelegatingExecutorService {
        private final CountDownLatch entered;
        private final CountDownLatch release;

        private BlockingSubmitExecutorService(ExecutorService delegate,
                                              CountDownLatch entered,
                                              CountDownLatch release) {
            super(delegate);
            this.entered = entered;
            this.release = release;
        }

        @Override
        public void execute(Runnable command) {
            entered.countDown();
            try {
                release.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new RejectedExecutionException("Submission gate interrupted", interrupted);
            }
            super.execute(command);
        }
    }

    private static class BlockSecondSubmitExecutorService extends DelegatingExecutorService {
        private final AtomicInteger submissions = new AtomicInteger();
        private final CountDownLatch secondEntered;
        private final CountDownLatch releaseSecond;

        private BlockSecondSubmitExecutorService(ExecutorService delegate,
                                                 CountDownLatch secondEntered,
                                                 CountDownLatch releaseSecond) {
            super(delegate);
            this.secondEntered = secondEntered;
            this.releaseSecond = releaseSecond;
        }

        @Override
        public void execute(Runnable command) {
            if (submissions.incrementAndGet() == 2) {
                secondEntered.countDown();
                try {
                    releaseSecond.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new RejectedExecutionException("Second submission gate interrupted", interrupted);
                }
            }
            super.execute(command);
        }
    }

    private static class FirstWaitTimesOutExecutorService extends DelegatingExecutorService {
        private boolean firstWait = true;

        private FirstWaitTimesOutExecutorService(ExecutorService delegate) {
            super(delegate);
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            if (firstWait) {
                firstWait = false;
                return false;
            }
            return super.awaitTermination(timeout, unit);
        }
    }

    private static class WorkerInitiatedShutdownListener {
        private final WebHarvestService service;
        private final boolean immediate;
        private final CountDownLatch shutdownReturned = new CountDownLatch(1);
        private final CountDownLatch abortStarted = new CountDownLatch(1);
        private final CountDownLatch releaseAbort = new CountDownLatch(1);
        private final AtomicInteger resourceCloseCount = new AtomicInteger();
        private final AtomicReference<Throwable> shutdownFailure = new AtomicReference<>();

        private WorkerInitiatedShutdownListener(WebHarvestService service, boolean immediate) {
            this.service = service;
            this.immediate = immediate;
        }

        @Subscribe
        public void onStarted(SessionStartedEvent event) {
            try {
                if (immediate) {
                    event.getSession().getContext().getResourceAccess().registerSessionResource(
                        "test/worker-initiated-shutdown",
                        () -> {
                            abortStarted.countDown();
                            try {
                                releaseAbort.await();
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                                throw new IllegalStateException("Abort callback interrupted", interrupted);
                            }
                        },
                        resourceCloseCount::incrementAndGet);
                    service.shutdownNow();
                } else {
                    service.shutdown();
                }
            } catch (Throwable failure) {
                shutdownFailure.set(failure);
            } finally {
                shutdownReturned.countDown();
            }
        }
    }


    private static class HeldSessionResourceListener {
        private final CountDownLatch started;
        private final CountDownLatch releaseFirst = new CountDownLatch(1);
        private final CountDownLatch releaseSecond = new CountDownLatch(1);
        private final CountDownLatch firstInterrupted = new CountDownLatch(1);
        private final AtomicInteger startIndex = new AtomicInteger();
        private final AtomicInteger closeCount = new AtomicInteger();
        private final CountDownLatch firstClosed = new CountDownLatch(1);
        private final CountDownLatch secondClosed = new CountDownLatch(1);
        private final String firstSessionId;
        private final String secondSessionId;

        private HeldSessionResourceListener(int expectedSessions) {
            this(expectedSessions, null, null);
        }

        private HeldSessionResourceListener(
                int expectedSessions, String firstSessionId, String secondSessionId) {
            started = new CountDownLatch(expectedSessions);
            this.firstSessionId = firstSessionId;
            this.secondSessionId = secondSessionId;
        }

        @Subscribe
        @AllowConcurrentEvents
        public void onStarted(SessionStartedEvent event) {
            int index;
            if (firstSessionId != null || secondSessionId != null) {
                String sessionId = event.getSession().getSessionId();
                if (firstSessionId != null && firstSessionId.equals(sessionId)) {
                    index = 0;
                } else if (secondSessionId != null && secondSessionId.equals(sessionId)) {
                    index = 1;
                } else {
                    throw new AssertionError("Unexpected session in controlled lifecycle test: " + sessionId);
                }
            } else {
                index = startIndex.getAndIncrement();
            }
            if (index > 1) {
                throw new AssertionError("Unexpected additional session in controlled lifecycle test");
            }
            ExecutionResourceAccess.ResourceHandle resource =
                event.getSession().getContext().getResourceAccess().registerSessionResource(
                    "test/held-core-runtime-session-" + index, null, () -> {
                        closeCount.incrementAndGet();
                        (index == 0 ? firstClosed : secondClosed).countDown();
                    });
            ExecutionResourceAccess.Lease lease = resource.acquire();
            started.countDown();
            CountDownLatch release = index == 0 ? releaseFirst : releaseSecond;
            while (true) {
                try {
                    release.await();
                    break;
                } catch (InterruptedException interrupted) {
                    if (index == 0) {
                        firstInterrupted.countDown();
                    }
                    // Keep the controlled operation and its lease active until the test releases it.
                }
            }
            lease.close();
        }
    }

    private static class InlineExecutorService extends AbstractExecutorService {
        private boolean shutdown;

        @Override
        public void shutdown() {
            shutdown = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            shutdown = true;
            return Collections.emptyList();
        }

        @Override
        public boolean isShutdown() {
            return shutdown;
        }

        @Override
        public boolean isTerminated() {
            return shutdown;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return shutdown;
        }

        @Override
        public void execute(Runnable command) {
            if (shutdown) {
                throw new RejectedExecutionException("Executor is shut down");
            }
            command.run();
        }
    }

    private static class CountingInlineExecutorService extends InlineExecutorService {
        private final AtomicInteger submissions = new AtomicInteger();

        @Override
        public void execute(Runnable command) {
            submissions.incrementAndGet();
            super.execute(command);
        }
    }

    private static class RejectingExecutorService extends InlineExecutorService {
        @Override
        public void execute(Runnable command) {
            throw new RejectedExecutionException("Test executor rejects all tasks");
        }
    }

    @Test(groups = {"unit", "service"})
    public void initialVariablesAreAvailableBeforePluginExecutionAndIsolatedPerSession()
            throws Exception {
        java.nio.file.Path workingDirectory = java.nio.file.Files.createTempDirectory("webharvest-session-vars");
        java.nio.file.Path firstConfigFile = workingDirectory.resolve("first.xml");
        java.nio.file.Path secondConfigFile = workingDirectory.resolve("second.xml");
        String prefix = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">";
        String suffix = "</config>";
        java.nio.file.Files.write(firstConfigFile,
            (prefix + "<file path=\"first.txt\" action=\"write\"><get var=\"value\"/></file>" + suffix)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.write(secondConfigFile,
            (prefix + "<file path=\"second.txt\" action=\"write\"><get var=\"value\"/></file>" + suffix)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            Executors.newFixedThreadPool(2), workingDirectory.toString());
        try {
            org.webharvest.definition.XMLConfig firstConfig = new org.webharvest.definition.XMLConfig(
                new org.webharvest.definition.FileConfigSource(firstConfigFile.toFile()),
                new org.webharvest.definition.StreamingXmlParser());
            org.webharvest.definition.XMLConfig secondConfig = new org.webharvest.definition.XMLConfig(
                new org.webharvest.definition.FileConfigSource(secondConfigFile.toFile()),
                new org.webharvest.definition.StreamingXmlParser());
            firstConfig.reload();
            secondConfig.reload();

            Map<String, Object> firstVariables = new java.util.LinkedHashMap<>();
            firstVariables.put("value", "first-session");
            SessionOptions firstOptions = SessionOptions.builder()
                .initialVariables(firstVariables)
                .build();
            firstVariables.put("value", "mutated-after-build");
            SessionOptions secondOptions = SessionOptions.builder()
                .initialVariables(Collections.<String, Object>singletonMap("value", "second-session"))
                .build();

            assertEquals(firstOptions.getInitialVariables().get("value"), "first-session",
                "SessionOptions must defensively copy the caller's map");
            try {
                firstOptions.getInitialVariables().put("other", "value");
                fail("Initial variables must be exposed as an immutable map");
            } catch (UnsupportedOperationException expected) {
                // Expected: callers cannot mutate the built options.
            }

            ScraperSession first = service.executeAsync(firstConfig, null, firstOptions);
            ScraperSession second = service.executeAsync(secondConfig, null, secondOptions);
            assertTrue(first.awaitCompletion(10000), "First session must reach a terminal state");
            assertTrue(second.awaitCompletion(10000), "Second session must reach a terminal state");
            assertTrue(first.getStatus().isSuccessful(), "First workflow should complete successfully");
            assertTrue(second.getStatus().isSuccessful(), "Second workflow should complete successfully");
            assertEquals(new String(java.nio.file.Files.readAllBytes(workingDirectory.resolve("first.txt")),
                java.nio.charset.StandardCharsets.UTF_8), "first-session");
            assertEquals(new String(java.nio.file.Files.readAllBytes(workingDirectory.resolve("second.txt")),
                java.nio.charset.StandardCharsets.UTF_8), "second-session");
        } finally {
            service.shutdown();
            java.nio.file.Files.deleteIfExists(workingDirectory.resolve("first.txt"));
            java.nio.file.Files.deleteIfExists(workingDirectory.resolve("second.txt"));
            java.nio.file.Files.deleteIfExists(firstConfigFile);
            java.nio.file.Files.deleteIfExists(secondConfigFile);
            java.nio.file.Files.deleteIfExists(workingDirectory);
        }
    }

    @Test(groups = {"unit", "service"})
    public void failedSessionShutdownClosesCoreRuntimeAndRuntimeResources() throws Exception {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            Executors.newSingleThreadExecutor(), ".");
        RuntimeResourceManager resources = (RuntimeResourceManager) getField(service, "runtimeResourceManager");
        CoreRuntime runtime = (CoreRuntime) getField(service, "coreRuntime");
        try {
            Config failingConfig = Mockito.mock(Config.class);
            Mockito.when(failingConfig.getConfigurationTree())
                .thenThrow(new IllegalStateException("deterministic test execution failure"));
            ScraperSession failed = service.executeAsync(failingConfig, null, null);
            assertTrue(failed.awaitCompletion(10000), "Failed session must reach a terminal state");
            assertEquals(failed.getStatus(), SessionStatus.FAILED);
        } finally {
            service.shutdown();
        }
        assertTrue(service.isShutdown());
        assertFalse(runtime.isOpen(), "Service shutdown must retire CoreRuntime after a failed session");
        assertTrue(resources.isClosed(), "Service shutdown must close runtime-owned resources");
    }

    @Test(groups = {"unit", "service"})
    public void callerSuppliedSessionIdIsUsedByTheBuiltInService() throws Exception {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService());
        try {
            SessionOptions options = SessionOptions.builder()
                .sessionId("caller-session-42")
                .build();

            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, options);

            assertEquals(session.getSessionId(), "caller-session-42");
            assertSame(service.getSession("caller-session-42").get(), session);
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void duplicateCallerSessionIdIsRejectedBeforeEventsOrExecutorDispatch() throws Exception {
        EventBus eventBus = new EventBus();
        AtomicInteger lifecycleEvents = new AtomicInteger();
        eventBus.register(new Object() {
            @Subscribe
            public void onCreated(SessionCreatedEvent event) {
                lifecycleEvents.incrementAndGet();
            }

            @Subscribe
            public void onStarted(SessionStartedEvent event) {
                lifecycleEvents.incrementAndGet();
            }

            @Subscribe
            public void onCompleted(SessionCompletedEvent event) {
                lifecycleEvents.incrementAndGet();
            }

            @Subscribe
            public void onFailed(SessionFailedEvent event) {
                lifecycleEvents.incrementAndGet();
            }
        });
        CountingInlineExecutorService executor = new CountingInlineExecutorService();
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            executor, new SessionRegistryImpl(),
            org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            SessionOptions options = SessionOptions.builder()
                .sessionId("duplicate-session")
                .build();
            ScraperSession first = service.executeAsync(Mockito.mock(Config.class), null, options);
            int eventsAfterFirst = lifecycleEvents.get();
            int submissionsAfterFirst = executor.submissions.get();

            try {
                service.executeAsync(Mockito.mock(Config.class), null, options);
                fail("A duplicate caller-supplied session ID must be rejected");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("duplicate-session"));
            }

            assertSame(service.getSession("duplicate-session").get(), first,
                "The original registered session must remain the owner of the ID");
            assertEquals(lifecycleEvents.get(), eventsAfterFirst,
                "A duplicate submission must not publish lifecycle events");
            assertEquals(executor.submissions.get(), submissionsAfterFirst,
                "A duplicate submission must not reach executor dispatch");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void executionControlIsBoundBeforeSessionCreatedPublicationAndDispatch() throws Exception {
        EventBus eventBus = new EventBus();
        AtomicInteger checkpoints = new AtomicInteger();
        AtomicReference<SessionStatus> statusAtCreation = new AtomicReference<>();
        AtomicReference<Throwable> listenerFailure = new AtomicReference<>();
        eventBus.register(new Object() {
            @Subscribe
            public void onCreated(SessionCreatedEvent event) {
                statusAtCreation.set(event.getSession().getStatus());
                try {
                    event.getSession().checkpointExecution();
                } catch (Throwable failure) {
                    listenerFailure.set(failure);
                }
            }
        });
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            new InlineExecutorService(), new SessionRegistryImpl(),
            org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus));

        try {
            SessionOptions options = SessionOptions.builder()
                .executionControl(() -> checkpoints.incrementAndGet())
                .build();

            service.executeAsync(Mockito.mock(Config.class), null, options);

            assertEquals(statusAtCreation.get(), SessionStatus.PENDING,
                "The creation event must observe a session that has not started");
            assertEquals(checkpoints.get(), 1,
                "The host controller must already be bound when SessionCreated is published");
            assertNull(listenerFailure.get(), "The creation listener must invoke the bound controller");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"})
    public void serviceManagedSessionSupportsDeterministicPauseAndResume() throws Exception {
        java.nio.file.Path workingDirectory =
            java.nio.file.Files.createTempDirectory("webharvest-session-control");
        java.nio.file.Path configFile = workingDirectory.resolve("pause-resume.xml");
        java.nio.file.Path outputFile = workingDirectory.resolve("result.txt");
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
            + "<file path=\"result.txt\" action=\"write\"><get var=\"value\"/></file>"
            + "</config>";
        java.nio.file.Files.write(configFile,
            xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        CountDownLatch checkpointEntered = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        ExecutionControl executionControl = () -> {
            checkpointEntered.countDown();
            resume.await();
        };
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            Executors.newSingleThreadExecutor(), workingDirectory.toString());
        try {
            org.webharvest.definition.XMLConfig config = new org.webharvest.definition.XMLConfig(
                new org.webharvest.definition.FileConfigSource(configFile.toFile()),
                new org.webharvest.definition.StreamingXmlParser());
            config.reload();

            SessionOptions options = SessionOptions.builder()
                .sessionId("pause-resume-session")
                .initialVariables(Collections.<String, Object>singletonMap("value", "resumed"))
                .executionControl(executionControl)
                .build();

            ScraperSession session = service.executeAsync(config, null, options);

            assertTrue(checkpointEntered.await(5, TimeUnit.SECONDS),
                "The real service worker must reach the host-controlled plugin checkpoint");
            assertEquals(session.getSessionId(), "pause-resume-session");
            assertEquals(session.getStatus(), SessionStatus.RUNNING);
            assertFalse(session.awaitCompletion(100),
                "The service-managed execution must remain paused until the host resumes it");

            resume.countDown();
            assertTrue(session.awaitCompletion(10_000),
                "The session must complete after the host releases the checkpoint");
            assertTrue(session.getStatus().isSuccessful());
            assertEquals(new String(java.nio.file.Files.readAllBytes(outputFile),
                java.nio.charset.StandardCharsets.UTF_8), "resumed");
        } finally {
            resume.countDown();
            service.shutdown();
            java.nio.file.Files.deleteIfExists(outputFile);
            java.nio.file.Files.deleteIfExists(configFile);
            java.nio.file.Files.deleteIfExists(workingDirectory);
        }
    }

    @Test(groups = {"unit", "service"})
    public void defaultSessionOptionsRetainGeneratedIdsAndUncontrolledExecution() throws Exception {
        SessionOptions defaults = SessionOptions.DEFAULT;
        assertFalse(defaults.hasSessionId());
        assertNull(defaults.getSessionId());
        assertNull(defaults.getExecutionControl());
        assertNull(defaults.getTimeout());
        assertTrue(defaults.isTrackTokens());
        assertEquals(defaults.getMaxElements(), 0L);
        assertTrue(defaults.getInitialVariables().isEmpty());

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService());
        try {
            ScraperSession session = service.executeAsync(Mockito.mock(Config.class), null, null);
            assertTrue(session.getSessionId().matches(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"),
                "No supplied ID must preserve UUID generation");
            session.checkpointExecution();
            assertTrue(session.getStatus().isSuccessful(),
                "No supplied controller must preserve the existing no-op checkpoint behavior");
        } finally {
            service.shutdown();
        }
    }

    @Test(groups = {"unit", "service"}, expectedExceptions = IllegalArgumentException.class)
    public void sessionOptionsRejectBlankCallerSuppliedSessionId() {
        SessionOptions.builder().sessionId("   ");
    }

    private static Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

}
