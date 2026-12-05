package org.webharvest.server.manager;

import org.testng.annotations.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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
