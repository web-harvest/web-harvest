/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.resource;

import org.testng.annotations.Test;
import org.webharvest.runtime.session.ExecutionOwner;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.*;

/** Deterministic tests for the execution-bound resource facade. */
public class LedgerExecutionResourceContextTest {


    @Test(groups = {"unit", "runtime"})
    public void requestTerminationDoesNotWaitForBlockedProviderAbort() throws Exception {
        java.util.concurrent.ThreadPoolExecutor dispatcher = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<>(4),
            runnable -> {
                Thread thread = new Thread(runnable, "execution-context-abort-test");
                thread.setDaemon(true);
                return thread;
            }, new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            ResourceLedger ledger = new ResourceLedger("runtime-a", dispatcher);
            ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
            LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
            AtomicInteger closes = new AtomicInteger();
            ExecutionResourceAccess.ResourceHandle resource = context.registerSessionResource(
                "blocked-provider", () -> {
                    entered.countDown();
                    release.await();
                }, closes::incrementAndGet);

            context.requestTermination();
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            java.util.List<LedgerExecutionResourceContext.DrainReport> reports =
                context.markOwnerQuiescentAndDrain(Duration.ZERO);
            assertEquals(reports.get(0).getAbortState(), ResourceLedger.AbortState.RUNNING);
            assertEquals(reports.get(0).getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
            assertEquals(closes.get(), 0);

            release.countDown();
            dispatcher.shutdown();
            assertTrue(dispatcher.awaitTermination(5, TimeUnit.SECONDS));
            reports = context.markOwnerQuiescentAndDrain(Duration.ofSeconds(1));
            assertEquals(reports.get(0).getAbortState(), ResourceLedger.AbortState.SUCCEEDED);
            assertEquals(reports.get(0).getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertEquals(closes.get(), 1);
        } finally {
            release.countDown();
            dispatcher.shutdownNow();
        }
    }

    @Test(groups = {"unit", "runtime"})
    public void lateAbortCompletionAutomaticallyRetriesDrainAfterOwnerExit() throws Exception {
        java.util.concurrent.ThreadPoolExecutor dispatcher = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<>(4),
            runnable -> {
                Thread thread = new Thread(runnable, "late-abort-completion-test");
                thread.setDaemon(true);
                return thread;
            }, new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
        CountDownLatch abortEntered = new CountDownLatch(1);
        CountDownLatch releaseAbort = new CountDownLatch(1);
        AtomicInteger closes = new AtomicInteger();
        ResourceLedger ledger = new ResourceLedger("runtime-a", dispatcher);
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "late-abort-session", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        try {
            ExecutionResourceAccess.ResourceHandle resource = context.registerSessionResource(
                "late-abort-resource", () -> {
                    abortEntered.countDown();
                    releaseAbort.await();
                }, closes::incrementAndGet);

            context.requestTermination();
            assertTrue(abortEntered.await(5, TimeUnit.SECONDS),
                "The provider abort callback must be running asynchronously");

            java.util.List<LedgerExecutionResourceContext.DrainReport> firstDrain =
                context.markOwnerQuiescentAndDrain(Duration.ZERO);
            assertEquals(firstDrain.get(0).getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
            assertEquals(firstDrain.get(0).getAbortState(), ResourceLedger.AbortState.RUNNING);
            assertEquals(closes.get(), 0);

            // The owner has exited and no lease remains. Releasing abort must itself
            // trigger the retained drain; the test deliberately performs no second drain.
            releaseAbort.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((resource.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                    || ledger.size() != 0) && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED,
                "Abort completion must automatically continue the quarantined drain");
            assertEquals(closes.get(), 1);
            assertEquals(ledger.size(), 0,
                "Automatically closed resources must retire their ledger registration");
        } finally {
            releaseAbort.countDown();
            dispatcher.shutdown();
            assertTrue(dispatcher.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test(groups = {"unit", "runtime"})
    public void lateProviderClosePublishesUpdatedDiagnosticSnapshot() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "late-diagnostic-session", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        CountDownLatch closedSnapshotPublished = new CountDownLatch(1);
        AtomicReference<LedgerExecutionResourceContext.DrainReport> latest = new AtomicReference<>();

        context.setDiagnosticListener(reports -> {
            if (!reports.isEmpty()) {
                LedgerExecutionResourceContext.DrainReport report = reports.get(0);
                latest.set(report);
                if (report.getState() == ExecutionResourceAccess.ResourceState.CLOSED) {
                    closedSnapshotPublished.countDown();
                }
            }
        });
        ExecutionResourceAccess.ResourceHandle resource = context.registerSessionResource(
            "late-close-diagnostic", null, () -> {
                closeStarted.countDown();
                releaseClose.await();
            });

        try {
            java.util.List<LedgerExecutionResourceContext.DrainReport> initial =
                context.markOwnerQuiescentAndDrain(Duration.ZERO);
            assertEquals(initial.get(0).getState(), ExecutionResourceAccess.ResourceState.DRAINING);
            assertTrue(closeStarted.await(5, TimeUnit.SECONDS));
            assertEquals(latest.get().getState(), ExecutionResourceAccess.ResourceState.DRAINING,
                "The host must see the provider close while it remains in progress");

            releaseClose.countDown();
            assertTrue(closedSnapshotPublished.await(5, TimeUnit.SECONDS),
                "Late provider completion must publish a fresh CLOSED diagnostic");
            assertEquals(latest.get().getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertTrue(resource.isRetired());
            assertEquals(ledger.size(), 0);
        } finally {
            releaseClose.countDown();
        }
    }

    @Test(groups = {"unit", "runtime"})
    public void lateProviderCloseFailurePublishesFinalDiagnostic() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "late-failure-session", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        CountDownLatch failureSnapshotPublished = new CountDownLatch(1);
        AtomicReference<LedgerExecutionResourceContext.DrainReport> latest = new AtomicReference<>();

        context.setDiagnosticListener(reports -> {
            if (!reports.isEmpty()) {
                LedgerExecutionResourceContext.DrainReport report = reports.get(0);
                latest.set(report);
                if (report.getState() == ExecutionResourceAccess.ResourceState.CLOSE_FAILED) {
                    failureSnapshotPublished.countDown();
                }
            }
        });
        ExecutionResourceAccess.ResourceHandle resource = context.registerSessionResource(
            "late-close-failure-diagnostic", null, () -> {
                closeStarted.countDown();
                releaseClose.await();
                throw new IllegalStateException("injected late close failure");
            });

        try {
            java.util.List<LedgerExecutionResourceContext.DrainReport> initial =
                context.markOwnerQuiescentAndDrain(Duration.ZERO);
            assertEquals(initial.get(0).getState(), ExecutionResourceAccess.ResourceState.DRAINING);
            assertTrue(closeStarted.await(5, TimeUnit.SECONDS));

            releaseClose.countDown();
            assertTrue(failureSnapshotPublished.await(5, TimeUnit.SECONDS),
                "A late terminal close failure must update the host diagnostic");
            assertEquals(latest.get().getState(), ExecutionResourceAccess.ResourceState.CLOSE_FAILED);
            assertNotNull(latest.get().getCloseFailure());
            assertFalse(resource.isRetired(), "Failed close registrations must remain retained");
            assertEquals(ledger.size(), 1);
        } finally {
            releaseClose.countDown();
        }
    }

    @Test(groups = {"unit", "runtime"})
    public void sessionResourceRemainsQuarantinedUntilOwnerAndLeasesAreQuiescent() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger aborts = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();

        ExecutionResourceAccess.ResourceHandle resource = context.registerSessionResource(
            "jdbc/session-a", aborts::incrementAndGet, closes::incrementAndGet);
        ExecutionResourceAccess.Lease lease = resource.acquire();

        context.requestTermination();
        assertEquals(aborts.get(), 1);
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        expectThrows(IllegalStateException.class, () -> { resource.acquire(); });
        assertEquals(closes.get(), 0);

        LedgerExecutionResourceContext.DrainReport report =
            context.markOwnerQuiescentAndDrain(Duration.ZERO).get(0);
        assertEquals(report.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        assertEquals(report.getActiveLeases(), 1);
        assertEquals(closes.get(), 0);

        lease.close();
        awaitResourceClosed(resource, ledger);
        assertEquals(closes.get(), 1);
    }

    @Test(groups = {"unit", "runtime"})
    public void normalSessionExitClosesResourceWithoutInvokingAbort() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger aborts = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();

        ExecutionResourceAccess.ResourceHandle resource = context.registerSessionResource(
            "browser/session-a", aborts::incrementAndGet, closes::incrementAndGet);

        context.markOwnerQuiescentAndDrain(Duration.ofSeconds(1));
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(aborts.get(), 0);
        assertEquals(closes.get(), 1);
        assertEquals(ledger.size(), 0);
    }

    @Test(groups = {"unit", "runtime"})
    public void operationResourceClosesAfterItsLastLeaseIsReleased() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger closes = new AtomicInteger();

        ExecutionResourceAccess.OperationResource resource = context.registerOperationResource(
            "http/request-1", null, closes::incrementAndGet);
        ExecutionResourceAccess.Lease lease = resource.acquire();

        resource.close();
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        assertEquals(closes.get(), 0);

        lease.close();
        awaitResourceClosed(resource, ledger);
        assertEquals(closes.get(), 1);
    }


    @Test(groups = {"unit", "runtime"})
    public void interruptionDuringOneDrainDoesNotSkipLaterResources() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        ExecutionResourceAccess.ResourceHandle blocked = context.registerSessionResource(
            "blocked-first", null, null);
        ExecutionResourceAccess.Lease lease = blocked.acquire();
        AtomicInteger laterCloses = new AtomicInteger();
        CountDownLatch laterCloseCompleted = new CountDownLatch(1);
        ExecutionResourceAccess.ResourceHandle later = context.registerSessionResource(
            "ready-second", null, () -> {
                laterCloses.incrementAndGet();
                laterCloseCompleted.countDown();
            });

        Thread.currentThread().interrupt();
        try {
            context.markOwnerQuiescentAndDrain(Duration.ofSeconds(5));
            fail("Expected the interrupted drain to be reported");
        } catch (InterruptedException expected) {
            assertTrue(later.getState() == ExecutionResourceAccess.ResourceState.DRAINING
                    || later.getState() == ExecutionResourceAccess.ResourceState.CLOSED,
                "A later close must be dispatched without requiring the interrupted caller to wait");
            assertTrue(laterCloseCompleted.await(2, TimeUnit.SECONDS));
            long laterCloseDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (later.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                && System.nanoTime() < laterCloseDeadline) {
                Thread.yield();
            }
            assertEquals(later.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertEquals(laterCloses.get(), 1);
            assertEquals(blocked.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        } finally {
            Thread.interrupted();
            lease.close();
        }
        assertEquals(blocked.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }

    @Test(groups = {"unit", "runtime"})
    public void fatalCloseFailureDoesNotSkipLaterResources() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AssertionError fatal = new AssertionError("first close failed");
        AssertionError secondary = new AssertionError("second close failed");
        context.registerSessionResource("fatal-first", null, () -> {
            throw fatal;
        });
        ExecutionResourceAccess.ResourceHandle secondFailure = context.registerSessionResource(
            "fatal-second", null, () -> {
                throw secondary;
            });
        context.registerSessionResource("same-fatal-third", null, () -> {
            throw fatal;
        });
        AtomicInteger laterCloses = new AtomicInteger();
        ExecutionResourceAccess.ResourceHandle later = context.registerSessionResource(
            "ready-third", null, laterCloses::incrementAndGet);

        try {
            context.markOwnerQuiescentAndDrain(Duration.ofSeconds(1));
            fail("Expected the fatal close failure to be rethrown");
        } catch (AssertionError actual) {
            assertSame(actual, fatal);
            assertEquals(actual.getSuppressed().length, 1);
            assertSame(actual.getSuppressed()[0], secondary);
        }
        assertEquals(later.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(laterCloses.get(), 1);
        assertEquals(secondFailure.getState(), ExecutionResourceAccess.ResourceState.CLOSE_FAILED);
        assertEquals(ledger.size(), 3,
            "All failed registrations remain retained for diagnostics");
    }

    @Test(groups = {"unit", "runtime"})
    public void fatalCloseFailureRemainsObservableAfterInterruptedDrain() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        ExecutionResourceAccess.ResourceHandle blocked =
            context.registerSessionResource("blocked-first", null, null);
        ExecutionResourceAccess.Lease lease = blocked.acquire();
        AssertionError fatal = new AssertionError("close failed after interruption");
        CountDownLatch fatalCloseStarted = new CountDownLatch(1);
        CountDownLatch releaseFatalClose = new CountDownLatch(1);
        CountDownLatch fatalCloseCompleted = new CountDownLatch(1);
        AtomicReference<ExecutionResourceAccess.ResourceHandle> fatalResource =
            new AtomicReference<>();
        fatalResource.set(context.registerSessionResource("fatal-second", null, () -> {
            fatalCloseStarted.countDown();
            try {
                releaseFatalClose.await();
            } finally {
                fatalCloseCompleted.countDown();
            }
            throw fatal;
        }));
        CountDownLatch laterCloseCompleted = new CountDownLatch(1);
        AtomicInteger laterCloses = new AtomicInteger();
        ExecutionResourceAccess.ResourceHandle later = context.registerSessionResource(
            "ready-third", null, () -> {
                laterCloses.incrementAndGet();
                laterCloseCompleted.countDown();
            });

        Thread.currentThread().interrupt();
        try {
            try {
                context.markOwnerQuiescentAndDrain(Duration.ofSeconds(5));
                fail("Expected the interrupted drain to retain its partial report");
            } catch (LedgerExecutionResourceContext.DrainInterruptedException interrupted) {
                assertNotNull(interrupted.getCause());
                assertEquals(interrupted.getReports().size(), 3);
            }

            assertTrue(fatalCloseStarted.await(2, TimeUnit.SECONDS));
            assertTrue(laterCloseCompleted.await(2, TimeUnit.SECONDS),
                "A later resource must still be dispatched after the earlier interruption");
            long laterCloseDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (later.getState() != ExecutionResourceAccess.ResourceState.CLOSED
                && System.nanoTime() < laterCloseDeadline) {
                Thread.yield();
            }
            assertEquals(later.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertEquals(laterCloses.get(), 1);
        } finally {
            releaseFatalClose.countDown();
            Thread.interrupted();
            lease.close();
        }

        assertTrue(fatalCloseCompleted.await(2, TimeUnit.SECONDS));
        long fatalCloseDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (fatalResource.get().getState() != ExecutionResourceAccess.ResourceState.CLOSE_FAILED
            && System.nanoTime() < fatalCloseDeadline) {
            Thread.yield();
        }
        assertEquals(blocked.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(fatalResource.get().getState(), ExecutionResourceAccess.ResourceState.CLOSE_FAILED);
        assertSame(fatalResource.get().getCloseFailure(), fatal);
        assertEquals(ledger.size(), 1,
            "The failed registration remains retained for diagnostics");
    }

    @Test(groups = {"unit", "runtime"})
    public void requestTerminationContinuesAbortFanOutAfterRuntimeDispatchFailure() throws InterruptedException {
        IllegalStateException dispatchFailure = new IllegalStateException("first dispatch failed");
        IllegalArgumentException secondaryFailure = new IllegalArgumentException("second dispatch failed");
        AtomicInteger dispatches = new AtomicInteger();
        ResourceLedger ledger = new ResourceLedger("runtime-a", command -> {
            int attempt = dispatches.getAndIncrement();
            if (attempt == 0) {
                throw dispatchFailure;
            }
            if (attempt == 1) {
                throw secondaryFailure;
            }
            if (attempt == 2) {
                throw dispatchFailure;
            }
            command.run();
        });
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger firstAborts = new AtomicInteger();
        AtomicInteger secondAborts = new AtomicInteger();
        AtomicInteger thirdAborts = new AtomicInteger();
        AtomicInteger fourthAborts = new AtomicInteger();
        ExecutionResourceAccess.ResourceHandle first = context.registerSessionResource(
            "dispatch-fails-first", firstAborts::incrementAndGet, null);
        ExecutionResourceAccess.ResourceHandle second = context.registerSessionResource(
            "dispatch-fails-second", secondAborts::incrementAndGet, null);
        ExecutionResourceAccess.ResourceHandle third = context.registerSessionResource(
            "dispatch-fails-same-instance", thirdAborts::incrementAndGet, null);
        ExecutionResourceAccess.ResourceHandle fourth = context.registerSessionResource(
            "dispatch-succeeds", fourthAborts::incrementAndGet, null);

        try {
            context.requestTermination();
            fail("The first dispatch failure must be rethrown after abort fan-out");
        } catch (IllegalStateException actual) {
            assertSame(actual, dispatchFailure);
            assertEquals(actual.getSuppressed().length, 1);
            assertSame(actual.getSuppressed()[0], secondaryFailure);
        }

        assertEquals(dispatches.get(), 4);
        assertEquals(firstAborts.get(), 0);
        assertEquals(secondAborts.get(), 0);
        assertEquals(thirdAborts.get(), 0);
        assertEquals(fourthAborts.get(), 1);
        assertSame(first.getAbortFailure(), dispatchFailure);
        assertSame(second.getAbortFailure(), secondaryFailure);
        assertSame(third.getAbortFailure(), dispatchFailure);
        assertNull(fourth.getAbortFailure());

        context.markOwnerQuiescentAndDrain(Duration.ZERO);
        assertEquals(first.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(second.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(third.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(fourth.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }

    @Test(groups = {"unit", "runtime"})
    public void fatalAbortFailureTakesPrecedenceAfterRuntimeDispatchFailure() throws InterruptedException {
        IllegalStateException runtimeFailure = new IllegalStateException("runtime dispatch failed");
        AssertionError fatalFailure = new AssertionError("fatal dispatch failed");
        AtomicInteger dispatches = new AtomicInteger();
        ResourceLedger ledger = new ResourceLedger("runtime-a", command -> {
            int attempt = dispatches.getAndIncrement();
            if (attempt == 0) {
                throw runtimeFailure;
            }
            if (attempt == 1) {
                throw fatalFailure;
            }
            command.run();
        });
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger laterAborts = new AtomicInteger();
        context.registerSessionResource("runtime-failure", () -> { }, null);
        context.registerSessionResource("fatal-failure", () -> { }, null);
        ExecutionResourceAccess.ResourceHandle later = context.registerSessionResource(
            "after-both-failures", laterAborts::incrementAndGet, null);

        try {
            context.requestTermination();
            fail("Fatal failure must be rethrown after all abort attempts");
        } catch (AssertionError actual) {
            assertSame(actual, fatalFailure);
            assertEquals(actual.getSuppressed().length, 1);
            assertSame(actual.getSuppressed()[0], runtimeFailure);
        }

        assertEquals(dispatches.get(), 3);
        assertEquals(laterAborts.get(), 1);
        context.markOwnerQuiescentAndDrain(Duration.ZERO);
        assertEquals(later.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }

    @Test(groups = {"unit", "runtime"})
    public void requestTerminationIsIdempotent() throws InterruptedException {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger aborts = new AtomicInteger();
        ExecutionResourceAccess.ResourceHandle resource =
            context.registerSessionResource("idempotent", aborts::incrementAndGet, null);

        context.requestTermination();
        context.requestTermination();

        assertEquals(aborts.get(), 1);
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        context.markOwnerQuiescentAndDrain(Duration.ZERO);
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
    }

    @Test(groups = {"unit", "runtime"})
    public void requestTerminationAttemptsEveryAbortAndPreservesFatalFailures() throws InterruptedException {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AssertionError first = new AssertionError("first abort failed");
        AssertionError second = new AssertionError("second abort failed");
        context.registerSessionResource("first-error", () -> {
            throw first;
        }, null);
        context.registerSessionResource("second-error", () -> {
            throw second;
        }, null);
        context.registerSessionResource("same-first-error", () -> {
            throw first;
        }, null);

        try {
            context.requestTermination();
            fail("Expected fatal abort failure to be rethrown after fan-out");
        } catch (AssertionError expected) {
            assertSame(expected, first);
            assertEquals(expected.getSuppressed().length, 1);
            assertSame(expected.getSuppressed()[0], second);
        }

        context.markOwnerQuiescentAndDrain(Duration.ZERO);
        assertEquals(ledger.size(), 0);
    }

    @Test(groups = {"unit", "runtime"})
    public void sessionLeaseReleaseBeforeQuiescenceDoesNotDrainResource() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger closes = new AtomicInteger();
        ExecutionResourceAccess.ResourceHandle resource =
            context.registerSessionResource("early-release", null, closes::incrementAndGet);
        ExecutionResourceAccess.Lease lease = resource.acquire();

        lease.close();

        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.OPEN);
        assertEquals(closes.get(), 0);
        context.markOwnerQuiescentAndDrain(Duration.ofSeconds(1));
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(closes.get(), 1);
    }

    @Test(groups = {"unit", "runtime"})
    public void leaseAndOperationCloseAreIdempotent() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        AtomicInteger closes = new AtomicInteger();

        ExecutionResourceAccess.OperationResource resource =
            context.registerOperationResource("idempotent-operation", null, closes::incrementAndGet);
        ExecutionResourceAccess.Lease lease = resource.acquire();

        resource.close();
        resource.close();
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED);
        assertEquals(closes.get(), 0);

        lease.close();
        lease.close();
        awaitResourceClosed(resource, ledger);
        assertEquals(closes.get(), 1);
    }

    @Test(groups = {"unit", "runtime"}, expectedExceptions = IllegalArgumentException.class)
    public void rejectsNegativeOwnerDrainBudget() throws InterruptedException {
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(
            new ResourceLedger("runtime-a"), new ExecutionOwner("runtime-a", "session-a", 1));
        context.markOwnerQuiescentAndDrain(Duration.ofNanos(-1));
    }

    @Test(groups = {"unit", "runtime"})
    public void rejectsOverflowingDrainBudgetWithoutChangingLifecycleOrAdmission() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        ExecutionResourceAccess.ResourceHandle existing =
            context.registerSessionResource("existing", null, null);

        expectThrows(IllegalArgumentException.class, () -> {
            try {
                context.markOwnerQuiescentAndDrain(Duration.ofSeconds(Long.MAX_VALUE));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Budget validation must not interrupt the caller", interrupted);
            }
        });

        assertEquals(existing.getState(), ExecutionResourceAccess.ResourceState.OPEN,
            "An invalid budget must not partially transition existing registrations");
        ExecutionResourceAccess.ResourceHandle admittedAfterRejectedDrain =
            context.registerSessionResource("admitted-after-rejection", null, null);
        ExecutionResourceAccess.Lease lease = admittedAfterRejectedDrain.acquire();
        lease.close();

        context.markOwnerQuiescentAndDrain(Duration.ZERO);
        assertEquals(existing.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(admittedAfterRejectedDrain.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }

    private static void expectThrows(Class<? extends Throwable> expected, Runnable action) {
        try {
            action.run();
        } catch (Throwable actual) {
            assertTrue(expected.isInstance(actual),
                "Expected " + expected.getName() + " but received " + actual.getClass().getName());
            return;
        }
        fail("Expected " + expected.getName() + " to be thrown");
    }

    @Test(groups = {"unit", "runtime"})
    public void rejectsRegistrationAfterSessionTerminationAndForeignRuntimeOwner() {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);

        context.requestTermination();
        expectThrows(IllegalStateException.class,
            () -> { context.registerSessionResource("late", null, null); });

        expectThrows(IllegalArgumentException.class,
            () -> { new LedgerExecutionResourceContext(ledger,
                new ExecutionOwner("runtime-b", "session-b", 1)); });
    }
    @Test(groups = {"unit", "runtime"})
    public void requestTerminationClosesFacadeLeaseAdmissionBeforeAbortCallbacks() throws Exception {
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1);
        LedgerExecutionResourceContext context = new LedgerExecutionResourceContext(ledger, owner);
        CountDownLatch firstAbortEntered = new CountDownLatch(1);
        CountDownLatch releaseFirstAbort = new CountDownLatch(1);
        AtomicReference<Throwable> terminationFailure = new AtomicReference<>();

        context.registerSessionResource("first", () -> {
            firstAbortEntered.countDown();
            if (!releaseFirstAbort.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to release the first abort callback");
            }
        }, null);
        ExecutionResourceAccess.ResourceHandle second = context.registerSessionResource("second", null, null);

        Thread terminator = new Thread(() -> {
            try {
                context.requestTermination();
            } catch (Throwable failure) {
                terminationFailure.set(failure);
            }
        }, "resource-termination-test");

        terminator.start();
        try {
            assertTrue(firstAbortEntered.await(5, TimeUnit.SECONDS),
                "The first abort callback must block before the second lease admission is attempted");

            ExecutionResourceAccess.Lease unexpectedLease = null;
            try {
                unexpectedLease = second.acquire();
            } catch (IllegalStateException expected) {
                // Facade-level admission is already closed, even though the second
                // registration has not yet received its individual close request.
            }
            if (unexpectedLease != null) {
                unexpectedLease.close();
                fail("A later registration must not admit a lease during termination fan-out");
            }
        } finally {
            releaseFirstAbort.countDown();
            terminator.join(5000);
        }

        assertFalse(terminator.isAlive(), "Termination should finish after the blocked callback is released");
        assertNull(terminationFailure.get(), "Termination should not fail");

        context.markOwnerQuiescentAndDrain(Duration.ofSeconds(1));
        assertEquals(second.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }

    private static void awaitResourceClosed(ExecutionResourceAccess.ResourceHandle resource,
                                            ResourceLedger ledger) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while ((resource.getState() != ExecutionResourceAccess.ResourceState.CLOSED || ledger.size() != 0)
            && System.nanoTime() < deadline) {
            Thread.yield();
        }
        assertEquals(resource.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        assertEquals(ledger.size(), 0);
    }

}
