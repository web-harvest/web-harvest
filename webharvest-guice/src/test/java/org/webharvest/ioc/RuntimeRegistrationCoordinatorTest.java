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

package org.webharvest.ioc;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.ScrapingAware;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.service.WebHarvestService;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import com.google.inject.Guice;
import com.google.inject.Injector;

/** Runtime ownership and retirement tests for automatic Guice registrations. */
public class RuntimeRegistrationCoordinatorTest {

    static class Subscriber {
        private final AtomicInteger events = new AtomicInteger();

        @Subscribe
        public void onEvent(String event) {
            events.incrementAndGet();
        }
    }

    static class Listener implements ScrapingAware {
        private final AtomicInteger before = new AtomicInteger();
        private final AtomicInteger after = new AtomicInteger();

        @Override
        public void onBeforeScraping(Harvester harvester) {
            before.incrementAndGet();
        }

        @Override
        public void onAfterScraping(Harvester harvester) {
            after.incrementAndGet();
        }
    }

    public static class ExecutionSubscriber implements ExecutionScopeContext.ScopedSubscriber {
        private static final AtomicInteger DELIVERIES = new AtomicInteger();
        private final AtomicInteger events = new AtomicInteger();

        @Subscribe
        public void onEvent(String event) {
            events.incrementAndGet();
            DELIVERIES.incrementAndGet();
        }

        @Override
        public void onScopeClosed() {
        }
    }

    public static class InterceptedHarvester implements Harvester {
        @com.google.inject.Inject private Injector injector;
        @com.google.inject.Inject private EventBus eventBus;

        @Override
        @Scraping
        public DynamicScopeContext execute(Harvester.ContextInitCallback callback) {
            injector.getInstance(ExecutionSubscriber.class);
            eventBus.post("inside-execution");
            return new ScraperContext();
        }
    }

    @Test
    public void typeListenerRetiresScopedSubscriberAtInterceptedExecutionEnd() {
        Injector injector = Guice.createInjector(new ScraperModule("target"));
        ExecutionSubscriber.DELIVERIES.set(0);
        Harvester harvester = injector.getInstance(InterceptedHarvester.class);
        EventBus eventBus = injector.getInstance(EventBus.class);

        harvester.execute(null);
        assertEquals(ExecutionSubscriber.DELIVERIES.get(), 1,
            "The scoped subscriber must receive events during its owner execution");

        eventBus.post("after-execution");
        assertEquals(ExecutionSubscriber.DELIVERIES.get(), 1,
            "The type listener must retire the scoped subscriber when the interceptor exits");
    }

    @Test
    public void executionScopeValidatesOwnerAndRegistrationState() {
        ExecutionScopeContext scope = new ExecutionScopeContext();
        try {
            scope.begin(null);
            fail("A scope must reject a missing Harvester owner");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            scope.getHarvester();
            fail("An unstarted scope must not expose an owner");
        } catch (IllegalStateException expected) {
            // Expected.
        }

        ExecutionSubscriber subscriber = new ExecutionSubscriber();
        com.google.common.eventbus.EventBus eventBus = new com.google.common.eventbus.EventBus();
        try {
            scope.register(null, subscriber);
            fail("A scope must reject a missing EventBus");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            scope.register(eventBus, subscriber);
            fail("A scope must reject registration before begin");
        } catch (IllegalStateException expected) {
            // Expected.
        }

        scope.begin(mock(Harvester.class));
        scope.register(eventBus, subscriber);
        scope.register(eventBus, subscriber);
        eventBus.post("one-registration");
        assertEquals(subscriber.events.get(), 1,
            "Registering the same subscriber twice must not duplicate delivery");
        scope.close();
    }

    @Test
    public void executionSubscriberIsRetiredWhenItsScopeCloses() {
        com.google.common.eventbus.EventBus eventBus = new com.google.common.eventbus.EventBus();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(mock(Harvester.class));
        ExecutionSubscriber subscriber = new ExecutionSubscriber();

        coordinator.registerExecutionSubscriber(subscriber, scope);
        eventBus.post("during-execution");
        assertEquals(subscriber.events.get(), 1);
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0,
            "Execution subscribers must not be retained as runtime registrations");

