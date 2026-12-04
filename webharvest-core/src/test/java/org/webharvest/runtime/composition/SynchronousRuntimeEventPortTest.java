/*
 Copyright (c) 2006-2026 the original author or authors.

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

package org.webharvest.runtime.composition;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;

/**
 * Contracts for the framework-neutral synchronous event port.
 */
public class SynchronousRuntimeEventPortTest {

    @Test
    public void publishesOnlyToMatchingActiveSubscriptionsInOrder() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        List<String> observed = new ArrayList<String>();

        port.subscribe(String.class, event -> observed.add("s:" + event));
        port.subscribe(Number.class, event -> observed.add("n:" + event));
        RuntimeEventSubscription cancelled =
            port.subscribe(Object.class, event -> observed.add("should-not-fire"));
        cancelled.close();

        port.publish("hello");
        port.publish(Integer.valueOf(7));

        assertEquals(observed, List.of("s:hello", "n:7"));
    }

    @Test
    public void listenerFailureDoesNotStopRemainingListeners() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        AtomicInteger secondCalls = new AtomicInteger();

        port.subscribe(String.class, event -> {
            throw new IllegalStateException("boom");
        });
        port.subscribe(String.class, event -> secondCalls.incrementAndGet());

        port.publish("keep-going");
        assertEquals(secondCalls.get(), 1);
    }

    @Test
    public void closeRejectsFurtherPublishAndSubscribe() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        port.close();
        assertFalse(port.isOpen());

        try {
            port.publish("x");
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }

        try {
            port.subscribe(String.class, event -> {
            });
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }
    }
}
