/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */

package org.webharvest.ioc;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.Harvester;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Regression tests for execution-scoped subscriber retirement. */
public class ExecutionScopeContextCloseTest {

    @Test
    public void unregistersSubscriberWhenScopeCloseHookFails() {
        EventBus eventBus = new EventBus();
        ExecutionScopeContext context = new ExecutionScopeContext();
        ThrowingScopedSubscriber subscriber = new ThrowingScopedSubscriber();

        context.begin(mock(Harvester.class));
        context.register(eventBus, subscriber);

        try {
            context.close();
            fail("Expected the scope close hook failure to be reported");
        } catch (IllegalStateException expected) {
            assertNotNull(expected.getCause());
            assertEquals(expected.getCause().getMessage(), "close hook failed");
        }

        eventBus.post("after-close");
        assertEquals(subscriber.closeCalls.get(), 1);
        assertEquals(subscriber.deliveries.get(), 0,
            "A subscriber must not receive events after successful unregistration");

        // Successful unregistration removes the registration even when its hook failed.
        // Repeated close must therefore be harmless and must not invoke the hook again.
        context.close();
        assertEquals(subscriber.closeCalls.get(), 1);
    }

    @Test
    public void retriesFailedUnregistrationAndPromotesFatalFailure() {
        EventBus eventBus = mock(EventBus.class);
        ExecutionScopeContext context = new ExecutionScopeContext();
        RuntimeException callbackFailure = new IllegalStateException("callback failed");
        AssertionError unregisterFailure = new AssertionError("unregister failed");
        ThrowOnceScopedSubscriber subscriber =
            new ThrowOnceScopedSubscriber(callbackFailure);

        context.begin(mock(Harvester.class));
        context.register(eventBus, subscriber);
        doThrow(unregisterFailure).doNothing().when(eventBus).unregister(subscriber);

        try {
            context.close();
            fail("Expected the fatal unregistration failure to be reported");
        } catch (AssertionError expected) {
            assertSame(expected, unregisterFailure);
            assertEquals(expected.getSuppressed().length, 1);
            assertSame(expected.getSuppressed()[0], callbackFailure);
        }

        // Failed unregister remains tracked; the next close retries it.
        context.close();
        context.close();
        assertEquals(subscriber.closeCalls.get(), 2);
        verify(eventBus, times(2)).unregister(subscriber);
    }

    @Test
    public void doesNotSelfSuppressWhenSubscribersShareTheSameFailure() {
        EventBus eventBus = mock(EventBus.class);
        ExecutionScopeContext context = new ExecutionScopeContext();
        RuntimeException sharedFailure = new IllegalStateException("shared failure");

        context.begin(mock(Harvester.class));
        context.register(eventBus, new SharedFailureSubscriber(sharedFailure));
        context.register(eventBus, new SharedFailureSubscriber(sharedFailure));

        try {
            context.close();
            fail("Expected the shared callback failure to be reported");
        } catch (IllegalStateException expected) {
            assertSame(expected.getCause(), sharedFailure);
            assertEquals(sharedFailure.getSuppressed().length, 0);
        }
        verify(eventBus, times(2)).unregister(org.mockito.ArgumentMatchers.any());
    }

