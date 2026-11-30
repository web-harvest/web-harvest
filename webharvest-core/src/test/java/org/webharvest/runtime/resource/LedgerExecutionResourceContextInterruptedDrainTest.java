/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.resource;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.runtime.resource.ExecutionResourceAccess.Lease;
import org.webharvest.runtime.resource.ExecutionResourceAccess.ResourceHandle;
import org.webharvest.runtime.session.ExecutionOwner;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/** Regression coverage for preserving per-resource evidence on interrupted owner drain. */
public class LedgerExecutionResourceContextInterruptedDrainTest {

    @Test
    public void interruptedDrainRetainsReportsForEveryResource() throws Exception {
        String runtimeId = "interrupted-drain-runtime";
        ExecutionOwner owner = new ExecutionOwner(runtimeId, "interrupted-drain-session", 1);
        ResourceLedger ledger = new ResourceLedger(runtimeId);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        ResourceHandle leased = context.registerSessionResource("leased-resource", null, null);
        Lease lease = leased.acquire();
        AtomicInteger freeResourceCloses = new AtomicInteger();
        CountDownLatch freeCloseCompleted = new CountDownLatch(1);
        ResourceHandle freeResource = context.registerSessionResource("free-resource", null, () -> {
            freeResourceCloses.incrementAndGet();
            freeCloseCompleted.countDown();
        });
        context.requestTermination();

        CountDownLatch drainStarted = new CountDownLatch(1);
        AtomicReference<Throwable> drainFailure = new AtomicReference<Throwable>();
        Thread drainer = new Thread(() -> {
            drainStarted.countDown();
            try {
                context.markOwnerQuiescentAndDrain(Duration.ofSeconds(30));
            } catch (Throwable failure) {
                drainFailure.set(failure);
            }
        }, "interrupted-owner-drain");

        drainer.start();
        assertTrue(drainStarted.await(2, TimeUnit.SECONDS));
        drainer.interrupt();
        drainer.join(TimeUnit.SECONDS.toMillis(3));

        assertFalse(drainer.isAlive(), "Interrupted drain must return within the test bound");
        assertTrue(drainFailure.get() instanceof LedgerExecutionResourceContext.DrainInterruptedException,
            "The drain must retain its interruption semantics");
        LedgerExecutionResourceContext.DrainInterruptedException interrupted =
            (LedgerExecutionResourceContext.DrainInterruptedException) drainFailure.get();
        List<LedgerExecutionResourceContext.DrainReport> reports = interrupted.getReports();

        assertEquals(reports.size(), 2,
            "Partial diagnostics must include the interrupted resource and every later resource");
        assertEquals(reports.get(0).getResourceId(), "leased-resource");
        assertEquals(reports.get(0).getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        assertEquals(reports.get(0).getActiveLeases(), 1);
        assertEquals(reports.get(1).getResourceId(), "free-resource");
        assertTrue(reports.get(1).getState() == ExecutionResourceAccess.ResourceState.DRAINING
                || reports.get(1).getState() == ExecutionResourceAccess.ResourceState.CLOSED,
            "The report may capture either the pending close or its fast completion");
        assertTrue(freeCloseCompleted.await(2, TimeUnit.SECONDS));
        long closeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (freeResource.getState() != ExecutionResourceAccess.ResourceState.CLOSED
            && System.nanoTime() < closeDeadline) {
            Thread.yield();
        }
        assertEquals(freeResource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(freeResourceCloses.get(), 1);
        assertNotNull(interrupted.getCause());
        try {
            reports.clear();
            org.testng.Assert.fail("Interrupted drain reports must be immutable");
        } catch (UnsupportedOperationException expected) {
            // The report snapshot must not be mutable by the caller.
        }

        lease.close();
        assertEquals(leased.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }
}
