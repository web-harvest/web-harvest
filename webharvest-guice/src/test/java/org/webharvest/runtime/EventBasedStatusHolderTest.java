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

import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;
import static org.testng.AssertJUnit.assertEquals;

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

import com.google.common.eventbus.EventBus;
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
    public void rejectsEventsFromPreviousGenerationOfSameHarvester() {
        Harvester owner = mock(Harvester.class);
        when(owner.getExecutionGeneration()).thenReturn(1L);
        ExecutionScopeContext previousScope = new ExecutionScopeContext();
        previousScope.begin(owner);
        EventBasedStatusHolder previousHolder = new EventBasedStatusHolder(new Monitor(), previousScope);
        previousHolder.onScopeClosed();

        when(owner.getExecutionGeneration()).thenReturn(2L);
        ExecutionScopeContext currentScope = new ExecutionScopeContext();
        currentScope.begin(owner);
        EventBasedStatusHolder currentHolder = new EventBasedStatusHolder(new Monitor(), currentScope);
        EventBus sharedEventBus = new EventBus();
        sharedEventBus.register(currentHolder);

        sharedEventBus.post(new ScraperExecutionPausedEvent(owner, 1L));
        assertEquals("A stale pause event from the previous generation must be ignored",
                currentHolder.getStatus(), ScraperState.RUNNING);
        sharedEventBus.post(new ScraperExecutionPausedEvent(owner, 2L));
        assertEquals("A pause event captured for the current generation must be accepted",
                currentHolder.getStatus(), ScraperState.PAUSED);

        sharedEventBus.post(new ScraperExecutionContinuedEvent(owner, 1L));
        assertEquals("A stale resume event from the previous generation must be ignored",
                currentHolder.getStatus(), ScraperState.PAUSED);
        sharedEventBus.post(new ScraperExecutionContinuedEvent(owner, 2L));
        assertEquals("A resume event captured for the current generation must be accepted",
                currentHolder.getStatus(), ScraperState.RUNNING);

        sharedEventBus.post(new ScraperExecutionStoppedEvent(owner, 1L));
        assertEquals("A stale stop event from the previous generation must be ignored",
                currentHolder.getStatus(), ScraperState.RUNNING);
        sharedEventBus.post(new ScraperExecutionStoppedEvent(owner, 2L));
        assertEquals("A stop event captured for the current generation must be accepted",
                currentHolder.getStatus(), ScraperState.STOPPED);

        sharedEventBus.unregister(currentHolder);
        currentHolder.onScopeClosed();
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
        scoped.exit(new ScraperExecutionExitEvent("ownerless"));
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


    @Test
    public void pauseWaiterWakesWhenExecutionStops() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        ReflectionUtils.setFieldValue(scoped,
                EventBasedStatusHolder.class.getDeclaredField("status"), ScraperState.PAUSED);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.pause(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        waiter.setDaemon(true);
        waiter.start();
        awaitGuardWait(monitor, scoped, "pauseGuard");
        scoped.stop(null);
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "STOPPED must release a pause callback waiting for RUNNING");
        assertNull(failure.get(), "Terminal wake-up must not fail the callback");
        assertEquals(scoped.getStatus(), ScraperState.STOPPED);
    }

    @Test
    public void resumeWaiterWakesWhenExecutionExits() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.resume(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        waiter.setDaemon(true);
        waiter.start();
        awaitGuardWait(monitor, scoped, "continueGuard");
        scoped.exit(null);
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "EXIT must release a resume callback waiting for PAUSED");
        assertNull(failure.get(), "Terminal wake-up must not fail the callback");
        assertEquals(scoped.getStatus(), ScraperState.EXIT);
    }

    @Test
    public void scopeRetirementWakesPauseWaiterWithoutChangingStatus() throws Exception {
        Monitor monitor = new Monitor();
        Harvester owner = mock(Harvester.class);
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(owner);
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor, scope);
        ReflectionUtils.setFieldValue(scoped,
                EventBasedStatusHolder.class.getDeclaredField("status"), ScraperState.PAUSED);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.pause(new ScraperExecutionPausedEvent(owner));
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        waiter.setDaemon(true);
        waiter.start();
        awaitGuardWait(monitor, scoped, "pauseGuard");
        scoped.onScopeClosed();
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "Scope retirement must release a blocked callback");
        assertNull(failure.get(), "Retirement wake-up must not fail the callback");
        assertEquals(scoped.getStatus(), ScraperState.PAUSED);
    }

    @Test
    public void scopeRetirementWakesResumeWaiterWithoutChangingStatus() throws Exception {
        Monitor monitor = new Monitor();
        Harvester owner = mock(Harvester.class);
        ExecutionScopeContext scope = new ExecutionScopeContext();
        scope.begin(owner);
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor, scope);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.resume(new ScraperExecutionContinuedEvent(owner));
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        waiter.setDaemon(true);
        waiter.start();
        awaitGuardWait(monitor, scoped, "continueGuard");
        scoped.onScopeClosed();
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "Scope retirement must release a blocked resume callback");
        assertNull(failure.get(), "Retirement wake-up must not fail the callback");
        assertEquals(scoped.getStatus(), ScraperState.RUNNING);
    }

    @Test
    public void interruptionWhileWaitingForContinueGuardRemainsInterruptedException() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.resume(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        waiter.setDaemon(true);
        waiter.start();
        awaitGuardWait(monitor, scoped, "continueGuard");
        waiter.interrupt();
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "Interrupted continue-guard wait must terminate");
        assertTrue(failure.get() instanceof InterruptedException,
                "Interrupted resume must preserve InterruptedException");
    }

    @Test
    public void interruptionWhileWaitingForGuardRemainsInterruptedException() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        ReflectionUtils.setFieldValue(scoped,
                EventBasedStatusHolder.class.getDeclaredField("status"), ScraperState.PAUSED);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.pause(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        waiter.setDaemon(true);
        waiter.start();
        awaitGuardWait(monitor, scoped, "pauseGuard");
        waiter.interrupt();
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "Interrupted guard wait must terminate");
        assertTrue(failure.get() instanceof InterruptedException,
                "The original InterruptedException must not be masked by an illegal monitor leave");
    }

    @Test
    public void interruptionBeforeMonitorAcquisitionDoesNotLeaveAnUnownedMonitor() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread waiter = new Thread(() -> {
            try {
                scoped.pause(null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        monitor.enter();
        try {
            waiter.setDaemon(true);
            waiter.start();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!monitor.hasQueuedThreads() && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertTrue(monitor.hasQueuedThreads(), "Callback must queue while another thread owns the monitor");
            waiter.interrupt();
        } finally {
            monitor.leave();
        }
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive(), "Interrupted monitor acquisition must terminate");
        assertTrue(failure.get() instanceof InterruptedException,
                "Interrupted acquisition must not be replaced by IllegalMonitorStateException");
    }

    @Test
    public void eventBusPauseDispatchRestoresInterruptFlagAfterInterruptedGuardWait() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        ReflectionUtils.setFieldValue(scoped,
                EventBasedStatusHolder.class.getDeclaredField("status"), ScraperState.PAUSED);
        EventBus eventBus = new EventBus();
        eventBus.register(scoped);

        assertEventBusDispatchRestoresInterruptFlag(eventBus,
                new ScraperExecutionPausedEvent(null), monitor, scoped, "pauseGuard");
    }

    @Test
    public void eventBusResumeDispatchRestoresInterruptFlagAfterInterruptedGuardWait() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        EventBus eventBus = new EventBus();
        eventBus.register(scoped);

        assertEventBusDispatchRestoresInterruptFlag(eventBus,
                new ScraperExecutionContinuedEvent(null), monitor, scoped, "continueGuard");
    }

    private void assertEventBusDispatchRestoresInterruptFlag(final EventBus eventBus,
                                                              final Object event,
                                                              final Monitor monitor,
                                                              final EventBasedStatusHolder scoped,
                                                              final String guardFieldName) throws Exception {
        AtomicBoolean interruptRestored = new AtomicBoolean(false);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread dispatcher = new Thread(() -> {
            try {
                eventBus.post(event);
                interruptRestored.set(Thread.currentThread().isInterrupted());
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });

        dispatcher.setDaemon(true);
        dispatcher.start();
        awaitGuardWait(monitor, scoped, guardFieldName);
        dispatcher.interrupt();
        dispatcher.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(dispatcher.isAlive(), "Interrupted EventBus dispatch must terminate");
        assertNull(failure.get(), "EventBus should isolate subscriber exceptions");
        assertTrue(interruptRestored.get(),
                "Subscriber interruption must remain visible on the EventBus dispatch thread");
    }

    @Test
    public void scopeRetirementWakesAndWaitsForInFlightEventBusCallback() throws Exception {
        Monitor monitor = new Monitor();
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(monitor);
        ReflectionUtils.setFieldValue(scoped,
                EventBasedStatusHolder.class.getDeclaredField("status"), ScraperState.PAUSED);
        EventBus eventBus = new EventBus();
        eventBus.register(scoped);

        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread dispatcher = new Thread(() -> {
            try {
                eventBus.post(new ScraperExecutionPausedEvent(null));
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });
        dispatcher.setDaemon(true);
        dispatcher.start();
        awaitGuardWait(monitor, scoped, "pauseGuard");

        scoped.onScopeClosed();
        dispatcher.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(dispatcher.isAlive(),
                "Scope retirement must wake a callback waiting on a status guard");
        assertNull(failure.get(), "EventBus dispatch should finish after scope retirement");
        assertEquals("A callback captured before retirement must not mutate retired status",
                ScraperState.PAUSED, scoped.getStatus());
    }

    @Test
    public void eventBusCallbacksCapturedAfterScopeRetirementAreRejected() {
        EventBasedStatusHolder scoped = new EventBasedStatusHolder(new Monitor());
        EventBus eventBus = new EventBus();
        eventBus.register(scoped);

        scoped.onScopeClosed();
        eventBus.post(new ScraperExecutionStoppedEvent(mock(Harvester.class)));

        assertEquals("Retired subscriber must reject callbacks captured after closure",
                ScraperState.RUNNING, scoped.getStatus());
    }

    private void awaitGuardWait(final Monitor monitor, final EventBasedStatusHolder scoped,
                                final String guardFieldName) throws Exception {
        Field field = EventBasedStatusHolder.class.getDeclaredField(guardFieldName);
        field.setAccessible(true);
        Monitor.Guard guard = (Monitor.Guard) field.get(scoped);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            monitor.enter();
            try {
                if (monitor.hasWaiters(guard)) {
                    return;
                }
            } finally {
                monitor.leave();
            }
            Thread.yield();
        }
        fail("Timed out waiting for callback to block on " + guardFieldName);
    }

}
