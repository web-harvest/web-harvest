package org.webharvest.runtime.service;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionState;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ScraperSessionImpl;
import org.webharvest.runtime.session.SessionOptions;
import org.webharvest.runtime.session.SessionStatus;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Exercises task-state boundaries that protect cancellation, timeout and completion races. */
public class WebHarvestServiceTaskStateBoundaryTest {

    @Test
    public void queuedTaskCanBeRejectedBeforeEntryAndStillCompletesItsDrain() throws Exception {
        Fixture fixture = new Fixture();
        try {
            assertFalse((Boolean) invoke(fixture.task, "isTaskCompleted"));
            assertTrue((Boolean) invoke(fixture.task, "rejectBeforeStart"));
            invoke(fixture.task, "finishBeforeStart");
            fixture.session.cancel();
            assertTrue((Boolean) invoke(fixture.task, "isTaskCompleted"));
            assertEquals(((ScraperSessionImpl) fixture.session).getExecutionState(), ExecutionState.EXITED);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void queuedCancellationAndRemovalDoNotEnterTheWorker() throws Exception {
        Fixture fixture = new Fixture();
        try {
            Runnable pending = fixture.executor.peek();
            invoke(fixture.task, "requestTimeout");
            invoke(fixture.task, "requestCancellation");
            assertTrue((Boolean) invoke(fixture.task, "isCancellationRequested"));
            invoke(fixture.task, "requestCancellation");
            invoke(fixture.task, "requestKill");

            invoke(fixture.task, "markRemovedBeforeStart", new Class<?>[] {Runnable.class}, new Runnable() {
                @Override public void run() { }
            });
            invoke(fixture.task, "markRemovedBeforeStart", new Class<?>[] {Runnable.class}, pending);
            fixture.session.cancel();

            assertTrue((Boolean) invoke(fixture.task, "isTaskCompleted"));
            assertEquals(((ScraperSessionImpl) fixture.session).getExecutionState(), ExecutionState.EXITED);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void startedTaskTimeoutCancellationAndKillRemainBoundedUntilExit() throws Exception {
        Fixture fixture = new Fixture();
        try {
            ScraperSessionImpl session = (ScraperSessionImpl) fixture.session;
            setField(fixture.task, "started", true);
            session.markExecutionStarted();
            session.markRunning(mock(DynamicScopeContext.class));

            invoke(fixture.task, "requestTimeout");
            assertTrue((Boolean) invoke(fixture.task, "isTimedOut"));
            invoke(fixture.task, "requestCancellation");
            assertTrue((Boolean) invoke(fixture.task, "isCancellationRequested"));
            invoke(fixture.task, "requestKill");
            invoke(fixture.task, "cancelEscalation");

            session.cancel();
            setField(fixture.task, "exited", true);
            session.markExecutionExited();
            invoke(fixture.task, "markWorkerInvocationExited");
            invoke(fixture.task, "scheduleResourceDrainAfterWorkerInvocation");
            assertTrue((Boolean) invoke(fixture.task, "awaitTaskCompletion",
                    new Class<?>[] {long.class, TimeUnit.class}, 5L, TimeUnit.SECONDS));
            assertEquals(session.getExecutionState(), ExecutionState.EXITED);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void committedSuccessWinsOverLateTimeoutCancellationAndKill() throws Exception {
        Fixture fixture = new Fixture();
        try {
            ScraperSessionImpl session = (ScraperSessionImpl) fixture.session;
            setField(fixture.task, "started", true);
            session.markExecutionStarted();
            session.markRunning(mock(DynamicScopeContext.class));

            ExecutionDeadline deadline = ExecutionDeadline.unbounded(session.getExecutionOwner());
            assertTrue((Boolean) invoke(fixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, deadline));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertFalse((Boolean) invoke(fixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, deadline));

            invoke(fixture.task, "requestTimeout");
            invoke(fixture.task, "requestCancellation");
            invoke(fixture.task, "requestKill");

            setField(fixture.task, "worker", Thread.currentThread());
            assertTrue((Boolean) invoke(fixture.task, "isCurrentTaskThread"));
            setField(fixture.task, "worker", null);
            setField(fixture.task, "cleanupThread", Thread.currentThread());
            assertTrue((Boolean) invoke(fixture.task, "isCurrentTaskThread"));
            setField(fixture.task, "cleanupThread", null);
            setField(fixture.task, "exited", true);
            assertFalse((Boolean) invoke(fixture.task, "isCurrentTaskThread"));
            setField(fixture.task, "exited", false);

            fixture.executor.runNext();
            assertTrue((Boolean) invoke(fixture.task, "awaitTaskCompletion",
                    new Class<?>[] {long.class, TimeUnit.class}, 5L, TimeUnit.SECONDS));
            assertEquals(session.getExecutionState(), ExecutionState.EXITED);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void futureAttachmentHonorsWhetherCancellationHasStarted() throws Exception {
        Fixture fixture = new Fixture();
        try {
            Object originalFuture = getField(fixture.task, "future");
            Future<?> queuedReplacement = mock(Future.class);
            setField(fixture.task, "cancellationRequested", true);
            invoke(fixture.task, "attachFuture", new Class<?>[] {Future.class}, queuedReplacement);
            verify(queuedReplacement, never()).cancel(true);

            setField(fixture.task, "started", true);
            Future<?> runningReplacement = mock(Future.class);
            invoke(fixture.task, "attachFuture", new Class<?>[] {Future.class}, runningReplacement);
            verify(runningReplacement).cancel(true);

            setField(fixture.task, "future", originalFuture);
            setField(fixture.task, "started", false);
            Runnable pending = fixture.executor.peek();
            invoke(fixture.task, "markRemovedBeforeStart", new Class<?>[] {Runnable.class}, pending);
            fixture.session.cancel();
            assertTrue((Boolean) invoke(fixture.task, "isTaskCompleted"));
        } finally {
            fixture.close();
        }
    }

    private static Object invoke(Object target, String name) throws Exception {
        return invoke(target, name, new Class<?>[0]);
    }

    private static Object invoke(Object target, String name, Class<?>[] parameterTypes, Object... args)
            throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException(cause);
        }
    }

    private static Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static final class Fixture {
        private final HoldingExecutor executor = new HoldingExecutor();
        private final WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor);
        private final ScraperSession session =
                service.executeAsync(mock(Config.class), null, SessionOptions.DEFAULT);
        private final Object task;

        private Fixture() throws Exception {
            Field field = WebHarvestServiceImpl.class.getDeclaredField("executionTasks");
            field.setAccessible(true);
            task = ((Map<?, ?>) field.get(service)).get(session.getSessionId());
        }

        private void close() throws Exception {
            if (!service.isShutdown()) {
                service.shutdown();
            }
        }
    }

    private static final class HoldingExecutor extends AbstractExecutorService {
        private final List<Runnable> queued = new ArrayList<>();
        private boolean shutdown;

        @Override
        public synchronized void execute(Runnable command) {
            if (shutdown) {
                throw new RejectedExecutionException("executor is shut down");
            }
            queued.add(command);
        }

        private synchronized Runnable peek() {
            return queued.get(0);
        }

        private void runNext() {
            Runnable next;
            synchronized (this) {
                next = queued.remove(0);
            }
            next.run();
        }

        @Override
        public void shutdown() {
            synchronized (this) {
                shutdown = true;
            }
            while (true) {
                Runnable next;
                synchronized (this) {
                    if (queued.isEmpty()) {
                        return;
                    }
                    next = queued.remove(0);
                }
                next.run();
            }
        }

        @Override
        public synchronized List<Runnable> shutdownNow() {
            shutdown = true;
            List<Runnable> pending = new ArrayList<>(queued);
            queued.clear();
            return pending;
        }

        @Override public synchronized boolean isShutdown() { return shutdown; }
        @Override public synchronized boolean isTerminated() { return shutdown && queued.isEmpty(); }
        @Override public synchronized boolean awaitTermination(long timeout, TimeUnit unit) {
            return isTerminated();
        }
    }
}
