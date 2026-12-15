package org.webharvest.runtime.service;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;

import org.testng.annotations.Test;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionState;
import org.webharvest.runtime.session.ExecutionTrackedSession;
import org.webharvest.runtime.session.ResourceDrainTrackedSession;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionRegistry;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.session.TerminationDisposition;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/** Exercises optional session capabilities and both incomplete/complete termination snapshots. */
public class RuntimeTerminationReportCoverageTest {

    @Test
    public void reportDistinguishesPlainTrackedAndResourceDrainTrackedSessions() throws Exception {
        List<ScraperSession> sessions = Arrays.asList(
                session("plain", SessionStatus.PENDING, null, null, null),
                session("tracked-exited", SessionStatus.COMPLETED, ExecutionTrackedSession.class,
                        ExecutionState.EXITED, TerminationDisposition.GRACEFUL),
                session("tracked-running", SessionStatus.RUNNING, ExecutionTrackedSession.class,
                        ExecutionState.RUNNING, TerminationDisposition.KILL_IN_PROGRESS),
                session("drain-complete", SessionStatus.COMPLETED, ResourceDrainTrackedSession.class,
                        ExecutionState.EXITED, TerminationDisposition.WORKER_EXIT_CONFIRMED, true),
                session("drain-pending", SessionStatus.RUNNING, ResourceDrainTrackedSession.class,
                        ExecutionState.UNRESPONSIVE, TerminationDisposition.KILL_UNRESPONSIVE, false));
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
                Executors.newSingleThreadExecutor(), new SnapshotRegistry(sessions), null);

        try {
            RuntimeTerminationReport beforeShutdown = service.getTerminationReport();
            assertFalse(beforeShutdown.isShutdownRequested());
            assertFalse(beforeShutdown.isComplete());
            assertFalse(beforeShutdown.isSuccessful());
            assertEquals(beforeShutdown.getSessions().size(), 5);

            RuntimeTerminationReport.SessionSnapshot plain = beforeShutdown.getSessions().get(0);
            assertFalse(plain.isExecutionTracked());
            assertNull(plain.getExecutionOwner());
            assertNull(plain.getExecutionState());
            assertNull(plain.getTerminationDisposition());
            assertFalse(plain.isWorkerExited());
            assertFalse(plain.isResourceDrainTracked());
            assertFalse(plain.isResourceDrainComplete());
            assertTrue(plain.getResourceDiagnostics().isEmpty());

            RuntimeTerminationReport.SessionSnapshot trackedExited = beforeShutdown.getSessions().get(1);
            assertTrue(trackedExited.isExecutionTracked());
            assertTrue(trackedExited.isWorkerExited());
            assertFalse(trackedExited.isResourceDrainTracked());

            RuntimeTerminationReport.SessionSnapshot trackedRunning = beforeShutdown.getSessions().get(2);
            assertTrue(trackedRunning.isExecutionTracked());
            assertFalse(trackedRunning.isWorkerExited());
            assertEquals(trackedRunning.getExecutionState(), ExecutionState.RUNNING.name());

            RuntimeTerminationReport.SessionSnapshot drainComplete = beforeShutdown.getSessions().get(3);
            assertTrue(drainComplete.isResourceDrainTracked());
            assertTrue(drainComplete.isResourceDrainComplete());

            RuntimeTerminationReport.SessionSnapshot drainPending = beforeShutdown.getSessions().get(4);
            assertTrue(drainPending.isResourceDrainTracked());
            assertFalse(drainPending.isResourceDrainComplete());
            assertEquals(drainPending.getTerminationDisposition(),
                    TerminationDisposition.KILL_UNRESPONSIVE.name());

            service.shutdown();

            RuntimeTerminationReport afterShutdown = service.getTerminationReport();
            assertTrue(afterShutdown.isShutdownRequested());
            assertTrue(afterShutdown.isComplete());
            assertTrue(afterShutdown.isSuccessful());
            assertTrue(afterShutdown.isExecutionResourcesRetired());
            assertFalse(afterShutdown.isExecutionRetirementFailed());
            assertTrue(afterShutdown.isRuntimeRegistrationCloseRequested());
            assertTrue(afterShutdown.isRuntimeResourceRetirementComplete());
        } finally {
            if (!service.isShutdown()) {
                service.shutdownNow();
            }
        }
    }

    private static ScraperSession session(String id, SessionStatus status, Class<?> capability,
                                          ExecutionState state, TerminationDisposition disposition) {
        return session(id, status, capability, state, disposition, false);
    }

    private static ScraperSession session(String id, SessionStatus status, Class<?> capability,
                                          ExecutionState state, TerminationDisposition disposition,
                                          boolean resourceDrainComplete) {
        Class<?>[] interfaces;
        if (capability == null) {
            interfaces = new Class<?>[] {ScraperSession.class};
        } else if (capability == ResourceDrainTrackedSession.class) {
            interfaces = new Class<?>[] {ScraperSession.class, ResourceDrainTrackedSession.class};
        } else {
            interfaces = new Class<?>[] {ScraperSession.class, ExecutionTrackedSession.class};
        }
        ExecutionOwner owner = capability == null ? null : new ExecutionOwner("report-runtime", id, 1);
        return (ScraperSession) Proxy.newProxyInstance(
                ScraperSession.class.getClassLoader(), interfaces, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getSessionId":
                            return id;
                        case "getStatus":
                            return status;
                        case "getExecutionOwner":
                            return owner;
                        case "getExecutionState":
                            return state;
                        case "getTerminationDisposition":
                            return disposition;
                        case "getResourceDiagnostics":
                            return Collections.emptyList();
                        case "isResourceDrainComplete":
                            return resourceDrainComplete;
                        case "toString":
                            return "SessionSnapshotProxy{" + id + "}";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == int.class) {
            return Integer.valueOf(0);
        }
        if (type == long.class) {
            return Long.valueOf(0L);
        }
        if (type == double.class) {
            return Double.valueOf(0.0d);
        }
        if (type == float.class) {
            return Float.valueOf(0.0f);
        }
        if (type == short.class) {
            return Short.valueOf((short) 0);
        }
        if (type == byte.class) {
            return Byte.valueOf((byte) 0);
        }
        if (type == char.class) {
            return Character.valueOf('\0');
        }
        return null;
    }

    private static final class SnapshotRegistry implements SessionRegistry {
        private final List<ScraperSession> sessions;

        private SnapshotRegistry(List<ScraperSession> sessions) {
            this.sessions = new ArrayList<>(sessions);
        }

        @Override public void register(ScraperSession session) { sessions.add(session); }

        @Override
        public Optional<ScraperSession> getSession(String sessionId) {
            return sessions.stream().filter(s -> sessionId.equals(s.getSessionId())).findFirst();
        }

        @Override public List<ScraperSession> getSessionsByClientId(String clientId) {
            return Collections.emptyList();
        }

        @Override public List<ScraperSession> getAllSessions() {
            return new ArrayList<>(sessions);
        }

        @Override public boolean unregister(String sessionId) {
            return sessions.removeIf(s -> sessionId.equals(s.getSessionId()));
        }

        @Override public int size() { return sessions.size(); }
        @Override public boolean isEmpty() { return sessions.isEmpty(); }
        @Override public void clear() { sessions.clear(); }
    }
}
