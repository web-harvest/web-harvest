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

package org.webharvest.runtime;

import static org.mockito.Mockito.mock;
import static org.testng.AssertJUnit.assertEquals;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.unitils.util.ReflectionUtils;
import org.webharvest.Harvester;
import org.webharvest.events.ScraperExecutionContinuedEvent;
import org.webharvest.events.ScraperExecutionExitEvent;
import org.webharvest.events.ScraperExecutionPausedEvent;
import org.webharvest.events.ScraperExecutionStoppedEvent;
import org.webharvest.ioc.ExecutionScopeContext;

import com.google.common.util.concurrent.Monitor;

public class EventBasedStatusHolderTest {

    private EventBasedStatusHolder holder;

    @BeforeMethod
    public void setUp() throws Exception {
        holder = new EventBasedStatusHolder(new Monitor());
    }

    @AfterMethod
    public void tearDown() throws Exception {
        holder = null;
    }

    @Test(expectedExceptions=IllegalArgumentException.class)
    public void constructorIfNullMonitor() throws Exception {
        new EventBasedStatusHolder(null);
    }

    @Test
    public void pause() throws Exception {
        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.RUNNING);

        //event is unneeded in unit test
        holder.pause(null);

        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.PAUSED);
    }

    @Test
    public void resume() throws Exception {
        ReflectionUtils.setFieldValue(holder,
                EventBasedStatusHolder.class.getDeclaredField("status"),
                ScraperState.PAUSED);

        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.PAUSED);

        //event is unneeded in unit test
        holder.resume(null);

        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.RUNNING);
    }

    @Test
    public void stop() throws Exception {
        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.RUNNING);

        //event is unneeded in unit test
        holder.stop(null);

        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.STOPPED);
    }

    @Test
    public void exit() throws Exception {
        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.RUNNING);

        //event is unneeded in unit test
        holder.exit(null);

        assertEquals("Unexpected status.", holder.getStatus(),
                ScraperState.EXIT);
    }


    @Test
    public void terminalTransitionReleasesBlockedPauseCallback() throws Exception {
        holder.pause(null);
        CountDownLatch callbackStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread callback = new Thread(() -> {
            callbackStarted.countDown();
            try {
                holder.pause(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "blocked-pause-callback");

        callback.start();
        org.testng.Assert.assertTrue(callbackStarted.await(2, TimeUnit.SECONDS));
        holder.stop(null);
        callback.join(TimeUnit.SECONDS.toMillis(2));

        org.testng.Assert.assertFalse(callback.isAlive(),
            "A terminal transition must release callbacks waiting for RUNNING");
        assertEquals(ScraperState.STOPPED, holder.getStatus());
        org.testng.Assert.assertNull(failure.get());
    }

    @Test
    public void scopeRetirementReleasesBlockedPauseCallback() throws Exception {
        holder.pause(null);
        CountDownLatch callbackStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread callback = new Thread(() -> {
            callbackStarted.countDown();
            try {
                holder.pause(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "retired-pause-callback");

        callback.start();
        org.testng.Assert.assertTrue(callbackStarted.await(2, TimeUnit.SECONDS));
        holder.onScopeClosed();
        callback.join(TimeUnit.SECONDS.toMillis(2));

        org.testng.Assert.assertFalse(callback.isAlive(),
            "Scope retirement must release callbacks waiting for RUNNING");
        assertEquals(ScraperState.PAUSED, holder.getStatus());
        org.testng.Assert.assertNull(failure.get());
    }

    @Test
    public void terminalTransitionReleasesBlockedResumeCallback() throws Exception {
        CountDownLatch callbackStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread callback = new Thread(() -> {
            callbackStarted.countDown();
            try {
                holder.resume(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "blocked-resume-callback");

        callback.start();
        org.testng.Assert.assertTrue(callbackStarted.await(2, TimeUnit.SECONDS));
        holder.exit(null);
        callback.join(TimeUnit.SECONDS.toMillis(2));

        org.testng.Assert.assertFalse(callback.isAlive(),
            "A terminal transition must release callbacks waiting for PAUSED");
        assertEquals(ScraperState.EXIT, holder.getStatus());
        org.testng.Assert.assertNull(failure.get());
    }

    @Test
    public void scopeRetirementReleasesBlockedResumeCallback() throws Exception {
        CountDownLatch callbackStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread callback = new Thread(() -> {
            callbackStarted.countDown();
            try {
                holder.resume(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "retired-resume-callback");

        callback.start();
        org.testng.Assert.assertTrue(callbackStarted.await(2, TimeUnit.SECONDS));
        holder.onScopeClosed();
        callback.join(TimeUnit.SECONDS.toMillis(2));

        org.testng.Assert.assertFalse(callback.isAlive(),
            "Scope retirement must release callbacks waiting for PAUSED");
        assertEquals(ScraperState.RUNNING, holder.getStatus());
        org.testng.Assert.assertNull(failure.get());
    }

    @Test
    public void interruptedPauseWaitPreservesInterruptedException() throws Exception {
        holder.pause(null);
        CountDownLatch callbackStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread callback = new Thread(() -> {
            callbackStarted.countDown();
            try {
                holder.pause(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "interrupted-pause-callback");

        callback.start();
        org.testng.Assert.assertTrue(callbackStarted.await(2, TimeUnit.SECONDS));
        callback.interrupt();
        callback.join(TimeUnit.SECONDS.toMillis(2));

        org.testng.Assert.assertFalse(callback.isAlive());
        org.testng.Assert.assertTrue(failure.get() instanceof InterruptedException,
            "An interrupted Monitor acquisition must not be masked by IllegalMonitorStateException");
    }

    @Test
    public void interruptedResumeWaitPreservesInterruptedException() throws Exception {
        CountDownLatch callbackStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread callback = new Thread(() -> {
            callbackStarted.countDown();
            try {
                holder.resume(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "interrupted-resume-callback");

        callback.start();
        org.testng.Assert.assertTrue(callbackStarted.await(2, TimeUnit.SECONDS));
        callback.interrupt();
        callback.join(TimeUnit.SECONDS.toMillis(2));

        org.testng.Assert.assertFalse(callback.isAlive());
        org.testng.Assert.assertTrue(failure.get() instanceof InterruptedException,
            "An interrupted Monitor acquisition must not be masked by IllegalMonitorStateException");
    }

    @Test
    public void ignoresEventsOwnedByAnotherHarvester() throws Exception {
        Harvester owner = mock(Harvester.class);
        Harvester foreign = mock(Harvester.class);
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(owner);
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(new Monitor(), scope);

        scoped.pause(new ScraperExecutionPausedEvent(foreign));
        assertEquals(scoped.getStatus(), ScraperState.RUNNING);

        scoped.pause(new ScraperExecutionPausedEvent(owner));
        assertEquals(scoped.getStatus(), ScraperState.PAUSED);

        scoped.resume(new ScraperExecutionContinuedEvent(foreign));
        assertEquals(scoped.getStatus(), ScraperState.PAUSED);
        scoped.resume(new ScraperExecutionContinuedEvent(owner));
        assertEquals(scoped.getStatus(), ScraperState.RUNNING);

        scoped.stop(new ScraperExecutionStoppedEvent(foreign));
        assertEquals(scoped.getStatus(), ScraperState.RUNNING);
        scoped.stop(new ScraperExecutionStoppedEvent(owner));
        assertEquals(scoped.getStatus(), ScraperState.STOPPED);
    }

    @Test
    public void exitEventRequiresMatchingHarvesterOwner() throws Exception {
        Harvester owner = mock(Harvester.class);
        Harvester foreign = mock(Harvester.class);
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(owner);
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(new Monitor(), scope);

        scoped.exit(new ScraperExecutionExitEvent(foreign, "foreign"));
        assertEquals(scoped.getStatus(), ScraperState.RUNNING);
        scoped.exit(new ScraperExecutionExitEvent(owner, "owned"));
        assertEquals(scoped.getStatus(), ScraperState.EXIT);
    }


    @Test
    public void ignoresEventsAfterExecutionScopeRetirement() {
        Harvester owner = mock(Harvester.class);
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(owner);
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(new Monitor(), scope);

        scoped.onScopeClosed();
        scoped.stop(new ScraperExecutionStoppedEvent(owner));

        assertEquals(scoped.getStatus(), ScraperState.RUNNING);
    }


}