        scope.close();
        eventBus.post("after-execution");
        assertEquals(subscriber.events.get(), 1,
            "Closing the execution scope must unregister its subscriber");
        scope.close();
    }

    @Test
    public void failedExecutionUnregistrationCanBeRetried() {
        ExecutionSubscriber subscriber = new ExecutionSubscriber();
        AtomicBoolean failFirstUnregister = new AtomicBoolean(true);
        com.google.common.eventbus.EventBus eventBus = new com.google.common.eventbus.EventBus() {
            @Override
            public void unregister(Object candidate) {
                if (candidate == subscriber && failFirstUnregister.compareAndSet(true, false)) {
                    throw new IllegalStateException("temporary unregister failure");
                }
                super.unregister(candidate);
            }
        };
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(mock(Harvester.class));
        scope.register(eventBus, subscriber);

        try {
            scope.close();
            fail("First unregistration failure must be observable");
        } catch (IllegalStateException expected) {
            // The scope remains closed but retains the failed registration for retry.
        }
        eventBus.post("still-registered-until-retry");
        assertEquals(subscriber.events.get(), 1);

        scope.close();
        eventBus.post("after-retry");
        assertEquals(subscriber.events.get(), 1);
    }

    @Test
    public void serviceShutdownRetiresOnlyItsRuntimeRegistrations() throws Exception {
        Injector first = Guice.createInjector(new ScraperModule("target"));
        Injector second = Guice.createInjector(new ScraperModule("target"));

        Subscriber firstSubscriber = first.getInstance(Subscriber.class);
        Subscriber secondSubscriber = second.getInstance(Subscriber.class);
        Listener firstListener = first.getInstance(Listener.class);
        Listener secondListener = second.getInstance(Listener.class);

        WebHarvestService firstService = first.getInstance(WebHarvestService.class);
        WebHarvestService secondService = second.getInstance(WebHarvestService.class);
        firstService.shutdown();

        first.getInstance(com.google.common.eventbus.EventBus.class).post("after-close");
        second.getInstance(com.google.common.eventbus.EventBus.class).post("still-open");

        ScrapingInterceptor.ScrapingAwareHelper firstHelper =
            first.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class);
        ScrapingInterceptor.ScrapingAwareHelper secondHelper =
            second.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class);
        Harvester harvester = mock(Harvester.class);
        firstHelper.onBeforeScraping(harvester);
        secondHelper.onBeforeScraping(harvester);
        firstHelper.onAfterScraping(harvester);
        secondHelper.onAfterScraping(harvester);

        assertEquals(firstSubscriber.events.get(), 0,
            "Closing runtime A must unregister its EventBus subscriber");
        assertEquals(secondSubscriber.events.get(), 1,
            "Closing runtime A must not unregister runtime B's subscriber");
        assertEquals(firstListener.before.get(), 0,
            "Closing runtime A must remove its ScrapingAware listener");
        assertEquals(firstListener.after.get(), 0);
        assertEquals(secondListener.before.get(), 1);
        assertEquals(secondListener.after.get(), 1);

        secondService.shutdown();
    }

    @Test
    public void registrationRacingCloseIsEitherRetiredOrRejected() throws InterruptedException {
        com.google.common.eventbus.EventBus eventBus = new com.google.common.eventbus.EventBus();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        Subscriber subscriber = new Subscriber();
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> registrationFailure = new AtomicReference<Throwable>();

        Thread registration = new Thread(() -> {
            try {
                start.await();
                coordinator.registerSubscriber(subscriber);
            } catch (IllegalStateException closed) {
                // Close won admission; rejection is the other valid race outcome.
            } catch (Throwable failure) {
                registrationFailure.set(failure);
            }
        });
        Thread retirement = new Thread(() -> {
            try {
                start.await();
                coordinator.close();
            } catch (Throwable failure) {
                registrationFailure.set(failure);
            }
        });

        registration.start();
        retirement.start();
        start.countDown();
        registration.join(TimeUnit.SECONDS.toMillis(5));
        retirement.join(TimeUnit.SECONDS.toMillis(5));

        assertFalse(registration.isAlive(), "Registration race must terminate");
        assertFalse(retirement.isAlive(), "Retirement race must terminate");
        assertNull(registrationFailure.get());
        eventBus.post("after-race");
        assertEquals(subscriber.events.get(), 0,
            "A registration admitted before close must be retired; a later one rejected");
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
    }

    @Test
    public void fatalUnregisterFailureDoesNotSkipOtherRegistrationsAndCanBeRetried() {
        final Subscriber retained = new Subscriber();
        final Subscriber retired = new Subscriber();
        final AtomicBoolean failFirstUnregister = new AtomicBoolean(true);
        final AssertionError fatalFailure = new AssertionError("fatal unregister failure");
        com.google.common.eventbus.EventBus eventBus = new com.google.common.eventbus.EventBus() {
            @Override
            public void unregister(Object subscriber) {
                if (subscriber == retained && failFirstUnregister.compareAndSet(true, false)) {
                    throw fatalFailure;
                }
                super.unregister(subscriber);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        coordinator.registerSubscriber(retained);
        coordinator.registerSubscriber(retired);

        try {
            coordinator.close();
            fail("The first fatal unregister failure must remain observable");
        } catch (AssertionError actual) {
            assertSame(actual, fatalFailure);
        }

        assertEquals(coordinator.getSubscriberRegistrationCount(), 1,
            "Only the registration whose unregister failed should remain retained");
        eventBus.post("after-first-close");
        assertEquals(retained.events.get(), 1,
            "The failed registration remains available for retry");
        assertEquals(retired.events.get(), 0,
            "A later registration must still be retired after the fatal failure");

        coordinator.close();
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
        eventBus.post("after-retry");
        assertEquals(retained.events.get(), 1,
            "A later close must retry and retire the failed registration");
    }

    @Test
    public void closePromotesFatalFailureAndAggregatesDistinctFailuresWithoutSelfSuppression() {
        final RuntimeException ordinaryFailure = new IllegalStateException("ordinary unregister failure");
        final AssertionError fatalFailure = new AssertionError("fatal unregister failure");
        final AssertionError laterFatalFailure = new AssertionError("later fatal unregister failure");
        final AtomicInteger unregisterCalls = new AtomicInteger();
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                switch (unregisterCalls.incrementAndGet()) {
                    case 1:
                        throw ordinaryFailure;
                    case 2:
                        throw fatalFailure;
                    case 3:
                        throw laterFatalFailure;
                    case 4:
                        throw fatalFailure;
                    default:
                        super.unregister(subscriber);
                }
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus, new ScrapingInterceptor.ScrapingAwareHelper());
        coordinator.registerSubscriber(new Subscriber());
        coordinator.registerSubscriber(new Subscriber());
        coordinator.registerSubscriber(new Subscriber());
        coordinator.registerSubscriber(new Subscriber());

        try {
            coordinator.close();
            fail("A fatal unregister failure must remain the primary failure");
        } catch (AssertionError actual) {
            assertSame(actual, fatalFailure);
            assertEquals(actual.getSuppressed().length, 2,
                "Distinct failures must be retained while the same fatal instance is not self-suppressed");
            assertSame(actual.getSuppressed()[0], ordinaryFailure);
            assertSame(actual.getSuppressed()[1], laterFatalFailure);
        }

        assertEquals(unregisterCalls.get(), 4,
            "Retirement must attempt every registration after ordinary and fatal failures");
        assertEquals(coordinator.getSubscriberRegistrationCount(), 4,
            "Failed registrations must remain tracked for a later retry");
    }

    @Test
    public void retiringOneRuntimeLeavesAnotherRuntimeOnSharedEventBusAndResourcesAlive() {
        EventBus sharedEventBus = new EventBus();
        RuntimeRegistrationCoordinator runtimeA =
            new RuntimeRegistrationCoordinator(sharedEventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        RuntimeRegistrationCoordinator runtimeB =
            new RuntimeRegistrationCoordinator(sharedEventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        RuntimeResourceManager resourcesA = new RuntimeResourceManager();
        RuntimeResourceManager resourcesB = new RuntimeResourceManager();
        Subscriber subscriberA = new Subscriber();
        Subscriber subscriberB = new Subscriber();
        AtomicBoolean resourceAClosed = new AtomicBoolean(false);
        AtomicBoolean resourceBClosed = new AtomicBoolean(false);

        runtimeA.registerSubscriber(subscriberA);
        runtimeB.registerSubscriber(subscriberB);
        resourcesA.register("runtime-a/resource", () -> resourceAClosed.set(true));
        resourcesB.register("runtime-b/resource", () -> resourceBClosed.set(true));

        runtimeA.close();
        resourcesA.close();
        sharedEventBus.post("runtime-b-still-active");

        assertEquals(subscriberA.events.get(), 0);
        assertEquals(subscriberB.events.get(), 1);
        assertTrue(resourceAClosed.get());
        assertFalse(resourceBClosed.get());
        assertEquals(resourcesB.getRegisteredCount(), 1);

        runtimeB.close();
        resourcesB.close();
        assertTrue(resourceBClosed.get());
    }

    @Test
    public void closeAttemptsEverySubscriberAndPromotesFatalFailureOverRuntimeFailures() {
        final RuntimeException firstRuntimeFailure =
            new RuntimeException("first runtime unregister failure");
        final AssertionError fatalFailure = new AssertionError("fatal unregister failure");
        final RuntimeException laterRuntimeFailure =
            new RuntimeException("later runtime unregister failure");
        final Object firstRuntimeSubscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                // No-op.
            }
        };
        final Object fatalSubscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                // No-op.
            }
        };
        final Object laterRuntimeSubscriber = new Object() {
            @Subscribe
            public void onEvent(String event) {
                // No-op.
            }
        };
        AtomicInteger unregisterAttempts = new AtomicInteger();
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                int attempt = unregisterAttempts.incrementAndGet();
                if (attempt == 1) {
                    throw firstRuntimeFailure;
                }
                if (attempt == 2) {
                    throw fatalFailure;
                }
                if (attempt == 3) {
                    throw laterRuntimeFailure;
                }
                super.unregister(subscriber);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        coordinator.registerSubscriber(firstRuntimeSubscriber);
        coordinator.registerSubscriber(fatalSubscriber);
        coordinator.registerSubscriber(laterRuntimeSubscriber);

        try {
            coordinator.close();
            fail("A fatal unregister failure must remain the primary close outcome");
        } catch (AssertionError actual) {
            assertSame(actual, fatalFailure);
            assertEquals(actual.getSuppressed().length, 2,
                "All ordinary unregister failures must be retained on the fatal primary failure");
            boolean firstFailureRetained = false;
            boolean laterFailureRetained = false;
            for (Throwable suppressed : actual.getSuppressed()) {
                firstFailureRetained |= suppressed == firstRuntimeFailure;
                laterFailureRetained |= suppressed == laterRuntimeFailure;
            }
            assertTrue(firstFailureRetained);
            assertTrue(laterFailureRetained);
        }

        assertEquals(coordinator.getSubscriberRegistrationCount(), 3,
            "Every failed registration must remain tracked for a later retry");
    }

    @Test
    public void runtimeUnregisterCallbacksRunOutsideCoordinatorMonitor() {
        AtomicReference<RuntimeRegistrationCoordinator> coordinatorRef = new AtomicReference<>();
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                Thread observer = new Thread(() ->
                    coordinatorRef.get().getSubscriberRegistrationCount());
                observer.setDaemon(true);
                observer.start();
                try {
                    observer.join(1000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                assertFalse(observer.isAlive(),
                    "EventBus unregistration must not run while the coordinator monitor is held");

                Thread reentrantClose = new Thread(() -> coordinatorRef.get().close());
                reentrantClose.setDaemon(true);
                reentrantClose.start();
                try {
                    reentrantClose.join(1000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                assertFalse(reentrantClose.isAlive(),
                    "Reentrant close must not wait on a lock held by unregistration");
                super.unregister(subscriber);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        coordinatorRef.set(coordinator);
        coordinator.registerSubscriber(new Subscriber());

        coordinator.close();

        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
    }

    @Test
    public void closeAsyncStageCannotBeCompletedOrCancelledByCaller() throws Exception {
        CountDownLatch unregisterStarted = new CountDownLatch(1);
        CountDownLatch releaseUnregister = new CountDownLatch(1);
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                unregisterStarted.countDown();
                try {
                    if (!releaseUnregister.await(2, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release test unregister");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Test unregister was interrupted", interrupted);
                }
                super.unregister(subscriber);
            }
        };
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        coordinator.registerSubscriber(new Subscriber());

        try {
            java.util.concurrent.CompletionStage<Void> exposed = coordinator.closeAsync();
            assertTrue(unregisterStarted.await(2, TimeUnit.SECONDS),
                "Asynchronous retirement must reach the controlled unregister");

            java.util.concurrent.CompletableFuture<Void> completionView = exposed.toCompletableFuture();
            java.util.concurrent.CompletableFuture<Void> cancellationView =
                coordinator.closeAsync().toCompletableFuture();
            assertTrue(completionView.complete(null),
                "The caller-owned CompletableFuture view should be independently completable");
            assertTrue(cancellationView.cancel(true),
                "The caller-owned CompletableFuture view should be independently cancellable");

            java.util.concurrent.CompletableFuture<Void> internalView =
                coordinator.closeAsync().toCompletableFuture();
            assertFalse(internalView.isDone(),
                "Mutating returned stages must not report registration retirement before unregister completes");
            assertEquals(coordinator.getSubscriberRegistrationCount(), 1);

            releaseUnregister.countDown();
            internalView.get(2, TimeUnit.SECONDS);
            assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
        } finally {
            releaseUnregister.countDown();
        }
    }

    @Test
    public void closeIsIdempotentAndRejectsNewRegistrations() {
        com.google.common.eventbus.EventBus eventBus = new com.google.common.eventbus.EventBus();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(eventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        Subscriber subscriber = new Subscriber();

        coordinator.registerSubscriber(subscriber);
        coordinator.close();
        coordinator.close();

        boolean rejected = false;
        try {
            coordinator.registerSubscriber(new Subscriber());
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        assertTrue(rejected, "Registration after close must be rejected");
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
    }

    @Test
    public void runtimePortSubscriptionIsRetiredWithoutClosingHostEventBus() {
        EventBus hostEventBus = new EventBus();
        RuntimeRegistrationCoordinator coordinator =
            new RuntimeRegistrationCoordinator(hostEventBus,
                new ScrapingInterceptor.ScrapingAwareHelper());
        Subscriber hostSubscriber = new Subscriber();
        hostEventBus.register(hostSubscriber);

        GuavaEventBusRuntimeEventPort borrowedPort =
            GuavaEventBusRuntimeEventPort.borrow(hostEventBus);
        AtomicInteger portDeliveries = new AtomicInteger();
        RuntimeEventSubscription subscription = borrowedPort.subscribe(
            String.class, event -> portDeliveries.incrementAndGet());
        coordinator.registerSubscription(subscription);

        hostEventBus.post("before-retirement");
        assertEquals(portDeliveries.get(), 1);
        assertEquals(hostSubscriber.events.get(), 1);
        assertEquals(coordinator.getSubscriptionRegistrationCount(), 1);

        coordinator.close();

        hostEventBus.post("after-retirement");
        assertEquals(portDeliveries.get(), 1,
            "Retiring the runtime must detach its exact RuntimeEventPort bridge");
        assertEquals(hostSubscriber.events.get(), 2,
            "Retiring a borrowed subscription must leave the host EventBus usable");
        assertEquals(coordinator.getSubscriptionRegistrationCount(), 0);

        borrowedPort.close();
        hostEventBus.post("after-adapter-close");
        assertEquals(hostSubscriber.events.get(), 3,
            "Closing the borrowed adapter must not close the host-owned EventBus");
    }

    @Test
    public void validatesRegistrationInputsAndDeduplicatesRuntimeRegistrations() {
        try {
            new RuntimeRegistrationCoordinator(null, new ScrapingInterceptor.ScrapingAwareHelper());
            fail("A null EventBus must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Runtime registration dependencies are required");
        }
        try {
            new RuntimeRegistrationCoordinator(new EventBus(), null);
            fail("A null ScrapingAwareHelper must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Runtime registration dependencies are required");
        }

        RuntimeRegistrationCoordinator coordinator = new RuntimeRegistrationCoordinator(
            new EventBus(), new ScrapingInterceptor.ScrapingAwareHelper());

        try {
            coordinator.registerExecutionSubscriber(null, new ExecutionScopeContext());
            fail("A null execution subscriber must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Subscriber and execution scope are required");
        }
        try {
            coordinator.registerExecutionSubscriber(new Subscriber(), null);
            fail("A null execution scope must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Subscriber and execution scope are required");
        }
        try {
            coordinator.registerSubscriber(null);
            fail("A null runtime subscriber must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Subscriber is required");
        }

        Subscriber subscriber = new Subscriber();
        coordinator.registerSubscriber(subscriber);
        coordinator.registerSubscriber(subscriber);
        assertEquals(coordinator.getSubscriberRegistrationCount(), 1,
            "The same subscriber identity must be registered only once");

        try {
            coordinator.registerSubscription(null);
            fail("A null runtime-port subscription must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Runtime event subscription is required");
        }
        try {
            coordinator.registerScrapingAware(null);
            fail("A null ScrapingAware listener must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "ScrapingAware listener is required");
        }

        Listener listener = new Listener();
        coordinator.registerScrapingAware(listener);
        coordinator.registerScrapingAware(listener);
        assertEquals(coordinator.getScrapingAwareRegistrationCount(), 1,
            "The same listener identity must be registered only once");
        coordinator.close();
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0);
        assertEquals(coordinator.getScrapingAwareRegistrationCount(), 0);
    }

    @Test
    public void closePreservesRuntimeRetirementFailureAsCause() {
        IllegalStateException retirementFailure = new IllegalStateException("runtime unregister failed");
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                throw retirementFailure;
            }
        };
        RuntimeRegistrationCoordinator coordinator = new RuntimeRegistrationCoordinator(
            eventBus, new ScrapingInterceptor.ScrapingAwareHelper());
        coordinator.registerSubscriber(new Subscriber());

        try {
            coordinator.close();
            fail("A runtime retirement failure must remain observable");
        } catch (IllegalStateException actual) {
            assertEquals(actual.getMessage(), "One or more runtime registrations could not be retired");
            assertSame(actual.getCause(), retirementFailure);
        }
    }

}
