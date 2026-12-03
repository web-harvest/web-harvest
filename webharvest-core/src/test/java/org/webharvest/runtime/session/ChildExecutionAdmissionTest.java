/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.*;

/**
 * Deterministic latch/barrier coverage for inert capture and install-time admission.
 */
public class ChildExecutionAdmissionTest {

    @Test
    public void captureIsInertAndDoesNotPinAdmission() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        assertEquals(admission.getActiveLeaseCount(), 0);
        assertTrue(admission.isAdmissionOpen());
        admission.closeAdmission();
        assertTrue(awaitQuiescenceUnchecked(admission, Duration.ZERO));
        assertEquals(token.getOwner(), owner);
    }

    @Test
    public void installAdmitsOnlyWhileOpenAndReleasesLeaseOnClose() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        try (ChildExecutionScope scope = token.install()) {
            assertEquals(admission.getActiveLeaseCount(), 1);
            assertNotNull(scope.getContext());
            assertSame(ChildExecutionScope.current(), scope);
        }
        assertNull(ChildExecutionScope.current());
        assertEquals(admission.getActiveLeaseCount(), 0);
    }

    @Test
    public void closeAdmissionRacingInstallRejectsLateEntrantsBeforeUserCode() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        CyclicBarrier ready = new CyclicBarrier(2);
        CountDownLatch installerFinished = new CountDownLatch(1);
        AtomicReference<Throwable> installFailure = new AtomicReference<>();
        AtomicBoolean userCodeEntered = new AtomicBoolean();

        Thread installer = new Thread(() -> {
            try {
                ready.await(5, TimeUnit.SECONDS);
                token.run(scope -> userCodeEntered.set(true));
            } catch (Throwable failure) {
                installFailure.set(failure);
            } finally {
                installerFinished.countDown();
            }
        }, "child-install-race");

        installer.start();
        ready.await(5, TimeUnit.SECONDS);
        admission.closeAdmission();
        assertTrue(installerFinished.await(5, TimeUnit.SECONDS));
        installer.join(5_000L);

        if (userCodeEntered.get()) {
            assertNull(installFailure.get());
            assertEquals(admission.getActiveLeaseCount(), 0);
        } else {
            assertNotNull(installFailure.get());
            assertTrue(installFailure.get() instanceof ChildExecutionAdmissionException);
            assertEquals(
                ((ChildExecutionAdmissionException) installFailure.get()).getReason(),
                ChildExecutionAdmissionException.Reason.ADMISSION_CLOSED);
        }
        assertTrue(awaitQuiescenceUnchecked(admission, Duration.ofSeconds(1)));
    }

    @Test
    public void staleGenerationIsRejectedBeforeUserCode() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionOwner stale = new ExecutionOwner("runtime-a", "session-a", 2L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);

        try {
            ExecutionContextToken.of(
                stale, ExecutionDeadline.unbounded(stale), null, admission, ImmutableExecutionInputs.empty());
            fail("Token construction must reject a mismatched admission owner");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Admission owner"));
        }

        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());
        admission.closeAdmission();
        try {
            token.install();
            fail("Closed admission must reject install");
        } catch (ChildExecutionAdmissionException expected) {
            assertEquals(expected.getReason(), ChildExecutionAdmissionException.Reason.ADMISSION_CLOSED);
        }
    }

    @Test
    public void expiredDeadlineBetweenCaptureAndInstallRejectsBeforeEntry() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.after(owner, Duration.ZERO), null, admission,
            ImmutableExecutionInputs.empty());

        AtomicBoolean entered = new AtomicBoolean();
        try {
            token.run(scope -> entered.set(true));
            fail("Expired deadline must reject install");
        } catch (ChildExecutionAdmissionException expected) {
            assertEquals(expected.getReason(), ChildExecutionAdmissionException.Reason.DEADLINE_EXPIRED);
        }
        assertFalse(entered.get());
        assertEquals(admission.getActiveLeaseCount(), 0);
    }

    @Test
    public void nestedChildCapturesReuseOneOwnerBoundDeadlineBudget() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionDeadline deadline = ExecutionDeadline.after(owner, Duration.ofSeconds(30));
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);

        try (ActiveExecutionCapture rootCapture = ActiveExecutionCapture.install(
                owner, deadline, null, admission, null, null, null)) {
            ExecutionContextToken firstChild = ExecutionContextToken.capture();
            assertSame(firstChild.getDeadline(), deadline);

            firstChild.run(childScope -> {
                assertSame(childScope.getContext().getExecutionDeadline(), deadline,
                    "The first child must retain the original monotonic deadline instance");

                ExecutionContextToken nestedChild = ExecutionContextToken.capture();
                assertSame(nestedChild.getDeadline(), deadline,
                    "Nested capture must not create or reset a deadline");

                nestedChild.run(grandchildScope ->
                    assertSame(grandchildScope.getContext().getExecutionDeadline(), deadline,
                        "Every nested child must consume the same owner-bound time budget"));
            });
        }

        assertEquals(admission.getActiveLeaseCount(), 0,
            "Nested child leases must all retire after physical completion");
    }

    @Test
    public void logicalCancelWithoutPhysicalExitKeepsLeaseUntilFinally() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        AtomicBoolean logicalCancelObserved = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            try {
                token.run(scope -> {
                    started.countDown();
                    awaitLatch(release);
                    logicalCancelObserved.set(true);
                });
            } finally {
                finished.countDown();
            }
        }, "child-logical-cancel");
        worker.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertEquals(admission.getActiveLeaseCount(), 1);
        // A logical/cooperative cancel signal must not drop the lease before physical exit.
        admission.closeAdmission();
        assertEquals(admission.getActiveLeaseCount(), 1);
        assertFalse(finished.await(20, TimeUnit.MILLISECONDS),
            "Child must still be physically inside the installed scope");
        release.countDown();
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        worker.join(5_000L);
        assertTrue(logicalCancelObserved.get());
        assertEquals(admission.getActiveLeaseCount(), 0);
        assertTrue(admission.awaitQuiescence(Duration.ZERO));
    }

    @Test
    public void exceptionAndInterruptionReleaseLeaseAndClearInstalledScope() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        try {
            token.run(scope -> {
                throw new IllegalStateException("boom");
            });
            fail("Expected failure to propagate");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "boom");
        }
        assertNull(ChildExecutionScope.current());
        assertEquals(admission.getActiveLeaseCount(), 0);

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        AtomicBoolean interruptObserved = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            try {
                token.run(scope -> {
                    started.countDown();
                    try {
                        Thread.sleep(60_000L);
                    } catch (InterruptedException expected) {
                        interruptObserved.set(true);
                        Thread.currentThread().interrupt();
                    }
                });
            } finally {
                interrupted.countDown();
            }
        }, "child-interrupt-worker");
        worker.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));
        worker.interrupt();
        assertTrue(interrupted.await(5, TimeUnit.SECONDS));
        worker.join(5_000L);
        assertTrue(interruptObserved.get());
        assertNull(ChildExecutionScope.current());
        assertEquals(admission.getActiveLeaseCount(), 0);
    }

    @Test
    public void twoChildrenOnDifferentWorkersGetDistinctConfinedContexts() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner,
            ExecutionDeadline.unbounded(owner),
            null,
            admission,
            ImmutableExecutionInputs.builder().put("shared", "snapshot").build());

        CyclicBarrier bothInstalled = new CyclicBarrier(2);
        CountDownLatch done = new CountDownLatch(2);
        AtomicReference<ScraperContext> leftContext = new AtomicReference<>();
        AtomicReference<ScraperContext> rightContext = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Thread left = new Thread(() -> runChildCapture(token, bothInstalled, leftContext, failure, done),
            "child-left");
        Thread right = new Thread(() -> runChildCapture(token, bothInstalled, rightContext, failure, done),
            "child-right");
        left.start();
        right.start();
        assertTrue(done.await(5, TimeUnit.SECONDS));
        left.join(5_000L);
        right.join(5_000L);

        assertNull(failure.get(), String.valueOf(failure.get()));
        assertNotNull(leftContext.get());
        assertNotNull(rightContext.get());
        assertNotSame(leftContext.get(), rightContext.get());
        assertEquals(admission.getActiveLeaseCount(), 0);
    }

    @Test
    public void immutableInputsAreVisibleAndLaterParentMutationIsInvisible() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ScraperContext parent = new ScraperContext();
        parent.setExecutionOwner(owner);
        parent.setExecutionDeadline(ExecutionDeadline.unbounded(owner));
        CountDownLatch childDone = new CountDownLatch(1);
        AtomicReference<Throwable> childFailure = new AtomicReference<>();
        try (ScraperContext.ThreadConfinement confinement = parent.confineVariableAccessToCurrentThread();
             ActiveExecutionCapture captureBinding = ActiveExecutionCapture.install(
                 owner, ExecutionDeadline.unbounded(owner), null, admission, null, null, null)) {
            parent.setLocalVar("name", "parent-live");
            ExecutionContextToken token = ExecutionContextToken.capture(
                ImmutableExecutionInputs.builder().put("name", "captured").build());
            parent.setLocalVar("name", "parent-mutated");

            Thread child = new Thread(() -> {
                try {
                    token.run(scope -> {
                        assertEquals(scope.getContext().getVar("name").toString(), "captured");
                        try {
                            parent.getVar("name");
                            fail("Parent context must remain confined to its owning worker");
                        } catch (IllegalStateException expected) {
                            assertTrue(expected.getMessage().contains("confined"));
                        }
                    });
                } catch (Throwable failure) {
                    childFailure.set(failure);
                } finally {
                    childDone.countDown();
                }
            }, "child-input-snapshot");
            child.start();
            assertTrue(childDone.await(5, TimeUnit.SECONDS));
            child.join(5_000L);
            assertNull(childFailure.get(), String.valueOf(childFailure.get()));
            assertEquals(parent.getVar("name").toString(), "parent-mutated");
        }
    }

    @Test
    public void rejectsNonScalarImmutableInputs() {
        try {
            ImmutableExecutionInputs.builder().put("bad", new Object());
            fail("Non-scalar inputs must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("scalar"));
        }
    }

    @Test
    public void awaitQuiescenceWaitsForActiveChildLease() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        CountDownLatch childStarted = new CountDownLatch(1);
        CountDownLatch allowExit = new CountDownLatch(1);
        AtomicInteger observedActive = new AtomicInteger();
        Thread child = new Thread(() -> token.run(scope -> {
            childStarted.countDown();
            awaitLatch(allowExit);
        }), "child-quiescence");
        child.start();
        assertTrue(childStarted.await(5, TimeUnit.SECONDS));
        admission.closeAdmission();
        observedActive.set(admission.getActiveLeaseCount());
        assertEquals(observedActive.get(), 1);
        assertFalse(admission.awaitQuiescence(Duration.ZERO));

        Thread waiter = new Thread(() -> awaitQuiescenceUnchecked(admission, Duration.ofSeconds(5)),
            "child-quiescence-waiter");
        waiter.start();
        allowExit.countDown();
        waiter.join(5_000L);
        child.join(5_000L);
        assertEquals(admission.getActiveLeaseCount(), 0);
        assertTrue(admission.awaitQuiescence(Duration.ZERO));
    }

    private static void runChildCapture(ExecutionContextToken token,
                                        CyclicBarrier bothInstalled,
                                        AtomicReference<ScraperContext> sink,
                                        AtomicReference<Throwable> failure,
                                        CountDownLatch done) {
        try {
            token.run(scope -> {
                sink.set(scope.getContext());
                try {
                    bothInstalled.await(5, TimeUnit.SECONDS);
                } catch (Exception barrierFailure) {
                    throw new IllegalStateException("Barrier failed", barrierFailure);
                }
                Variable value = scope.getContext().getVar("shared");
                assertEquals(value.toString(), "snapshot");
                scope.getContext().setLocalVar("worker", Thread.currentThread().getName());
            });
        } catch (Throwable error) {
            failure.compareAndSet(null, error);
        } finally {
            done.countDown();
        }
    }

    private static boolean awaitQuiescenceUnchecked(ChildExecutionAdmission admission, Duration timeout) {
        try {
            return admission.awaitQuiescence(timeout);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fail("Unexpected interruption while awaiting child quiescence");
            return false;
        }
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fail("Unexpected interruption while awaiting latch");
        }
    }
}
