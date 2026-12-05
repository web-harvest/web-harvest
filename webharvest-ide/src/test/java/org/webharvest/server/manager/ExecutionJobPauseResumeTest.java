package org.webharvest.server.manager;

import org.testng.annotations.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/**
 * Verifies cooperative pause acknowledgement and cancellation at execution checkpoints.
 */
public class ExecutionJobPauseResumeTest {

    @Test(timeOut = 5000)
    public void pauseIsAcknowledgedOnlyWhenWorkerReachesCheckpoint() throws Exception {
        ExecutionJob job = new ExecutionJob("pause-checkpoint", "pause-checkpoint.xml", "<config/>");
        CountDownLatch acknowledged = new CountDownLatch(1);
        job.setPauseAcknowledgedListener(acknowledged::countDown);

        job.pause();
        assertEquals(job.getStatus(), "PAUSE_REQUESTED");
        assertFalse(job.isPaused());

        FutureTask<Void> task = new FutureTask<>(() -> {
            job.setExecutionThread(Thread.currentThread());
            job.checkpoint();
            return null;
        });
        Thread worker = new Thread(task, "execution-job-pause-checkpoint");
        worker.start();

        try {
            assertTrue(acknowledged.await(2, TimeUnit.SECONDS),
                "The worker should acknowledge the pause at its next checkpoint");
            assertEquals(job.getStatus(), "PAUSED");
            assertTrue(job.isPaused());
            assertFalse(task.isDone(), "The worker must remain blocked until resume");

            job.resume();
            task.get(2, TimeUnit.SECONDS);

            assertEquals(job.getStatus(), "RUNNING");
            assertFalse(job.isPaused());
            assertFalse(job.isPauseRequested());
        } finally {
            job.resume();
            worker.join(1000);
        }
    }

    @Test(timeOut = 5000)
    public void stopWhilePausedInterruptsTheCheckpoint() throws Exception {
        ExecutionJob job = new ExecutionJob("stop-paused", "stop-paused.xml", "<config/>");
        CountDownLatch acknowledged = new CountDownLatch(1);
        job.setPauseAcknowledgedListener(acknowledged::countDown);
        job.pause();

        FutureTask<Void> task = new FutureTask<>(() -> {
            job.setExecutionThread(Thread.currentThread());
            job.checkpoint();
            return null;
        });
        Thread worker = new Thread(task, "execution-job-stop-paused");
        worker.start();

        assertTrue(acknowledged.await(2, TimeUnit.SECONDS),
            "The worker must be blocked in the acknowledged paused state");

        job.stop();

        try {
            task.get(2, TimeUnit.SECONDS);
            fail("A stopped checkpoint must not return normally");
        } catch (ExecutionException expected) {
            assertTrue(expected.getCause() instanceof InterruptedException,
                "Stop must propagate interruption, not successful completion");
        } finally {
            worker.join(1000);
        }

        assertTrue(job.isStopped());
        assertFalse(job.isPaused());
        assertFalse(job.isPauseRequested());
        assertEquals(job.getStatus(), "STOPPED");
    }

    @Test
    public void resumeBeforeCheckpointCancelsThePendingPauseRequest() throws Exception {
        ExecutionJob job = new ExecutionJob("cancel-pause", "cancel-pause.xml", "<config/>");

        job.pause();
        assertEquals(job.getStatus(), "PAUSE_REQUESTED");
        assertTrue(job.isPauseRequested());
        assertFalse(job.isPaused());

        job.resume();
        job.checkpoint();

        assertEquals(job.getStatus(), "RUNNING");
        assertFalse(job.isPauseRequested());
        assertFalse(job.isPaused());
    }
}
