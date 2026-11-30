package org.webharvest.runtime.resource;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class RuntimeResourceManagerTest {

    private static <T extends Throwable> T assertThrows(Class<T> expected, Runnable action) {
        try {
            action.run();
        } catch (Throwable actual) {
            if (expected.isInstance(actual)) {
                return expected.cast(actual);
            }
            throw new AssertionError("Unexpected exception type: " + actual.getClass().getName(), actual);
        }
        throw new AssertionError("Expected exception type: " + expected.getName());
    }

    @Test
    public void closesResourcesInReverseRegistrationOrderExactlyOnce() {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        List<String> closed = new ArrayList<>();
        manager.register("first", () -> closed.add("first"));
        manager.register("second", () -> closed.add("second"));

        manager.close();
        manager.close();

        assertEquals(closed, Arrays.asList("second", "first"));
        assertEquals(manager.getRegisteredCount(), 0);
        assertTrue(manager.isClosed());
    }

    @Test
    public void rejectsDuplicateIdsAndDuplicateResourceInstances() {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        AutoCloseable first = () -> { };
        manager.register("first", first);

        assertThrows(IllegalStateException.class, () -> manager.register("first", () -> { }));
        assertThrows(IllegalStateException.class, () -> manager.register("second", first));
        assertEquals(manager.getRegisteredCount(), 1);
        manager.close();
    }

    @Test
    public void closesLateResourceImmediatelyAndRejectsRegistration() {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        manager.close();
        AtomicBoolean closed = new AtomicBoolean();

        assertThrows(IllegalStateException.class,
            () -> manager.register("late", () -> closed.set(true)));

        assertTrue(closed.get());
        assertTrue(manager.isClosed());
        assertEquals(manager.getRegisteredCount(), 0);
    }

    @Test
    public void concurrentCloseWaitsUntilTheFirstRetirementCompletes() throws Exception {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        manager.register("blocking", () -> {
            closeStarted.countDown();
            if (!releaseClose.await(3, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for test release");
            }
        });

        ExecutorService callers = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = callers.submit(() -> manager.close());
            assertTrue(closeStarted.await(2, TimeUnit.SECONDS));
            Future<?> second = callers.submit(() -> manager.close());

            try {
                second.get(100, TimeUnit.MILLISECONDS);
                throw new AssertionError("Concurrent close returned before resource retirement completed");
            } catch (TimeoutException expected) {
                // The second caller must wait for the first caller's close actions.
            }

            releaseClose.countDown();
            first.get(2, TimeUnit.SECONDS);
            second.get(2, TimeUnit.SECONDS);
            assertTrue(manager.isClosed());
            assertEquals(manager.getRegisteredCount(), 0);
        } finally {
            releaseClose.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    public void boundedCloseReportsTimeoutAndPublishesCompletionAfterBlockedActionReturns() throws Exception {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        manager.register("blocking", () -> {
            closeStarted.countDown();
            releaseClose.await();
        });

        try {
            RuntimeResourceManager.CloseResult pending = manager.close(Duration.ofMillis(50));

            assertFalse(pending.isComplete());
            assertTrue(manager.isClosed(), "Registration admission must close before retirement starts");
            assertFalse(manager.isCloseCompleted(), "A timed-out close must not be reported as complete");
            assertEquals(manager.getRegisteredCount(), 0);
            assertTrue(closeStarted.await(2, TimeUnit.SECONDS));

            releaseClose.countDown();
            RuntimeResourceManager.CloseResult completed = manager.close(Duration.ofSeconds(2));

            assertTrue(completed.isComplete());
            assertEquals(completed.getFailure(), null);
            assertTrue(manager.isCloseCompleted());
            assertTrue(manager.getCloseResult().isComplete());
        } finally {
            releaseClose.countDown();
        }
    }

    @Test
    public void boundedCloseWaitsForRejectedRegistrationCloseRacingRetirement() throws Exception {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        CountDownLatch registeredCloseStarted = new CountDownLatch(1);
        CountDownLatch releaseRegisteredClose = new CountDownLatch(1);
        CountDownLatch lateCloseStarted = new CountDownLatch(1);
        CountDownLatch releaseLateClose = new CountDownLatch(1);
        manager.register("registered", () -> {
            registeredCloseStarted.countDown();
            releaseRegisteredClose.await();
        });

        ExecutorService callers = Executors.newSingleThreadExecutor();
        try {
            RuntimeResourceManager.CloseResult pending = manager.close(Duration.ofMillis(50));
            assertFalse(pending.isComplete());
            assertTrue(registeredCloseStarted.await(2, TimeUnit.SECONDS));

            Future<?> lateRegistration = callers.submit(() -> manager.register("late", () -> {
                lateCloseStarted.countDown();
                releaseLateClose.await();
            }));
            assertTrue(lateCloseStarted.await(2, TimeUnit.SECONDS));

            releaseRegisteredClose.countDown();
            RuntimeResourceManager.CloseResult stillPending = manager.close(Duration.ofMillis(50));
            assertFalse(stillPending.isComplete(),
                "Retirement must include a rejected registration whose immediate close is still running");

            releaseLateClose.countDown();
            Throwable rejection = failureOf(lateRegistration);
            assertTrue(rejection instanceof IllegalStateException);

            RuntimeResourceManager.CloseResult completed = manager.close(Duration.ofSeconds(2));
            assertTrue(completed.isComplete());
            assertTrue(manager.getCloseResult().isComplete());
        } finally {
            releaseRegisteredClose.countDown();
            releaseLateClose.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    public void boundedClosePublishesFailuresAfterBackgroundRetirementCompletes() throws Exception {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        CountDownLatch closeStarted = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        RuntimeException failure = new IllegalStateException("controlled close failure");
        manager.register("blocking-failure", () -> {
            closeStarted.countDown();
            releaseClose.await();
            throw failure;
        });

        try {
            RuntimeResourceManager.CloseResult pending = manager.close(Duration.ZERO);
            assertFalse(pending.isComplete());
            assertTrue(closeStarted.await(2, TimeUnit.SECONDS));
            releaseClose.countDown();

            RuntimeResourceManager.CloseResult completed = manager.close(Duration.ofSeconds(2));
            assertTrue(completed.isComplete());
            Throwable aggregate = completed.getFailure();
            assertTrue(aggregate instanceof IllegalStateException);
            assertEquals(aggregate.getSuppressed().length, 1);
            assertSame(aggregate.getSuppressed()[0].getCause(), failure);
            assertSame(manager.getCloseResult().getFailure(), aggregate);
        } finally {
            releaseClose.countDown();
        }
    }

    @Test
    public void fatalCloseErrorIsRetainedForConcurrentCallersAndRemainingResourcesAreAttempted()
            throws Exception {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        CountDownLatch firstCloseStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstClose = new CountDownLatch(1);
        AtomicBoolean beforeFatalClosed = new AtomicBoolean();
        AtomicBoolean afterFatalClosed = new AtomicBoolean();
        AssertionError fatal = new AssertionError("fatal close failure");

        manager.register("after-fatal", () -> afterFatalClosed.set(true));
        manager.register("fatal", () -> {
            throw fatal;
        });
        manager.register("before-fatal", () -> {
            beforeFatalClosed.set(true);
            firstCloseStarted.countDown();
            if (!releaseFirstClose.await(3, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for test release");
            }
        });

        ExecutorService callers = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = callers.submit(() -> manager.close());
            assertTrue(firstCloseStarted.await(2, TimeUnit.SECONDS));
            Future<?> second = callers.submit(() -> manager.close());

            try {
                second.get(100, TimeUnit.MILLISECONDS);
                throw new AssertionError("Concurrent close must observe the same fatal failure");
            } catch (TimeoutException expected) {
                // The second caller must wait for the first caller's terminal outcome.
            }

            releaseFirstClose.countDown();
            Throwable firstFailure = failureOf(first);
            Throwable secondFailure = failureOf(second);

            assertSame(firstFailure, fatal);
            assertSame(secondFailure, fatal);
            assertTrue(beforeFatalClosed.get());
            assertTrue(afterFatalClosed.get());
            assertSame(assertThrows(AssertionError.class, manager::close), fatal);
        } finally {
            releaseFirstClose.countDown();
            callers.shutdownNow();
        }
    }

    private static Throwable failureOf(Future<?> future) throws Exception {
        try {
            future.get(2, TimeUnit.SECONDS);
            throw new AssertionError("Expected resource close failure");
        } catch (java.util.concurrent.ExecutionException failure) {
            return failure.getCause();
        }
    }

    @Test
    public void closeResultIdentifiesEveryFailedRuntimeResourceWithoutExceptionMessages() throws Exception {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        manager.register("database/pool", () -> {
            throw new IOException("sensitive database endpoint");
        });
        manager.register("http/client", () -> {
            throw new IllegalArgumentException("sensitive request detail");
        });

        RuntimeResourceManager.CloseResult result = manager.close(Duration.ofSeconds(2));

        assertTrue(result.isComplete());
        assertEquals(result.getFailures().size(), 2);
        RuntimeResourceManager.CloseFailureDiagnostic first = result.getFailures().get(0);
        RuntimeResourceManager.CloseFailureDiagnostic second = result.getFailures().get(1);
        assertEquals(first.getResourceId(), "http/client");
        assertEquals(first.getFailureType(), IllegalStateException.class.getName());
        assertEquals(first.getCauseType(), IllegalArgumentException.class.getName());
        assertEquals(second.getResourceId(), "database/pool");
        assertEquals(second.getFailureType(), IllegalStateException.class.getName());
        assertEquals(second.getCauseType(), IOException.class.getName());
        assertTrue(result.getFailure() instanceof IllegalStateException,
            "The aggregate Throwable remains available for detailed local diagnostics");
    }

    @Test
    public void lateProviderCloseInterruptionRestoresCallingThreadInterruptFlag() {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        manager.close();

        try {
            IllegalStateException rejected = assertThrows(IllegalStateException.class,
                () -> manager.register("late-interrupted", () -> {
                    throw new InterruptedException("controlled provider-close interruption");
                }));

            assertTrue(Thread.currentThread().isInterrupted(),
                "A provider close interruption must be restored at the resource-manager boundary");
            assertEquals(rejected.getSuppressed().length, 1);
            assertTrue(rejected.getSuppressed()[0].getCause() instanceof InterruptedException);
        } finally {
            // Do not leak the test thread's interrupt flag into the TestNG worker.
            Thread.interrupted();
        }
    }

    @Test
    public void closeBatchAttemptsRemainingResourcesBeforeRestoringProviderInterruption() {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        AtomicBoolean laterCloseSawInterrupt = new AtomicBoolean(true);
        manager.register("later", () -> laterCloseSawInterrupt.set(Thread.currentThread().isInterrupted()));
        manager.register("interrupted", () -> {
            Thread.currentThread().interrupt();
            throw new InterruptedException("controlled provider-close interruption");
        });

        try {
            assertThrows(IllegalStateException.class, manager::close);
            assertFalse(laterCloseSawInterrupt.get(),
                "One provider's interruption must not prevent later close actions from being attempted");
            assertTrue(Thread.currentThread().isInterrupted(),
                "The retirement boundary must restore the interruption after all close actions");
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    public void attemptsEveryCloseAndRetainsAggregateFailure() {
        RuntimeResourceManager manager = new RuntimeResourceManager();
        AtomicBoolean secondClosed = new AtomicBoolean();
        manager.register("first", () -> {
            throw new IllegalStateException("first close failed");
        });
        manager.register("second", () -> secondClosed.set(true));

        RuntimeException failure = assertThrows(IllegalStateException.class, manager::close);
        assertTrue(secondClosed.get());
        assertEquals(failure.getSuppressed().length, 1);
        RuntimeException repeated = assertThrows(IllegalStateException.class, manager::close);
        assertSame(repeated, failure);
    }
}
