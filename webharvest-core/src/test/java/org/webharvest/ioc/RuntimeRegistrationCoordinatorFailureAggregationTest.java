package org.webharvest.ioc;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

/** Regression tests for aggregation precedence when runtime registrations fail to retire. */
public class RuntimeRegistrationCoordinatorFailureAggregationTest {

    private static final class Subscriber {
        @Subscribe
        public void onEvent(String event) {
            // Registration target; no callback state is needed for this test.
        }
    }

    @Test
    public void fatalFailureSupersedesEarlierFailureAndRetainsLaterFailuresAsSuppressed() {
        AtomicInteger unregisterCalls = new AtomicInteger();
        RuntimeException firstFailure = new IllegalStateException("first close failure");
        AssertionError fatalFailure = new AssertionError("fatal close failure");
        RuntimeException thirdFailure = new IllegalArgumentException("third close failure");
        AtomicInteger failuresRemaining = new AtomicInteger(3);

        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                int call = unregisterCalls.incrementAndGet();
                if (failuresRemaining.getAndDecrement() > 0) {
                    if (call == 1) {
                        throw firstFailure;
                    }
                    if (call == 2) {
                        throw fatalFailure;
                    }
                    if (call == 3) {
                        throw thirdFailure;
                    }
                }
                super.unregister(subscriber);
            }
        };

        RuntimeRegistrationCoordinator coordinator = new RuntimeRegistrationCoordinator(
            eventBus, new ScrapingInterceptor.ScrapingAwareHelper());
        coordinator.registerSubscriber(new Subscriber());
        coordinator.registerSubscriber(new Subscriber());
        coordinator.registerSubscriber(new Subscriber());

        try {
            coordinator.close();
            fail("A fatal unregistration failure must remain observable");
        } catch (AssertionError actual) {
            assertSame(actual, fatalFailure);
            assertEquals(actual.getSuppressed().length, 2);
            assertTrue(containsIdentity(actual.getSuppressed(), firstFailure));
            assertTrue(containsIdentity(actual.getSuppressed(), thirdFailure));
        }

        assertEquals(coordinator.getSubscriberRegistrationCount(), 3,
            "Failed registrations must remain tracked for retry");
        coordinator.close();
        assertEquals(coordinator.getSubscriberRegistrationCount(), 0,
            "A later close must retire every registration after transient failures clear");
    }

    private static boolean containsIdentity(Throwable[] failures, Throwable expected) {
        for (Throwable failure : failures) {
            if (failure == expected) {
                return true;
            }
        }
        return false;
    }
}
