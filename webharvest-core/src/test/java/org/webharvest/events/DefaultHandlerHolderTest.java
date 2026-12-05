package org.webharvest.events;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.AlreadyBoundException;
import org.webharvest.Harvester;
import org.webharvest.Registry;
import org.webharvest.ScrapingAware;
import org.webharvest.ioc.GuavaEventBusRuntimeEventPort;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.composition.RuntimeEventSubscriptionRegistry;

import com.google.common.eventbus.EventBus;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Provider;

/** Tests runtime-wide registration and Harvester-scoped event routing. */
public class DefaultHandlerHolderTest {

    static class TestHarvesterEvent implements HarvesterEvent {
        private final Harvester harvester;
        private final long executionGeneration;

        TestHarvesterEvent(Harvester harvester) {
            this(harvester, -1L);
        }

        TestHarvesterEvent(Harvester harvester, long executionGeneration) {
            this.harvester = harvester;
            this.executionGeneration = executionGeneration;
        }

        @Override
        public Harvester getHarvester() {
            return harvester;
        }

        @Override
        public long getExecutionGeneration() {
            return executionGeneration;
        }
    }

    static class OtherHarvesterEvent implements HarvesterEvent {
        private final Harvester harvester;

        OtherHarvesterEvent(Harvester harvester) {
            this.harvester = harvester;
        }

        @Override
        public Harvester getHarvester() {
            return harvester;
        }
    }

    static class RecordingHandler implements EventHandler<TestHarvesterEvent> {
        private final AtomicInteger calls = new AtomicInteger();

        @Override
        @com.google.common.eventbus.Subscribe
        public void handle(TestHarvesterEvent event) {
            calls.incrementAndGet();
        }
    }

    private DefaultHandlerHolder holder;
    private Registry<Harvester, RuntimeEventPort> registry;
    private Provider<RuntimeEventPort> provider;
    private RuntimeEventPort eventPort;
    private RuntimeEventSubscriptionRegistry registrationCoordinator;
    private RuntimeEventSubscription subscription;

    @BeforeMethod
    @SuppressWarnings("unchecked")
    public void setUp() {
        registry = mock(Registry.class);
        provider = mock(Provider.class);
        eventPort = mock(RuntimeEventPort.class);
        when(provider.get()).thenReturn(eventPort);
        subscription = mock(RuntimeEventSubscription.class);
        when(eventPort.subscribe(eq(HarvesterEvent.class), any())).thenReturn(subscription);
        registrationCoordinator = mock(RuntimeEventSubscriptionRegistry.class);
        holder = new DefaultHandlerHolder(registry, provider, registrationCoordinator);
        verify(registrationCoordinator).registerSubscription(subscription);
    }


    @Test
    public void rejectedRuntimeOwnershipClosesNewSubscription() {
        RuntimeEventSubscription rejectedSubscription = mock(RuntimeEventSubscription.class);
        when(eventPort.subscribe(eq(HarvesterEvent.class), any())).thenReturn(rejectedSubscription);
        doThrow(new IllegalStateException("runtime is closing"))
            .when(registrationCoordinator).registerSubscription(rejectedSubscription);

        try {
            new DefaultHandlerHolder(registry, provider, registrationCoordinator);
            fail("A closing runtime must reject new subscriptions");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "runtime is closing");
        }

