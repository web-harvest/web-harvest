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
