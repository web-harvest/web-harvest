/*
 Copyright (c) 2006-2026 the original author or authors.
 */
package org.webharvest.ioc;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.runtime.composition.RuntimeEventSubscription;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

/**
 * Deterministic host-adapter coverage for {@link GuavaEventBusRuntimeEventPort}.
 */
public class GuavaEventBusRuntimeEventPortTest {

    @Test
    public void publishAndSubscribePreserveAssignableGuavaDelivery() {
        EventBus eventBus = new EventBus();
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.borrow(eventBus);
        List<String> observed = new ArrayList<String>();
        List<String> guavaObserved = new ArrayList<String>();

        eventBus.register(new Object() {
            @Subscribe
            public void onString(String value) {
                guavaObserved.add(value);
            }
        });
        port.subscribe(Number.class, event -> observed.add("n:" + event));
        port.subscribe(Object.class, event -> observed.add("o:" + event));

        port.publish("hello");
        eventBus.post(Integer.valueOf(7));

        assertEquals(guavaObserved, List.of("hello"));
        assertEquals(observed, List.of("o:hello", "n:7", "o:7"));
    }

    @Test
    public void listenerFailuresDoNotBlockSiblingSubscriptions() {
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.own(new EventBus());
        AtomicInteger secondCalls = new AtomicInteger();
        port.subscribe(String.class, event -> {
            throw new IllegalStateException("boom");
        });
        port.subscribe(String.class, event -> secondCalls.incrementAndGet());

        port.publish("keep-going");
        assertEquals(secondCalls.get(), 1);
    }

    @Test
    public void closingBorrowedPortCancelsAdapterSubscriptionsWithoutBreakingHostBus() {
        EventBus hostBus = new EventBus();
        GuavaEventBusRuntimeEventPort borrowed = GuavaEventBusRuntimeEventPort.borrow(hostBus);
        assertFalse(borrowed.isOwned());

        AtomicInteger hostCalls = new AtomicInteger();
        AtomicInteger adapterCalls = new AtomicInteger();
        hostBus.register(new Object() {
            @Subscribe
            public void onEvent(String value) {
                hostCalls.incrementAndGet();
            }
        });
        RuntimeEventSubscription subscription =
            borrowed.subscribe(String.class, event -> adapterCalls.incrementAndGet());

        borrowed.publish("before-close");
        assertEquals(hostCalls.get(), 1);
        assertEquals(adapterCalls.get(), 1);

        borrowed.close();
        assertFalse(borrowed.isOpen());
        try {
            borrowed.publish("after-close");
            fail("Closed borrowed port must reject publish");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }

        hostBus.post("host-still-alive");
        assertEquals(hostCalls.get(), 2);
        assertEquals(adapterCalls.get(), 1);

        subscription.close();
        hostBus.post("still-ok");
        assertEquals(hostCalls.get(), 3);
    }

    @Test
    public void ownedAndBorrowedFactoriesExposeDistinctOwnershipFlags() {
        EventBus eventBus = new EventBus();
        assertTrue(GuavaEventBusRuntimeEventPort.own(eventBus).isOwned());
        assertFalse(GuavaEventBusRuntimeEventPort.borrow(eventBus).isOwned());
        assertSame(
            GuavaEventBusRuntimeEventPort.borrow(eventBus).getEventBus(),
            eventBus);
    }

    @Test
    public void rejectsNullPublishAndSubscribeArguments() {
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.own(new EventBus());
        try {
            port.publish(null);
            fail("Expected null event rejection");
        } catch (NullPointerException expected) {
            // Expected.
        }
        try {
            port.subscribe(null, event -> { });
            fail("Expected null event type rejection");
        } catch (NullPointerException expected) {
            // Expected.
        }
        try {
            port.subscribe(String.class, null);
            fail("Expected null listener rejection");
        } catch (NullPointerException expected) {
            // Expected.
        }
    }

    @Test
    public void closeIsIdempotentAndRejectsFurtherUse() {
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.own(new EventBus());
        RuntimeEventSubscription subscription = port.subscribe(String.class, event -> { });
        subscription.close();
        subscription.close();
        port.close();
        port.close();
        assertFalse(port.isOpen());
        try {
            port.subscribe(String.class, event -> { });
            fail("Closed port must reject subscribe");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }
        try {
            port.getEventBus();
            fail("Closed port must reject getEventBus");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }
    }

    @Test
    public void closeAggregatesDistinctUnregisterFailures() {
        AtomicInteger unregisterCount = new AtomicInteger();
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object object) {
                int n = unregisterCount.incrementAndGet();
                throw new IllegalStateException("unregister-" + n);
            }
        };
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.borrow(eventBus);
        port.subscribe(String.class, event -> { });
        port.subscribe(Integer.class, event -> { });
        try {
            port.close();
            fail("Expected aggregated unregister failure");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().startsWith("unregister-"));
            assertEquals(expected.getSuppressed().length, 1);
            assertTrue(expected.getSuppressed()[0].getMessage().startsWith("unregister-"));
        }
    }

    @Test
    public void closeRethrowsUnregisterError() {
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object object) {
                throw new AssertionError("unregister-error");
            }
        };
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.borrow(eventBus);
        port.subscribe(String.class, event -> { });
        try {
            port.close();
            fail("Expected Error from unregister");
        } catch (AssertionError expected) {
            assertEquals(expected.getMessage(), "unregister-error");
        }
    }

    @Test
    public void nonAssignableHostEventsAreFilteredFromTypedSubscriptions() {
        EventBus eventBus = new EventBus();
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.borrow(eventBus);
        AtomicInteger stringCalls = new AtomicInteger();
        port.subscribe(String.class, event -> stringCalls.incrementAndGet());
        eventBus.post(Integer.valueOf(9));
        port.publish("ok");
        assertEquals(stringCalls.get(), 1);
    }

    @Test
    public void subscribedListenersMayRunConcurrentlyAcrossPublishers()
        throws InterruptedException {
        GuavaEventBusRuntimeEventPort port = GuavaEventBusRuntimeEventPort.own(new EventBus());
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximum = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();

        port.subscribe(String.class, event -> {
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
        });

        Thread one = new Thread(() -> publish(port, "one", failure));
        Thread two = new Thread(() -> publish(port, "two", failure));
        one.start();
        two.start();
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS),
                "Guava bridge subscribers must allow concurrent delivery");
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

    private static void publish(GuavaEventBusRuntimeEventPort port, String event,
                                AtomicReference<Throwable> failure) {
        try {
            port.publish(event);
        } catch (Throwable unexpected) {
            failure.set(unexpected);
        }
    }
}
