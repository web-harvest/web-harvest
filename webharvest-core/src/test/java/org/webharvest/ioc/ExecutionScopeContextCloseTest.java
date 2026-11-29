/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */

package org.webharvest.ioc;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.fail;
import static org.mockito.Mockito.mock;

import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;
import org.webharvest.Harvester;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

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
}
