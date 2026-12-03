/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

/**
 * Reused-worker regression coverage for child execution ThreadLocal cleanup.
 */
public class ChildExecutionWorkerReuseTest {

    @Test
    public void reusedWorkerClearsScopeAndCaptureAfterSuccessFailureInterruptionAndCancellation()
            throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            worker.submit(() -> withCapturedToken(owner, admission, token ->
                token.run(scope -> {
                    assertSame(ChildExecutionScope.current(), scope);
                    assertNotNull(ActiveExecutionCapture.current());
                }))).get(5, TimeUnit.SECONDS);

            worker.submit(() -> withCapturedToken(owner, admission, token -> {
                try {
                    token.run(scope -> {
                        assertSame(ChildExecutionScope.current(), scope);
                        throw new IllegalStateException("expected child failure");
                    });
                    fail("Expected child failure to propagate");
                } catch (IllegalStateException expected) {
                    assertEquals(expected.getMessage(), "expected child failure");
                }
            })).get(5, TimeUnit.SECONDS);

            worker.submit(() -> withCapturedToken(owner, admission, token -> {
                try {
                    token.wrap(() -> {
                        assertNotNull(ChildExecutionScope.current());
                        Thread.currentThread().interrupt();
                        throw new InterruptedException("expected child interruption");
                    }).call();
                    fail("Expected interruption to propagate");
                } catch (InterruptedException expected) {
                    assertTrue(Thread.currentThread().isInterrupted(),
                        "The child interruption signal must remain visible to the caller");
                    Thread.interrupted();
                } catch (Exception unexpected) {
                    throw new AssertionError("Unexpected checked child failure", unexpected);
                }
            })).get(5, TimeUnit.SECONDS);

            CountDownLatch childStarted = new CountDownLatch(1);
            CountDownLatch childExited = new CountDownLatch(1);
            AtomicBoolean cancellationInterruptObserved = new AtomicBoolean();
            Future<?> cancelled = worker.submit(() -> {
                try {
                    withCapturedToken(owner, admission, token -> token.run(scope -> {
                        childStarted.countDown();
                        try {
                            new CountDownLatch(1).await();
                        } catch (InterruptedException expected) {
                            cancellationInterruptObserved.set(true);
                            Thread.currentThread().interrupt();
                        }
                    }));
                } finally {
                    assertCleanWorkerContext();
                    childExited.countDown();
                }
            });

            assertTrue(childStarted.await(5, TimeUnit.SECONDS));
            assertEquals(admission.getActiveLeaseCount(), 1);
            assertTrue(cancelled.cancel(true));
            assertTrue(childExited.await(5, TimeUnit.SECONDS),
                "Future cancellation must not be confused with physical child exit");
            assertTrue(cancellationInterruptObserved.get());
            assertEquals(admission.getActiveLeaseCount(), 0);

            worker.submit(() -> {
                assertCleanWorkerContext();
                assertFalse(Thread.currentThread().isInterrupted(),
                    "A cancelled child must not leak its interrupt flag into the next pooled task");
            }).get(5, TimeUnit.SECONDS);
            admission.closeAdmission();
            assertTrue(admission.awaitQuiescence(Duration.ZERO));
        } finally {
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }
    }


    private static void withCapturedToken(ExecutionOwner owner,
                                          ChildExecutionAdmission admission,
                                          Consumer<ExecutionContextToken> action) {
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(owner);
        try (ActiveExecutionCapture binding = ActiveExecutionCapture.install(
                owner, deadline, null, admission, null, null, null)) {
            action.accept(ExecutionContextToken.capture());
            assertSame(ActiveExecutionCapture.current(), binding,
                "Child cleanup must restore the enclosing service-worker capture");
        }
        assertCleanWorkerContext();
    }

    private static void assertCleanWorkerContext() {
        assertNull(ChildExecutionScope.current(), "No child scope may leak to the next task");
        assertNull(ActiveExecutionCapture.current(), "No capture binding may leak to the next task");
    }
}
