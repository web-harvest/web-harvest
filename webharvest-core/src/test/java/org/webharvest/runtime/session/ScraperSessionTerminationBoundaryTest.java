package org.webharvest.runtime.session;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Covers termination-state boundaries and failure propagation for service-owned sessions. */
public class ScraperSessionTerminationBoundaryTest {

    @Test
    public void terminationDispositionTransitionsRespectExecutionStateAndPriorRequest() {
        ScraperSessionImpl gracefulBeforeStart = session("grace-before-start");
        gracefulBeforeStart.markGracefulTerminationRequested();
        assertEquals(gracefulBeforeStart.getTerminationDisposition(),
                TerminationDisposition.GRACE_IN_PROGRESS);
        gracefulBeforeStart.markGracefulTerminationRequested();
        gracefulBeforeStart.markExecutionQueued();
        gracefulBeforeStart.markExecutionExited();
        assertEquals(gracefulBeforeStart.getTerminationDisposition(),
                TerminationDisposition.CANCELLED_BEFORE_START);

        ScraperSessionImpl gracefulRunning = session("grace-running");
        assertTrue(gracefulRunning.markExecutionQueued());
        assertTrue(gracefulRunning.markExecutionStarted());
        gracefulRunning.markGracefulTerminationRequested();
        gracefulRunning.markExecutionExited();
        assertEquals(gracefulRunning.getTerminationDisposition(), TerminationDisposition.GRACEFUL);

        ScraperSessionImpl killBeforeExit = session("kill-running");
        assertTrue(killBeforeExit.markExecutionQueued());
        assertTrue(killBeforeExit.markExecutionStarted());
        killBeforeExit.markKillRequested();
        assertEquals(killBeforeExit.getTerminationDisposition(), TerminationDisposition.KILL_IN_PROGRESS);
        killBeforeExit.markExecutionUnresponsive(true);
        assertEquals(killBeforeExit.getTerminationDisposition(), TerminationDisposition.KILL_UNRESPONSIVE);
        killBeforeExit.markKillUnresponsive();
        killBeforeExit.markExecutionExited();
        assertEquals(killBeforeExit.getTerminationDisposition(),
                TerminationDisposition.WORKER_EXIT_CONFIRMED);

        ScraperSessionImpl noTermination = session("normal-exit");
        noTermination.markExecutionQueued();
        noTermination.markExecutionStarted();
        noTermination.markExecutionExited();
        assertEquals(noTermination.getTerminationDisposition(), TerminationDisposition.NOT_REQUESTED);

        // Once exit is observed, late termination requests must not rewrite history.
        gracefulRunning.markGracefulTerminationRequested();
        gracefulRunning.markKillRequested();
        gracefulRunning.markKillUnresponsive();
        gracefulRunning.markExecutionUnresponsive(true);
        assertEquals(gracefulRunning.getTerminationDisposition(), TerminationDisposition.GRACEFUL);
    }

    @Test
    public void unresponsiveWaitAndResourceDiagnosticsExposeTheirBoundaryResults() throws Exception {
        ScraperSessionImpl session = session("unresponsive");
        assertFalse(session.awaitExecutionUnresponsive(0));
        session.markExecutionUnresponsive(false);
        assertTrue(session.awaitExecutionUnresponsive(0));
        session.markExecutionExited();
        assertFalse(session.awaitExecutionUnresponsive(0));

        try {
            session.recordResourceDiagnostics(null);
            fail("Null resource diagnostics must be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected contract.
        }
        session.recordResourceDiagnostics(Collections.emptyList());
        assertTrue(session.getResourceDiagnostics().isEmpty());
        try {
            session.getResourceDiagnostics().clear();
            fail("Published resource diagnostics must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Expected contract.
        }
    }

    @Test
    public void constructorRejectsForeignOwnerAndMissingEventPort() {
        try {
            new ScraperSessionImpl("missing-port", null, mock(Config.class), null,
                    new ExecutionOwner("runtime", "missing-port", 1));
            fail("A runtime event port is required");
        } catch (IllegalArgumentException expected) {
            // Expected contract.
        }

        try {
            new ScraperSessionImpl("owner-mismatch", null, mock(Config.class),
                    new SynchronousRuntimeEventPort(),
                    new ExecutionOwner("runtime", "another-session", 1));
            fail("The execution owner must identify the constructed session");
        } catch (IllegalArgumentException expected) {
            // Expected contract.
        }
    }

    @Test
    public void checkedCancellationNotificationFailureIsWrapped() throws Exception {
        Method rethrow = ScraperSessionImpl.class.getDeclaredMethod(
                "rethrowCancellationFailure", Throwable.class);
        rethrow.setAccessible(true);
        IOException checked = new IOException("checked cancellation failure");
        try {
            rethrow.invoke(null, checked);
            fail("Checked cancellation failures must be wrapped");
        } catch (InvocationTargetException actual) {
            assertEquals(actual.getCause().getClass(), IllegalStateException.class);
            assertSame(actual.getCause().getCause(), checked);
        }
    }

    private static ScraperSessionImpl session(String id) {
        return new ScraperSessionImpl(id, null, mock(Config.class));
    }
}