    @Test
    public void invokesScopeCloseCallbacksWithoutHoldingRegistrationMonitor() {
        EventBus eventBus = new EventBus();
        ExecutionScopeContext context = new ExecutionScopeContext();
        AtomicBoolean acquiredMonitor = new AtomicBoolean(false);
        AtomicBoolean reentrantCloseReturned = new AtomicBoolean(false);
        context.begin(mock(Harvester.class));
        context.register(eventBus, new ExecutionScopeContext.ScopedSubscriber() {
            @Override
            public void onScopeClosed() {
                Thread observer = new Thread(() -> {
                    synchronized (context) {
                        acquiredMonitor.set(true);
                    }
                    Thread reentrantClose = new Thread(context::close);
                    reentrantClose.setDaemon(true);
                    reentrantClose.start();
                    try {
                        reentrantClose.join(1000);
                        reentrantCloseReturned.set(!reentrantClose.isAlive());
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(interrupted);
                    }
                });
                observer.setDaemon(true);
                observer.start();
                try {
                    observer.join(1000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                assertTrue(acquiredMonitor.get(),
                    "Scope callback must not hold the registration monitor");
                assertTrue(reentrantCloseReturned.get(),
                    "Reentrant close must not wait on a lock held by the callback");
            }
        });

        context.close();

        assertTrue(acquiredMonitor.get());
        assertTrue(reentrantCloseReturned.get());
    }

    @Test
    public void closesPlainSubscriberWithoutScopedCallback() {
        EventBus eventBus = mock(EventBus.class);
        ExecutionScopeContext context = new ExecutionScopeContext();
        Object subscriber = new Object();

        context.begin(mock(Harvester.class));
        context.register(eventBus, subscriber);
        context.close();

        verify(eventBus).unregister(subscriber);
    }

    private static final class ThrowingScopedSubscriber
            implements ExecutionScopeContext.ScopedSubscriber {
        private final AtomicInteger closeCalls = new AtomicInteger();
        private final AtomicInteger deliveries = new AtomicInteger();

        @Override
        public void onScopeClosed() {
            closeCalls.incrementAndGet();
            throw new IllegalStateException("close hook failed");
        }

        @Subscribe
        public void onMessage(final String message) {
            deliveries.incrementAndGet();
        }
    }

    private static final class ThrowOnceScopedSubscriber
            implements ExecutionScopeContext.ScopedSubscriber {
        private final AtomicInteger closeCalls = new AtomicInteger();
        private final RuntimeException failure;

        private ThrowOnceScopedSubscriber(final RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public void onScopeClosed() {
            if (closeCalls.incrementAndGet() == 1) {
                throw failure;
            }
        }
    }

    private static final class SharedFailureSubscriber
            implements ExecutionScopeContext.ScopedSubscriber {
        private final RuntimeException failure;

        private SharedFailureSubscriber(final RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public void onScopeClosed() {
            throw failure;
        }
    }
    @Test
    public void rejectsScopeReuseAndInactiveAccessAndRegistration() {
        ExecutionScopeContext context = new ExecutionScopeContext();
        try {
            context.getHarvester();
            fail("An unstarted execution scope must not expose an owner");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope is not active");
        }
        try {
            context.getExecutionGeneration();
            fail("An unstarted execution scope must not expose a generation");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope is not active");
        }

        try {
            context.register(null, new Object());
            fail("A null EventBus must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "EventBus and subscriber are required");
        }
        try {
            context.register(new EventBus(), null);
            fail("A null subscriber must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "EventBus and subscriber are required");
        }
        try {
            context.register(new EventBus(), new Object());
            fail("An unstarted scope must reject subscriber registration");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope is not accepting subscribers");
        }

        Harvester owner = mock(Harvester.class);
        context.begin(owner);
        assertSame(context.getHarvester(), owner);
        try {
            context.begin(owner);
            fail("An active execution scope must not be reused");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope context cannot be reused");
        }

        EventBus eventBus = new EventBus();
        Object subscriber = new Object();
        context.register(eventBus, subscriber);
        context.register(eventBus, subscriber);
        context.close();

        try {
            context.begin(owner);
            fail("A closed execution scope must not be reused");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope context cannot be reused");
        }
        try {
            context.getHarvester();
            fail("A closed execution scope must not expose its owner");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope is not active");
        }
        try {
            context.getExecutionGeneration();
            fail("A closed execution scope must not expose its generation");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope is not active");
        }
        try {
            context.register(eventBus, new Object());
            fail("A closed execution scope must reject subscriber registration");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Execution scope is not accepting subscribers");
        }
    }

}
