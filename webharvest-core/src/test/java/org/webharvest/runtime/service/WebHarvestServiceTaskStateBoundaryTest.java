package org.webharvest.runtime.service;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.composition.RuntimeEventListener;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionState;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ScraperSessionImpl;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.SessionStatus;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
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

    @Test
    public void completeSuccessfullyRejectsExpiredCancelledExitedAndTerminalOutcomes() throws Exception {
        Fixture expiredFixture = new Fixture();
        try {
            ScraperSessionImpl session = startSession(expiredFixture);
            ExecutionDeadline expired = ExecutionDeadline.after(session.getExecutionOwner(), Duration.ZERO);
            assertFalse((Boolean) invoke(expiredFixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, expired));
            assertTrue((Boolean) invoke(expiredFixture.task, "isTimedOut"));
            finishStartedTask(expiredFixture, session);
        } finally {
            expiredFixture.close();
        }

        Fixture terminalFixture = new Fixture();
        try {
            ScraperSessionImpl session = startSession(terminalFixture);
            ExecutionDeadline deadline = ExecutionDeadline.unbounded(session.getExecutionOwner());

            setField(terminalFixture.task, "cancellationRequested", true);
            assertFalse((Boolean) invoke(terminalFixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, deadline));
            setField(terminalFixture.task, "cancellationRequested", false);

            setField(terminalFixture.task, "exited", true);
            assertFalse((Boolean) invoke(terminalFixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, deadline));
            setField(terminalFixture.task, "exited", false);

            session.markCompleted();
            assertFalse((Boolean) invoke(terminalFixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, deadline));

            terminalFixture.executor.runNext();
            assertTrue((Boolean) invoke(terminalFixture.task, "awaitTaskCompletion",
                    new Class<?>[] {long.class, TimeUnit.class}, 5L, TimeUnit.SECONDS));
        } finally {
            terminalFixture.close();
        }
    }

    @Test
    public void completionPublicationFailureIsRecognizedAsConcurrentTerminalTransition() throws Exception {
        Fixture fixture = new Fixture(new ThrowingCompletionEventPort());
        try {
            ScraperSessionImpl session = startSession(fixture);
            ExecutionDeadline deadline = ExecutionDeadline.unbounded(session.getExecutionOwner());

            assertFalse((Boolean) invoke(fixture.task, "completeSuccessfully",
                    new Class<?>[] {ExecutionDeadline.class}, deadline));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);

            fixture.executor.runNext();
            assertTrue((Boolean) invoke(fixture.task, "awaitTaskCompletion",
                    new Class<?>[] {long.class, TimeUnit.class}, 5L, TimeUnit.SECONDS));
        } finally {
            fixture.close();
        }
    }

    @Test
    public void timeoutReservationRechecksTerminalStateAfterTheReservationHook() throws Exception {
        HoldingExecutor executor = new HoldingExecutor();
        TimeoutHookService service = new TimeoutHookService(executor);
        Fixture fixture = new Fixture(executor, service);
        try {
            ScraperSessionImpl session = startSession(fixture);
            service.timeoutHook = session::cancel;

            invoke(fixture.task, "requestTimeout");
            assertTrue((Boolean) invoke(fixture.task, "isTimedOut"));
            assertEquals(session.getStatus(), SessionStatus.CANCELLED);
            finishStartedTask(fixture, session);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void threadPoolQueueRemovalFinishesCancellationAndKillBeforeWorkerEntry() throws Exception {
        exerciseThreadPoolQueueRemoval("requestCancellation");
        exerciseThreadPoolQueueRemoval("requestKill");
    }

    @Test
    public void rejectBeforeStartInterruptsAnAlreadyRetainedWorker() throws Exception {
        Fixture fixture = new Fixture();
        try {
            ScraperSessionImpl session = (ScraperSessionImpl) fixture.session;
            AtomicBoolean interruptRequested = new AtomicBoolean();
            Thread worker = new Thread("test-retained-worker") {
                @Override
                public void interrupt() {
                    interruptRequested.set(true);
                    super.interrupt();
                }
            };
            setField(fixture.task, "started", true);
            setField(fixture.task, "worker", worker);

            assertFalse((Boolean) invoke(fixture.task, "rejectBeforeStart"));
            assertTrue(interruptRequested.get());

            ((Future<?>) getField(fixture.task, "future")).cancel(false);
            setField(fixture.task, "exited", true);
            session.markExecutionExited();
            invoke(fixture.task, "markWorkerInvocationExited");
            invoke(fixture.task, "scheduleResourceDrainAfterWorkerInvocation");
            assertTrue((Boolean) invoke(fixture.task, "awaitTaskCompletion",
                    new Class<?>[] {long.class, TimeUnit.class}, 5L, TimeUnit.SECONDS));
        } finally {
            fixture.close();
        }
    }

    @Test
    public void escalationSchedulingAfterSchedulerShutdownFailsClosed() throws Exception {
        Fixture fixture = new Fixture();
        try {
            assertTrue((Boolean) invoke(fixture.task, "rejectBeforeStart"));
            invoke(fixture.task, "finishBeforeStart");
            fixture.session.cancel();
            fixture.close();

            setField(fixture.task, "exited", false);
            setField(fixture.task, "escalationFuture", null);
            invoke(fixture.task, "scheduleUnresponsiveEscalation");
            assertNull(getField(fixture.task, "escalationFuture"));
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

    private static ScraperSessionImpl startSession(Fixture fixture) {
        ScraperSessionImpl session = (ScraperSessionImpl) fixture.session;
        setStartedSession(fixture.task, session);
        return session;
    }

    private static void setStartedSession(Object task, ScraperSessionImpl session) {
        try {
            setField(task, "started", true);
            session.markExecutionStarted();
            session.markRunning(mock(DynamicScopeContext.class));
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void finishStartedTask(Fixture fixture, ScraperSessionImpl session) throws Exception {
        ((Future<?>) getField(fixture.task, "future")).cancel(false);
        setField(fixture.task, "exited", true);
        session.markExecutionExited();
        invoke(fixture.task, "markWorkerInvocationExited");
        invoke(fixture.task, "scheduleResourceDrainAfterWorkerInvocation");
        assertTrue((Boolean) invoke(fixture.task, "awaitTaskCompletion",
                new Class<?>[] {long.class, TimeUnit.class}, 5L, TimeUnit.SECONDS));
    }

    private static void exerciseThreadPoolQueueRemoval(String methodName) throws Exception {
        CountDownLatch workerEntered = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());
        executor.execute(() -> {
            workerEntered.countDown();
            try {
                releaseWorker.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(workerEntered.await(5L, TimeUnit.SECONDS));

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(executor);
        try {
            ScraperSession session = service.executeAsync(mock(Config.class), null, SessionOptions.DEFAULT);
            Object task = taskFor(service, session.getSessionId());
            invoke(task, methodName);
            assertTrue((Boolean) invoke(task, "isTaskCompleted"));
            session.cancel();
        } finally {
            releaseWorker.countDown();
            service.shutdown();
        }
    }

    private static Object taskFor(WebHarvestServiceImpl service, String sessionId) throws Exception {
        Field field = WebHarvestServiceImpl.class.getDeclaredField("executionTasks");
        field.setAccessible(true);
        return ((Map<?, ?>) field.get(service)).get(sessionId);
    }

    private static final class Fixture {
        private final HoldingExecutor executor;
        private final WebHarvestServiceImpl service;
        private final ScraperSession session;
        private final Object task;

        private Fixture() throws Exception {
            this(new HoldingExecutor(), (RuntimeEventPort) null);
        }

        private Fixture(RuntimeEventPort eventPort) throws Exception {
            this(new HoldingExecutor(), eventPort);
        }

        private Fixture(HoldingExecutor executor, RuntimeEventPort eventPort) throws Exception {
            this(executor, eventPort == null
                    ? new WebHarvestServiceImpl(executor)
                    : new WebHarvestServiceImpl(executor, new SessionRegistryImpl(), eventPort));
        }

        private Fixture(HoldingExecutor executor, WebHarvestServiceImpl service) throws Exception {
            this.executor = executor;
            this.service = service;
            session = service.executeAsync(mock(Config.class), null, SessionOptions.DEFAULT);
            task = taskFor(service, session.getSessionId());
        }

        private void close() throws Exception {
            if (!service.isShutdown()) {
                service.shutdown();
            }
        }
    }

    private static final class TimeoutHookService extends WebHarvestServiceImpl {
        private Runnable timeoutHook;

        private TimeoutHookService(HoldingExecutor executor) {
            super(executor);
        }

        @Override
        void afterTimeoutReservedBeforeTerminalPublish() {
            if (timeoutHook != null) {
                timeoutHook.run();
            }
        }
    }

    private static final class ThrowingCompletionEventPort implements RuntimeEventPort {
        private final SynchronousRuntimeEventPort delegate = new SynchronousRuntimeEventPort();

        @Override
        public void publish(Object event) {
            if ("SessionCompletedEvent".equals(event.getClass().getSimpleName())) {
                throw new IllegalStateException("simulated completion publication race");
            }
            delegate.publish(event);
        }

        @Override
        public RuntimeEventSubscription subscribe(Class<?> eventType, RuntimeEventListener listener) {
            return delegate.subscribe(eventType, listener);
        }

        @Override public boolean isOpen() { return delegate.isOpen(); }
        @Override public void close() { delegate.close(); }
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
