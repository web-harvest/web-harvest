/*
 Copyright (c) 2006-2026 the original author or authors.
 */
package org.webharvest.runtime.session;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.session.events.SessionCancelledEvent;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.runtime.session.events.SessionCreatedEvent;
import org.webharvest.runtime.session.events.SessionFailedEvent;
import org.webharvest.runtime.session.events.SessionStartedEvent;

/**
 * Deterministic contract coverage for session lifecycle publication through
 * {@link RuntimeEventPort}.
 */
public class SessionRuntimeEventPortContractTest {

    @Test
    public void scraperSessionConstructorsAcceptOnlyRuntimeEventPort() {
        for (Constructor<?> constructor : ScraperSessionImpl.class.getConstructors()) {
            for (Class<?> parameterType : constructor.getParameterTypes()) {
                assertFalse(parameterType.getName().contains("EventBus"),
                    "ScraperSessionImpl must not accept Guava EventBus: " + constructor);
            }
        }
    }

    @Test
    public void scraperDoesNotRetainEventBusState() throws Exception {
        for (Field field : Scraper.class.getDeclaredFields()) {
            assertFalse(field.getType().getName().contains("EventBus"),
                "Scraper must not retain EventBus state: " + field.getName());
        }
        assertNotNullScraperWithoutEventBusArg();
    }

    @Test
    public void lifecyclePublishesExactOrderAndExactlyOnceCreation() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        List<Class<?>> order = new ArrayList<Class<?>>();
        port.subscribe(Object.class, event -> order.add(event.getClass()));

        ScraperSessionImpl session = new ScraperSessionImpl(
            "order-session", "client", mock(Config.class), port);
        session.publishCreatedEvent();
        session.publishCreatedEvent();

        DynamicScopeContext context = mock(DynamicScopeContext.class);
        session.markRunning(context);
        session.markCompleted();

        assertEquals(order, List.of(
            SessionCreatedEvent.class,
            SessionStartedEvent.class,
            SessionCompletedEvent.class));
    }

    @Test
    public void listenerFailureDoesNotPreventRemainingListenersOrTerminalState() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        AtomicInteger deliveries = new AtomicInteger();
        port.subscribe(SessionCompletedEvent.class, event -> {
            deliveries.incrementAndGet();
            throw new IllegalStateException("first listener failed");
        });
        port.subscribe(SessionCompletedEvent.class, event -> deliveries.incrementAndGet());

        ScraperSessionImpl session = new ScraperSessionImpl(
            "listener-session", null, mock(Config.class), port);
        session.markRunning(mock(DynamicScopeContext.class));
        session.markCompleted();

        assertEquals(deliveries.get(), 2);
        assertEquals(session.getStatus(), SessionStatus.COMPLETED);
    }

    @Test
    public void twoIsolatedPortsDoNotCrossDeliverSessionEvents() {
        SynchronousRuntimeEventPort first = new SynchronousRuntimeEventPort();
        SynchronousRuntimeEventPort second = new SynchronousRuntimeEventPort();
        List<String> firstEvents = new ArrayList<String>();
        List<String> secondEvents = new ArrayList<String>();
        first.subscribe(SessionCreatedEvent.class, event -> firstEvents.add("created"));
        second.subscribe(SessionCreatedEvent.class, event -> secondEvents.add("created"));

        new ScraperSessionImpl("session-a", null, mock(Config.class), first);
        new ScraperSessionImpl("session-b", null, mock(Config.class), second);

        assertEquals(firstEvents, List.of("created"));
        assertEquals(secondEvents, List.of("created"));
    }

    @Test
    public void cancellationPublishesAfterTerminalCommitAndPropagatesPublishFailure() {
        RuntimeException publishFailure = new IllegalStateException("publish failed");
        RuntimeEventPort failingPort = new RuntimeEventPort() {
            private boolean open = true;

            @Override
            public void publish(Object event) {
                if (event instanceof SessionCancelledEvent) {
                    throw publishFailure;
                }
            }

            @Override
            public org.webharvest.runtime.composition.RuntimeEventSubscription subscribe(
                    Class<?> eventType,
                    org.webharvest.runtime.composition.RuntimeEventListener listener) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean isOpen() {
                return open;
            }

            @Override
            public void close() {
                open = false;
            }
        };

        ScraperSessionImpl session = new ScraperSessionImpl(
            "cancel-session", null, mock(Config.class), failingPort, 
            new ExecutionOwner("runtime", "cancel-session", 1L), false);
        try {
            session.cancel();
            fail("Publication failure must remain observable");
        } catch (IllegalStateException expected) {
            assertSame(expected, publishFailure);
        }
        assertEquals(session.getStatus(), SessionStatus.CANCELLED);
    }

    @Test
    public void failedAndCancelledLifecycleRemainDistinctOnNeutralPort() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        List<Class<?>> order = new ArrayList<Class<?>>();
        port.subscribe(Object.class, event -> order.add(event.getClass()));

        ScraperSessionImpl failed = new ScraperSessionImpl(
            "failed-session", null, mock(Config.class), port,
            new ExecutionOwner("runtime", "failed-session", 1L), false);
        failed.markRunning(mock(DynamicScopeContext.class));
        failed.markFailed(new RuntimeException("boom"));

        ScraperSessionImpl cancelled = new ScraperSessionImpl(
            "cancelled-session", null, mock(Config.class), port,
            new ExecutionOwner("runtime", "cancelled-session", 2L), false);
        cancelled.cancel();

        assertEquals(order, List.of(
            SessionStartedEvent.class,
            SessionFailedEvent.class,
            SessionCancelledEvent.class));
        assertEquals(failed.getStatus(), SessionStatus.FAILED);
        assertEquals(cancelled.getStatus(), SessionStatus.CANCELLED);
    }

    private static void assertNotNullScraperWithoutEventBusArg() {
        assertTrue(new Scraper() != null);
    }
}
