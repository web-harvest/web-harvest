package org.webharvest.server.manager;

import org.testng.annotations.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.testng.Assert.*;

/**
 * Deterministic tests for the execution worker's cooperative pause checkpoints.
 */
public class ExecutionJobTest {

    @Test
    public void pauseIsNotAcknowledgedUntilWorkerEntersCheckpoint() throws Exception {
        ExecutionJob job = new ExecutionJob("execution-1", "test.xml", "<config/>");
        CountDownLatch acknowledged = new CountDownLatch(1);
        CountDownLatch continued = new CountDownLatch(1);
        job.setPauseAcknowledgement(acknowledged::countDown);
        job.pause();

        assertEquals(job.getStatus(), "PAUSE_REQUESTED");
        assertTrue(job.isPaused());

        Thread worker = new Thread(() -> {
            try {
                job.checkpoint();
                continued.countDown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "pause-checkpoint-test");
        worker.start();

        assertTrue(acknowledged.await(2, TimeUnit.SECONDS), "Worker must acknowledge the pause");
        assertEquals(job.getStatus(), "PAUSED");
        assertFalse(continued.await(100, TimeUnit.MILLISECONDS), "Worker must remain blocked while paused");

        job.resume();
        assertTrue(continued.await(2, TimeUnit.SECONDS), "Worker must continue after resume");
        worker.join(2000);
        assertFalse(worker.isAlive());
        assertEquals(job.getStatus(), "RUNNING");
    }

    @Test
    public void resumePublishesRunningBeforeWorkerContinues() throws Exception {
        ExecutionJob job = new ExecutionJob("execution-resume-order", "test.xml", "<config/>");
        CountDownLatch paused = new CountDownLatch(1);
        CountDownLatch completed = new CountDownLatch(1);
        AtomicBoolean workerContinued = new AtomicBoolean();
        List<String> events = new CopyOnWriteArrayList<>();
        job.setPauseAcknowledgement(() -> {
            events.add("PAUSED");
            paused.countDown();
        });
        job.pause();

        Thread worker = new Thread(() -> {
            try {
                job.checkpoint();
                workerContinued.set(true);
                job.setStatus("COMPLETED");
                events.add("COMPLETED");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                completed.countDown();
            }
        }, "resume-event-order-test");
        worker.start();

        assertTrue(paused.await(2, TimeUnit.SECONDS), "Worker must acknowledge PAUSED");

        assertTrue(job.requestResume(() -> {
            assertFalse(workerContinued.get(),
                    "Worker must remain blocked until RUNNING has been published");
            events.add("RUNNING");
        }), "A paused job must accept the resume request");

        assertTrue(completed.await(2, TimeUnit.SECONDS), "Worker must complete after resume");
        worker.join(2000);
        assertFalse(worker.isAlive(), "Worker must terminate after completion");
        assertEquals(events, List.of("PAUSED", "RUNNING", "COMPLETED"));
    }

    @Test
    public void rejectedResumeDoesNotPublishRunning() {
        ExecutionJob job = new ExecutionJob("execution-rejected-resume", "test.xml", "<config/>");
        AtomicBoolean runningPublished = new AtomicBoolean();

        assertFalse(job.requestResume(() -> runningPublished.set(true)),
                "A job without a pending pause must reject resume");
        assertFalse(runningPublished.get(), "Rejected resume must not publish RUNNING");
        assertEquals(job.getStatus(), "PENDING");

        job.pause();
        job.stop();
        assertFalse(job.requestResume(() -> runningPublished.set(true)),
                "A stopped job must reject resume");
        assertFalse(runningPublished.get(), "Stopped resume must not publish RUNNING");
        assertEquals(job.getStatus(), "STOPPED");
    }

    @Test
    public void failedResumePublicationKeepsWorkerPaused() throws Exception {
        ExecutionJob job = new ExecutionJob("execution-resume-publication-failure", "test.xml", "<config/>");
        CountDownLatch paused = new CountDownLatch(1);
        CountDownLatch completed = new CountDownLatch(1);
        AtomicBoolean workerContinued = new AtomicBoolean();
        job.setPauseAcknowledgement(paused::countDown);
        job.pause();

        Thread worker = new Thread(() -> {
            try {
                job.checkpoint();
                workerContinued.set(true);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                completed.countDown();
            }
        }, "resume-publication-failure-test");
        worker.start();

        assertTrue(paused.await(2, TimeUnit.SECONDS), "Worker must acknowledge PAUSED");
        try {
            job.requestResume(() -> {
                throw new IllegalStateException("Unable to publish RUNNING");
            });
            fail("A failed RUNNING publication must abort resume");
        } catch (IllegalStateException expectedFailure) {
            assertEquals(expectedFailure.getMessage(), "Unable to publish RUNNING");
        }

        assertTrue(job.isPaused(), "Worker must remain paused after publication failure");
        assertEquals(job.getStatus(), "PAUSED", "Previous acknowledged state must be restored");
        assertFalse(workerContinued.get(), "Worker must not continue after failed publication");

        assertTrue(job.requestResume(() -> { }), "A later valid resume must be accepted");
        assertTrue(completed.await(2, TimeUnit.SECONDS), "Worker must continue after valid resume");
        worker.join(2000);
        assertFalse(worker.isAlive(), "Worker must terminate after valid resume");
    }

    @Test
    public void concurrentResumeRequestsPublishOnlyOneRunningTransition() throws Exception {
        ExecutionJob job = new ExecutionJob("execution-concurrent-resume", "test.xml", "<config/>");
        CountDownLatch paused = new CountDownLatch(1);
        CountDownLatch completed = new CountDownLatch(1);
        CountDownLatch publicationStarted = new CountDownLatch(1);
        CountDownLatch finishPublication = new CountDownLatch(1);
        CountDownLatch secondAttemptStarted = new CountDownLatch(1);
        AtomicBoolean firstAccepted = new AtomicBoolean();
        AtomicBoolean secondAccepted = new AtomicBoolean();
        AtomicInteger publications = new AtomicInteger();
        job.setPauseAcknowledgement(paused::countDown);
        job.pause();

        Thread worker = new Thread(() -> {
            try {
                job.checkpoint();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                completed.countDown();
            }
        }, "concurrent-resume-worker-test");
        worker.start();
        assertTrue(paused.await(2, TimeUnit.SECONDS), "Worker must acknowledge PAUSED");

        Thread firstResumer = new Thread(() -> firstAccepted.set(job.requestResume(() -> {
            publications.incrementAndGet();
            publicationStarted.countDown();
            try {
                if (!finishPublication.await(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to finish RUNNING publication");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        })), "first-resume-request-test");
        firstResumer.start();
        assertTrue(publicationStarted.await(2, TimeUnit.SECONDS),
                "First resume must enter its publication callback");

        Thread secondResumer = new Thread(() -> {
            secondAttemptStarted.countDown();
            secondAccepted.set(job.requestResume(publications::incrementAndGet));
        }, "second-resume-request-test");
        secondResumer.start();
        assertTrue(secondAttemptStarted.await(2, TimeUnit.SECONDS),
                "Second resume request must be started");
        finishPublication.countDown();

        firstResumer.join(2000);
        secondResumer.join(2000);
        assertFalse(firstResumer.isAlive(), "First resume request must terminate");
        assertFalse(secondResumer.isAlive(), "Second resume request must terminate");
        assertTrue(firstAccepted.get(), "Exactly one concurrent resume request must be accepted");
        assertFalse(secondAccepted.get(), "The competing resume request must be rejected");
        assertEquals(publications.get(), 1, "Only the accepted resume may publish RUNNING");
        assertTrue(completed.await(2, TimeUnit.SECONDS), "Worker must continue after accepted resume");
    }

    @Test
    public void stopWhilePausedWakesWorkerAndPreservesStopOutcome() throws Exception {
        ExecutionJob job = new ExecutionJob("execution-2", "test.xml", "<config/>");
        CountDownLatch acknowledged = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        job.setPauseAcknowledgement(acknowledged::countDown);
        job.pause();

        Thread worker = new Thread(() -> {
            try {
                job.checkpoint();
                fail("A stopped worker must not leave the checkpoint normally");
            } catch (InterruptedException expected) {
                interrupted.set(true);
            }
        }, "stop-paused-checkpoint-test");
        job.setExecutionThread(worker);
        worker.start();

        assertTrue(acknowledged.await(2, TimeUnit.SECONDS), "Worker must reach the paused checkpoint");
        job.stop();
        worker.join(2000);

        assertFalse(worker.isAlive(), "Stop must wake a worker blocked at the checkpoint");
        assertTrue(interrupted.get(), "Stop must propagate as interruption");
        assertTrue(job.isStopped());
        assertEquals(job.getStatus(), "STOPPED");
    }

    @Test
    public void resumeBeforeCheckpointCancelsPendingPauseWithoutFalseAcknowledgement() throws Exception {
        ExecutionJob job = new ExecutionJob("execution-3", "test.xml", "<config/>");
        AtomicBoolean acknowledged = new AtomicBoolean();
        job.setPauseAcknowledgement(() -> acknowledged.set(true));
        job.pause();
        job.resume();

        job.checkpoint();

        assertFalse(acknowledged.get());
        assertEquals(job.getStatus(), "RUNNING");
    }
}