        verify(rejectedSubscription).close();
    }

    @Test
    public void registerRetainsHandlerWithoutPerSessionPortPublication() {
        RecordingHandler handler = new RecordingHandler();
        clearInvocations(eventPort);
        holder.register(handler);

        verifyNoInteractions(eventPort);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void registerRejectsNullHandler() {
        holder.register(null);
    }

    @Test
    public void beforeScrapingBindsHarvesterToSharedRuntimePort() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);

        holder.onBeforeScraping(harvester);

        verify(provider, atLeastOnce()).get();
        verify(registry).bind(harvester, eventPort);
        verify(eventPort, never()).publish(any());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void beforeScrapingRejectsNullHarvester() {
        holder.onBeforeScraping(null);
    }

    @Test
    public void teardownDuringRegistryBindPreventsRouteActivation() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        doAnswer(invocation -> {
            holder.onAfterScraping(harvester);
            return null;
        }).when(registry).bind(harvester, eventPort);

        try {
            holder.onBeforeScraping(harvester);
            fail("A route closed during registry binding must not activate");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed while it was being bound"));
        }
        verify(registry).unbind(harvester);
    }

    @Test
    public void beforeScrapingWrapsDuplicateHarvesterBinding() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        doThrow(new AlreadyBoundException("duplicate")).when(registry).bind(harvester, eventPort);

        try {
            holder.onBeforeScraping(harvester);
            fail("Expected duplicate binding failure");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already has an active event route"));
        }
    }

    @Test
    public void afterScrapingUnbindsOnlyTheHarvesterRoute() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);

        holder.onAfterScraping(harvester);

        verify(registry).bind(harvester, eventPort);
        verify(registry).lookup(harvester);
        verify(registry).unbind(harvester);
        verify(eventPort, never()).publish(any());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void afterScrapingRejectsNullHarvester() {
        holder.onAfterScraping(null);
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void afterScrapingRejectsUnknownHarvester() {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(null);

        holder.onAfterScraping(harvester);
    }

    @Test
    public void dispatchesOnlyMatchingEventTypesForActiveHarvesterRoutes() {
        Harvester first = mock(Harvester.class);
        Harvester second = mock(Harvester.class);
        RecordingHandler handler = new RecordingHandler();
        holder.register(handler);
        when(registry.lookup(first)).thenReturn(eventPort);
        when(registry.lookup(second)).thenReturn(eventPort);
        holder.onBeforeScraping(first);
        holder.onBeforeScraping(second);

        holder.onHarvesterEvent(new TestHarvesterEvent(first));
        holder.onHarvesterEvent(new OtherHarvesterEvent(first));
        holder.onHarvesterEvent(new TestHarvesterEvent(second));

        assertEquals(handler.calls.get(), 2,
            "Only matching event types on active harvester routes should be dispatched");

        holder.onAfterScraping(first);
        doReturn(null).when(registry).lookup(first);
        holder.onHarvesterEvent(new TestHarvesterEvent(first));
        holder.onHarvesterEvent(new TestHarvesterEvent(second));
        assertEquals(handler.calls.get(), 3,
            "Ending one session route must not disable another active session");
    }

    @Test
    public void reusedHarvesterRejectsDelayedEventsFromPreviousGeneration() {
        Harvester harvester = mock(Harvester.class);
        when(harvester.getExecutionGeneration()).thenReturn(1L, 2L);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        RecordingHandler handler = new RecordingHandler();
        holder.register(handler);

        holder.onBeforeScraping(harvester);
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester, 1L));
        holder.onAfterScraping(harvester);

        holder.onBeforeScraping(harvester);
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester, 1L));
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester, 2L));

        assertEquals(handler.calls.get(), 2,
            "The previous generation event must be rejected while the current generation is admitted");
        holder.onAfterScraping(harvester);
    }

    @Test
    public void generationAwareRouteRejectsLegacyEventsWithoutGeneration() {
        Harvester harvester = mock(Harvester.class);
        when(harvester.getExecutionGeneration()).thenReturn(7L);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        RecordingHandler handler = new RecordingHandler();
        holder.register(handler);

        holder.onBeforeScraping(harvester);
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester));

        assertEquals(handler.calls.get(), 0,
            "An event without an execution token must fail closed for generation-aware Harvesters");
        holder.onAfterScraping(harvester);
    }

    @Test
    public void sharedEventPortPublishDispatchesThroughHarvesterRoute() {
        EventBus sharedBus = new EventBus();
        RuntimeEventPort sharedPort = GuavaEventBusRuntimeEventPort.borrow(sharedBus);
        DefaultHandlerHolder dispatcher = new DefaultHandlerHolder(registry, () -> sharedPort, mock(RuntimeEventSubscriptionRegistry.class));

        Harvester harvester = mock(Harvester.class);
        RecordingHandler handler = new RecordingHandler();
        dispatcher.register(handler);
        when(registry.lookup(harvester)).thenReturn(sharedPort);
        dispatcher.onBeforeScraping(harvester);

        sharedPort.publish(new TestHarvesterEvent(harvester));

        assertEquals(handler.calls.get(), 1,
            "The shared RuntimeEventPort must dispatch through the active Harvester route");
    }

    @Test
    public void guiceSubscribesDispatcherOnItsOwnRuntimeEventPort() throws AlreadyBoundException {
        Injector injector = Guice.createInjector(new ScraperModule("target"));
        RuntimeEventPort runtimePort = injector.getInstance(RuntimeEventPort.class);
        HandlerHolder injectedHolder = injector.getInstance(HandlerHolder.class);
        Harvester harvester = mock(Harvester.class);
        RecordingHandler handler = new RecordingHandler();
        injectedHolder.register(handler);
        ((ScrapingAware) injectedHolder).onBeforeScraping(harvester);

        runtimePort.publish(new TestHarvesterEvent(harvester));

        assertEquals(handler.calls.get(), 1,
            "DefaultHandlerHolder must subscribe through this injector's RuntimeEventPort");
    }

    @Test
    public void continuesDispatchAndAggregatesHandlerFailures() {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);
        RuntimeException firstFailure = new IllegalStateException("first");
        RuntimeException secondFailure = new IllegalArgumentException("second");
        AtomicInteger laterCalls = new AtomicInteger();

        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                throw firstFailure;
            }
        });
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                throw secondFailure;
            }
        });
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                laterCalls.incrementAndGet();
            }
        });

        try {
            holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
            fail("Expected aggregated handler failure");
        } catch (RuntimeException actual) {
            assertSame(actual, firstFailure);
            assertEquals(actual.getSuppressed().length, 1);
            assertSame(actual.getSuppressed()[0], secondFailure);
        }
        assertEquals(laterCalls.get(), 1);
    }

    @Test
    public void sameHandlerMayReceiveEventsFromIndependentSessionsConcurrently()
        throws InterruptedException {
        Harvester first = mock(Harvester.class);
        Harvester second = mock(Harvester.class);
        EventBus sharedBus = new EventBus();
        RuntimeEventPort sharedPort = GuavaEventBusRuntimeEventPort.borrow(sharedBus);
        DefaultHandlerHolder dispatcher =
            new DefaultHandlerHolder(registry, () -> sharedPort, mock(RuntimeEventSubscriptionRegistry.class));
        when(registry.lookup(first)).thenReturn(sharedPort);
        when(registry.lookup(second)).thenReturn(sharedPort);
        dispatcher.onBeforeScraping(first);
        dispatcher.onBeforeScraping(second);
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximum = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        dispatcher.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                int current = active.incrementAndGet();
                maximum.accumulateAndGet(current, Math::max);
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                } finally {
                    active.decrementAndGet();
                }
            }
        });

        Thread one = new Thread(() -> publish(sharedPort, new TestHarvesterEvent(first), failure));
        Thread two = new Thread(() -> publish(sharedPort, new TestHarvesterEvent(second), failure));
        one.start();
        two.start();
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS),
                "Both sessions should dispatch concurrently to the shared handler");
        } finally {
            release.countDown();
        }
        one.join(5000);
        two.join(5000);

        assertFalse(one.isAlive());
        assertFalse(two.isAlive());
        assertNull(failure.get());
        assertEquals(maximum.get(), 2);
    }


    @Test
    public void closesRouteAdmissionBeforeUnbindAndDrainsExistingDispatchLeases()
        throws InterruptedException {
        EventBus sharedBus = new EventBus();
        RuntimeEventPort sharedPort = GuavaEventBusRuntimeEventPort.borrow(sharedBus);
        DefaultHandlerHolder dispatcher = new DefaultHandlerHolder(registry, () -> sharedPort, mock(RuntimeEventSubscriptionRegistry.class));
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(sharedPort);
        dispatcher.onBeforeScraping(harvester);

        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        dispatcher.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                calls.incrementAndGet();
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
            }
        });

        Thread admittedDispatch = new Thread(
            () -> sharedPort.publish(new TestHarvesterEvent(harvester)));
        admittedDispatch.start();
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            dispatcher.onAfterScraping(harvester);

            // The old route remains reserved while its admitted callback drains,
            // but no new callback can acquire a dispatch lease after close.
            sharedPort.publish(new TestHarvesterEvent(harvester));
            assertEquals(calls.get(), 1);
        } finally {
            release.countDown();
        }
        admittedDispatch.join(5000);
        assertFalse(admittedDispatch.isAlive());

        // Once the final lease drains, the same Harvester may start a new route.
        dispatcher.onBeforeScraping(harvester);
        dispatcher.onAfterScraping(harvester);
    }

    @Test
    public void dispatchThatLookedUpRouteBeforeTeardownCannotAcquireAfterClose()
        throws InterruptedException {
        EventBus sharedBus = new EventBus();
        RuntimeEventPort sharedPort = GuavaEventBusRuntimeEventPort.borrow(sharedBus);
        DefaultHandlerHolder dispatcher = new DefaultHandlerHolder(registry, () -> sharedPort, mock(RuntimeEventSubscriptionRegistry.class));
        Harvester harvester = mock(Harvester.class);
        dispatcher.onBeforeScraping(harvester);

        CountDownLatch lookupEntered = new CountDownLatch(1);
        CountDownLatch releaseLookup = new CountDownLatch(1);
        AtomicBoolean blockFirstLookup = new AtomicBoolean(true);
        when(registry.lookup(harvester)).thenAnswer(invocation -> {
            if (blockFirstLookup.compareAndSet(true, false)) {
                lookupEntered.countDown();
                releaseLookup.await();
            }
            return sharedPort;
        });

        AtomicInteger calls = new AtomicInteger();
        dispatcher.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                calls.incrementAndGet();
            }
        });

        Thread dispatch = new Thread(() -> dispatcher.onHarvesterEvent(new TestHarvesterEvent(harvester)));
        dispatch.start();
        try {
            assertTrue(lookupEntered.await(5, TimeUnit.SECONDS));
            dispatcher.onAfterScraping(harvester);
        } finally {
            releaseLookup.countDown();
        }
        dispatch.join(5000);

        assertFalse(dispatch.isAlive());
        assertEquals(calls.get(), 0,
            "A dispatch that only observed the route before teardown must be rejected after admission closes");
    }


    @Test
    public void doesNotAdmitEventsUntilRegistryBindingHasSucceeded()
        throws AlreadyBoundException, InterruptedException {
        EventBus sharedBus = new EventBus();
        RuntimeEventPort sharedPort = GuavaEventBusRuntimeEventPort.borrow(sharedBus);
        DefaultHandlerHolder dispatcher = new DefaultHandlerHolder(registry, () -> sharedPort, mock(RuntimeEventSubscriptionRegistry.class));
        Harvester harvester = mock(Harvester.class);
        RecordingHandler handler = new RecordingHandler();
        dispatcher.register(handler);
        when(registry.lookup(harvester)).thenReturn(sharedPort);

        CountDownLatch bindEntered = new CountDownLatch(1);
        CountDownLatch releaseBind = new CountDownLatch(1);
        AtomicReference<Throwable> bindFailure = new AtomicReference<>();
        doAnswer(invocation -> {
            bindEntered.countDown();
            if (!releaseBind.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to release registry bind");
            }
            throw new AlreadyBoundException("duplicate binding");
        }).when(registry).bind(harvester, sharedPort);

        Thread binder = new Thread(() -> {
            try {
                dispatcher.onBeforeScraping(harvester);
            } catch (Throwable failure) {
                bindFailure.set(failure);
            }
        }, "harvester-route-bind");

        binder.start();
        try {
            assertTrue(bindEntered.await(5, TimeUnit.SECONDS),
                "Registry binding should be held while the route is still STARTING");

            // Simulate a registry mapping that already points at this shared port.
            // A route visible in STARTING state must not dispatch through it.
            dispatcher.onHarvesterEvent(new TestHarvesterEvent(harvester));
            assertEquals(handler.calls.get(), 0,
                "Events must not be admitted before this route's registry bind succeeds");
        } finally {
            releaseBind.countDown();
            binder.join(5000);
        }

        assertFalse(binder.isAlive());
        assertTrue(bindFailure.get() instanceof IllegalStateException);
        assertEquals(handler.calls.get(), 0);
        verify(registry, never()).unbind(harvester);
    }

    @Test
    public void keepsClosedRouteReservedUntilUnbindAndDispatchDrainBothComplete()
        throws AlreadyBoundException, InterruptedException {
        EventBus sharedBus = new EventBus();
        RuntimeEventPort sharedPort = GuavaEventBusRuntimeEventPort.borrow(sharedBus);
        DefaultHandlerHolder dispatcher = new DefaultHandlerHolder(registry, () -> sharedPort, mock(RuntimeEventSubscriptionRegistry.class));
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(sharedPort);
        dispatcher.onBeforeScraping(harvester);

        CountDownLatch dispatchEntered = new CountDownLatch(1);
        CountDownLatch releaseDispatch = new CountDownLatch(1);
        dispatcher.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                dispatchEntered.countDown();
                try {
                    releaseDispatch.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
            }
        });

        CountDownLatch unbindEntered = new CountDownLatch(1);
        CountDownLatch releaseUnbind = new CountDownLatch(1);
        AtomicBoolean blockFirstUnbind = new AtomicBoolean(true);
        AtomicReference<Throwable> teardownFailure = new AtomicReference<>();
        doAnswer(invocation -> {
            if (blockFirstUnbind.compareAndSet(true, false)) {
                unbindEntered.countDown();
                if (!releaseUnbind.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to release registry unbind");
                }
            }
            return null;
        }).when(registry).unbind(harvester);

        Thread dispatch = new Thread(
            () -> dispatcher.onHarvesterEvent(new TestHarvesterEvent(harvester)),
            "harvester-route-dispatch");
        Thread teardown = new Thread(() -> {
            try {
                dispatcher.onAfterScraping(harvester);
            } catch (Throwable failure) {
                teardownFailure.set(failure);
            }
        }, "harvester-route-teardown");

        dispatch.start();
        try {
            assertTrue(dispatchEntered.await(5, TimeUnit.SECONDS));
            teardown.start();
            assertTrue(unbindEntered.await(5, TimeUnit.SECONDS),
                "Teardown must close route admission before entering registry unbind");

            // Let the last admitted dispatch drain while unbind is still blocked.
            releaseDispatch.countDown();
            dispatch.join(5000);
            assertFalse(dispatch.isAlive());

            try {
                dispatcher.onBeforeScraping(harvester);
                fail("The old route must remain reserved until registry unbind returns");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("active or draining"));
            }
        } finally {
            releaseDispatch.countDown();
            releaseUnbind.countDown();
            dispatch.join(5000);
            teardown.join(5000);
        }

        assertFalse(teardown.isAlive());
        assertNull(teardownFailure.get());

        // The route is reusable only after both unbind and dispatch drain complete.
        dispatcher.onBeforeScraping(harvester);
        dispatcher.onAfterScraping(harvester);
    }

    @Test
    public void afterScrapingDoesNotUnbindARegistryEntryWithoutAnOwnedRoute() {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);

        try {
            holder.onAfterScraping(harvester);
            fail("A handler holder must not unbind a route it does not own");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("No owned event route"));
        }

        verify(registry, never()).unbind(harvester);
    }

    @Test
    public void ignoresNullEventsAndEventsWithoutAnOwnedActiveRoute() throws AlreadyBoundException {
        holder.onHarvesterEvent(null);
        holder.onHarvesterEvent(new TestHarvesterEvent(null));
        Harvester harvester = mock(Harvester.class);
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);
        doReturn(null).when(registry).lookup(harvester);
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
        verify(registry, atLeastOnce()).lookup(harvester);
    }

    @Test
    public void rejectsDuplicateRouteAndMismatchedRegistryPort() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        holder.onBeforeScraping(harvester);
        try {
            holder.onBeforeScraping(harvester);
            fail("Expected duplicate route rejection");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("active or draining"));
        }
        when(registry.lookup(harvester)).thenReturn(mock(RuntimeEventPort.class));
        try {
            holder.onAfterScraping(harvester);
            fail("Expected registry port mismatch rejection");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
        verify(registry, never()).unbind(harvester);
    }

    @Test
    public void skipsNonSubscriberHandlersAndAvoidsSelfSuppression() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            public void handle(TestHarvesterEvent event) { }
        });
        RuntimeException shared = new IllegalStateException("shared");
        for (int i = 0; i < 2; i++) {
            holder.register(new EventHandler<TestHarvesterEvent>() {
                @Override
                @com.google.common.eventbus.Subscribe
                public void handle(TestHarvesterEvent event) { throw shared; }
            });
        }
        try {
            holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
            fail("Expected handler failure");
        } catch (RuntimeException actual) {
            assertSame(actual, shared);
            assertEquals(actual.getSuppressed().length, 0);
        }
    }

    @Test
    public void rejectsSubscriberMethodsWithMultipleParameters() {
        EventHandler<TestHarvesterEvent> invalid = new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) { }
            @com.google.common.eventbus.Subscribe
            public void invalid(TestHarvesterEvent event, Object ignored) { }
        };
        try {
            holder.register(invalid);
            fail("Expected invalid subscriber signature");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("exactly one parameter"));
        }
    }

    @Test
    public void rejectsDispatchWhenRegistryPortChangesAfterRouteActivation() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);
        doReturn(mock(RuntimeEventPort.class)).when(registry).lookup(harvester);
        RecordingHandler handler = new RecordingHandler();
        holder.register(handler);
        holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
        assertEquals(handler.calls.get(), 0);
    }

    @Test
    public void rethrowsFatalHandlerErrorsAfterContinuingDispatch() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);
        AssertionError fatal = new AssertionError("fatal handler");
        AtomicInteger laterCalls = new AtomicInteger();
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) { throw fatal; }
        });
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) { laterCalls.incrementAndGet(); }
        });
        try {
            holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
            fail("Expected fatal handler error");
        } catch (AssertionError actual) {
            assertSame(actual, fatal);
        }
        assertEquals(laterCalls.get(), 1);
    }

    @Test
    public void wrapsCheckedHandlerFailuresAfterContinuingDispatch() throws AlreadyBoundException {
        Harvester harvester = mock(Harvester.class);
        when(registry.lookup(harvester)).thenReturn(eventPort);
        holder.onBeforeScraping(harvester);
        Exception checked = new Exception("checked handler failure");
        AtomicInteger laterCalls = new AtomicInteger();
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) {
                DefaultHandlerHolderTest.<RuntimeException>sneakyThrow(checked);
            }
        });
        holder.register(new EventHandler<TestHarvesterEvent>() {
            @Override
            @com.google.common.eventbus.Subscribe
            public void handle(TestHarvesterEvent event) { laterCalls.incrementAndGet(); }
        });
        try {
            holder.onHarvesterEvent(new TestHarvesterEvent(harvester));
            fail("Expected checked handler failure to be wrapped");
        } catch (IllegalStateException actual) {
            assertSame(actual.getCause(), checked);
        }
        assertEquals(laterCalls.get(), 1);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void sneakyThrow(Throwable failure) throws T {
        throw (T) failure;
    }

    private static void publish(RuntimeEventPort eventPort, HarvesterEvent event,
                             AtomicReference<Throwable> failure) {
        try {
            eventPort.publish(event);
        } catch (Throwable unexpected) {
            failure.set(unexpected);
        }
    }
}
