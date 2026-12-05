/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.session;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;


import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Regression coverage for atomic unresponsive-state publication. */
public class ScraperSessionUnresponsiveDispositionTest {

    @Test
    public void workerExitCompletesUnresponsiveWaitWithoutFalsePositive() throws Exception {
        ScraperSessionImpl session = new ScraperSessionImpl(
            "already-exited-session", null, mock(Config.class), new org.webharvest.runtime.composition.SynchronousRuntimeEventPort());
        session.markExecutionExited();

        assertFalse(session.awaitExecutionUnresponsive(5000),
            "Observed worker exit must release the wait without claiming unresponsiveness");
        assertEquals(session.getExecutionState(), ExecutionState.EXITED);
    }

    @Test
    public void killDispositionIsPublishedBeforeUnresponsiveWaitersAreReleased() throws Exception {
        ScraperSessionImpl session = new ScraperSessionImpl(
            "unresponsive-session", null, mock(Config.class), new org.webharvest.runtime.composition.SynchronousRuntimeEventPort());
        session.markKillRequested();

        CountDownLatch waiting = new CountDownLatch(1);
        AtomicReference<TerminationDisposition> observedDisposition = new AtomicReference<>();
        Thread waiter = new Thread(() -> {
            try {
                waiting.countDown();
                if (session.awaitExecutionUnresponsive(5000)) {
                    observedDisposition.set(session.getTerminationDisposition());
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "unresponsive-disposition-waiter");

        waiter.start();
        assertTrue(waiting.await(2, TimeUnit.SECONDS));
        session.markExecutionUnresponsive(true);
        waiter.join(TimeUnit.SECONDS.toMillis(2));

        assertFalse(waiter.isAlive());
        assertEquals(session.getExecutionState(), ExecutionState.UNRESPONSIVE);
        assertEquals(session.getTerminationDisposition(), TerminationDisposition.KILL_UNRESPONSIVE);
        assertEquals(observedDisposition.get(), TerminationDisposition.KILL_UNRESPONSIVE,
            "The unresponsive latch must not release before kill disposition is final");
    }
}
