/*
 * Copyright (c) 2006-2025 the original author or authors.
 */
package org.webharvest.runtime.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.common.eventbus.EventBus;
import org.webharvest.ioc.GuavaEventBusRuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.testng.annotations.Test;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionMetrics;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.runtime.session.events.SessionFailedEvent;
import org.webharvest.runtime.session.events.SessionCancelledEvent;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.webharvest.exception.DatabaseException;

import static org.testng.Assert.*;

/** Integration tests for the standalone JDBC connection lifecycle. */
public class StandaloneConnectionPoolTest {

    private static RuntimeEventPort port(EventBus eventBus) {
        return GuavaEventBusRuntimeEventPort.borrow(eventBus);
    }

    private static final String DRIVER = "org.h2.Driver";

    @Test
    public void reusesConnectionAndSuppressesClientClose() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        String url = "jdbc:h2:mem:pool_reuse;DB_CLOSE_DELAY=-1";

        Connection first = pool.getConnection(DRIVER, url, "sa", "");
        Connection second = pool.getConnection(DRIVER, url, "sa", "");

        assertSame(second, first, "The same key must reuse the session connection");
        assertTrue(first instanceof ConnectionProxy);

        first.close();
        assertFalse(first.isClosed(), "Client close must be suppressed by the proxy");

        Connection physical = ((ConnectionProxy) first).getTargetConnection();
        assertFalse(physical.isClosed());
        physical.close();
        assertTrue(physical.isClosed());
    }

    @Test
    public void defersPhysicalJdbcCloseUntilActiveLeaseDrainsAndRejectsNewLeases() throws Exception {
        String url = "jdbc:webharvest-test:active-lease-drain";
        Connection physical = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        CountDownLatch queryStarted = new CountDownLatch(1);
        CountDownLatch releaseQuery = new CountDownLatch(1);
        CountDownLatch allowLeaseRelease = new CountDownLatch(1);
        AtomicBoolean physicallyClosed = new AtomicBoolean();
        when(physical.prepareStatement("SELECT 1")).thenReturn(statement);
        when(statement.executeQuery()).thenAnswer(invocation -> {
            queryStarted.countDown();
            releaseQuery.await();
            return mock(ResultSet.class);
        });
        doAnswer(invocation -> {
            physicallyClosed.set(true);
            return null;
        }).when(physical).close();
        when(physical.isClosed()).thenAnswer(invocation -> physicallyClosed.get());
        FailingCloseDriver.connections.put(url, physical);

        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        ResourceLedger ledger = new ResourceLedger("runtime-jdbc");
        ExecutionOwner owner = new ExecutionOwner("runtime-jdbc", "session-jdbc", 1);
        ResourceLedger.Registration handle = ledger.registerOwned(
            "jdbc/named/test", ResourceLedger.Scope.SESSION, owner,
            null, pool::closeAndRetire);
        ResourceLedger.Lease lease = handle.acquire(owner);
        Connection connection = pool.getConnection(
            FailingCloseDriver.class.getName(), url, "user", "password");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        Future<?> query = worker.submit(() -> {
            try {
                connection.prepareStatement("SELECT 1").executeQuery();
            } catch (SQLException failure) {
                throw new RuntimeException(failure);
            } finally {
                try {
                    allowLeaseRelease.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                lease.close();
            }
        });

        try {
            assertTrue(queryStarted.await(2, TimeUnit.SECONDS),
                "JDBC work must be active while its session resource lease is held");
            handle.requestClose();
            handle.abort();
            assertFalse(physicallyClosed.get(),
                "The session pool must not close while an operation lease is active");
            assertEquals(handle.getState(), ResourceLedger.State.CLOSE_REQUESTED);
            assertEquals(handle.getActiveLeaseCount(), 1);
            try {
                handle.acquire(owner);
                throw new AssertionError("Termination must reject new JDBC resource leases");
            } catch (IllegalStateException expected) {
                // The existing lease remains valid until the operation exits.
            }

            ResourceLedger.DrainResult pending = handle.drainAndClose(Duration.ZERO);
            assertFalse(pending.isClosed(), "The active JDBC lease must defer final pool close");
            releaseQuery.countDown();
            allowLeaseRelease.countDown();
            query.get(2, TimeUnit.SECONDS);
            handle.markOwnerQuiescent();
            ResourceLedger.DrainResult closed = handle.drainAndClose(Duration.ofSeconds(2));
            assertTrue(closed.isClosed());
            handle.close();
            assertEquals(handle.getState(), ResourceLedger.State.CLOSED);
            assertEquals(ledger.size(), 0, "A successfully closed registration must be retired");
            assertTrue(physicallyClosed.get(), "The physical pool closes after its lease drains");
        } finally {
            releaseQuery.countDown();
            allowLeaseRelease.countDown();
            worker.shutdownNow();
            handle.requestClose();
            handle.markOwnerQuiescent();
            handle.drainAndClose(Duration.ofSeconds(2));
            handle.close();
            pool.closeAllConnections();
            FailingCloseDriver.connections.remove(url);
        }
    }

    @Test
    public void registerForSessionValidatesOwnershipAndAllowsExactIdempotentRegistration() {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        try {
            pool.registerForSession(null, "session");
            fail("A session-owned pool requires an event port");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            pool.registerForSession(port(new EventBus()), " ");
            fail("A session-owned pool requires a non-blank session ID");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }

        EventBus ownerBus = new EventBus();
        RuntimeEventPort ownerPort = port(ownerBus);
        pool.registerForSession(ownerPort, "session");
        pool.registerForSession(ownerPort, "session");
        pool.closeAllConnections();
    }

    @Test
    public void closeRetainsPhysicalAndUnregisterFailures() throws Exception {
        String url = "jdbc:webharvest-test:close-and-unregister-failure";
        Connection physical = mock(Connection.class);
        SQLException physicalCloseFailure = new SQLException("physical close failed");
        doAnswer(invocation -> {
            throw physicalCloseFailure;
        }).when(physical).close();
        FailingCloseDriver.connections.put(url, physical);
        IllegalStateException unregisterFailure = new IllegalStateException("unregister failed");
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                throw unregisterFailure;
            }
        };
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        try {
            pool.getConnection(FailingCloseDriver.class.getName(), url, "user", "password");
            pool.registerForSession(port(eventBus), "session");
            try {
                pool.closeAllConnections();
                fail("Both physical close and EventBus unregister failures must be reported");
            } catch (DatabaseException expected) {
                assertSame(expected.getCause(), physicalCloseFailure);
                // Three session-event subscriptions each unregister through Guava.
                assertEquals(expected.getSuppressed().length, 3);
                for (Throwable suppressed : expected.getSuppressed()) {
                    assertSame(suppressed, unregisterFailure);
                }
            }
        } finally {
            FailingCloseDriver.connections.remove(url);
        }
    }

    @Test
    public void unregisterFailureIsReportedWhenPhysicalCloseSucceeds() {
        IllegalStateException unregisterFailure = new IllegalStateException("unregister failed");
        EventBus eventBus = new EventBus() {
            @Override
            public void unregister(Object subscriber) {
                throw unregisterFailure;
            }
        };
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        pool.registerForSession(port(eventBus), "session");
        try {
            pool.closeAllConnections();
            fail("An EventBus unregister failure must remain visible");
        } catch (IllegalStateException expected) {
            assertSame(expected, unregisterFailure);
        }
    }

    @Test
    public void sessionCompletionRejectsConnectionCreatedAfterOwnerRetirement() throws Exception {
        String url = "jdbc:webharvest-test:late-session-connection";
        Connection physical = mock(Connection.class);
        AtomicBoolean physicallyClosed = new AtomicBoolean();
        doAnswer(invocation -> {
            physicallyClosed.set(true);
            return null;
        }).when(physical).close();
        FailingCloseDriver.connections.put(url, physical);
        CountDownLatch connectionStarted = new CountDownLatch(1);
        CountDownLatch releaseConnection = new CountDownLatch(1);
        FailingCloseDriver.connectionStarted.put(url, connectionStarted);
        FailingCloseDriver.connectionRelease.put(url, releaseConnection);

        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        EventBus eventBus = new EventBus();
        pool.registerForSession(port(eventBus), "late-session");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<Connection> creation = worker.submit(() -> pool.getConnection(
                FailingCloseDriver.class.getName(), url, "user", "password"));
            assertTrue(connectionStarted.await(2, TimeUnit.SECONDS));

            ScraperSession session = mock(ScraperSession.class);
            when(session.getSessionId()).thenReturn("late-session");
            when(session.getMetrics()).thenReturn(mock(SessionMetrics.class));
            eventBus.post(new SessionCompletedEvent(session));
            releaseConnection.countDown();

            try {
                creation.get(2, TimeUnit.SECONDS);
                throw new AssertionError("A late connection must not outlive its completed session");
            } catch (java.util.concurrent.ExecutionException expected) {
                assertTrue(expected.getCause() instanceof IllegalStateException);
            }
            assertTrue(physicallyClosed.get(),
                "The connection created after the session event must be physically closed");

            pool.registerForSession(port(new EventBus()), "replacement-session");
        } finally {
            releaseConnection.countDown();
            worker.shutdownNow();
            pool.closeAllConnections();
            FailingCloseDriver.connections.remove(url);
            FailingCloseDriver.connectionStarted.remove(url);
            FailingCloseDriver.connectionRelease.remove(url);
        }
    }

    @Test
    public void doesNotBlockAbortBehindInProgressDriverConnectionCreation() throws Exception {
        String url = "jdbc:webharvest-test:blocked-connection-creation";
        Connection physical = mock(Connection.class);
        AtomicBoolean physicallyClosed = new AtomicBoolean();
        doAnswer(invocation -> {
            physicallyClosed.set(true);
            return null;
        }).when(physical).close();
        FailingCloseDriver.connections.put(url, physical);
        CountDownLatch connectionStarted = new CountDownLatch(1);
        CountDownLatch releaseConnection = new CountDownLatch(1);
        FailingCloseDriver.connectionStarted.put(url, connectionStarted);
        FailingCloseDriver.connectionRelease.put(url, releaseConnection);

        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<Connection> creation = workers.submit(() -> pool.getConnection(
                FailingCloseDriver.class.getName(), url, "user", "password"));
            assertTrue(connectionStarted.await(2, TimeUnit.SECONDS),
                "The JDBC driver must be blocked inside connection creation");

            Future<?> abort = workers.submit(pool::abortActiveConnections);
            abort.get(500, TimeUnit.MILLISECONDS);

            try {
                pool.registerForSession(port(new EventBus()), "aborted-session");
                throw new AssertionError("An aborted pool must reject session ownership registration");
            } catch (IllegalStateException expected) {
                // Abort closes admission for both connections and session ownership.
            }

            releaseConnection.countDown();
            try {
                creation.get(2, TimeUnit.SECONDS);
                throw new AssertionError("A connection created after abort must not be admitted");
            } catch (java.util.concurrent.ExecutionException expected) {
                assertTrue(expected.getCause() instanceof IllegalStateException);
            }
            assertTrue(physicallyClosed.get(),
                "The connection returned by a late driver call must be closed instead of registered");
            try {
                pool.getConnection(FailingCloseDriver.class.getName(), url, "user", "password");
                throw new AssertionError("An aborted pool must reject new connection requests");
            } catch (IllegalStateException expected) {
                // Admission remains closed after the abort phase.
            }
        } finally {
            releaseConnection.countDown();
            workers.shutdownNow();
            pool.closeAndRetire();
            FailingCloseDriver.connections.remove(url);
            FailingCloseDriver.connectionStarted.remove(url);
            FailingCloseDriver.connectionRelease.remove(url);
        }
    }

    @Test
    public void usesDistinctConnectionsForDifferentKeys() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();

        Connection first = pool.getConnection(DRIVER,
                "jdbc:h2:mem:pool_first;DB_CLOSE_DELAY=-1", "sa", "");
        Connection second = pool.getConnection(DRIVER,
                "jdbc:h2:mem:pool_second;DB_CLOSE_DELAY=-1", "sa", "");

        assertNotSame(first, second);
        ((ConnectionProxy) first).getTargetConnection().close();
        ((ConnectionProxy) second).getTargetConnection().close();
    }

    @Test(expectedExceptions = UnsupportedOperationException.class)
    public void doesNotSupportLookupByJndiName() {
        new StandaloneConnectionPool().getConnection("java:comp/env/database");
    }

    @Test(expectedExceptions = DatabaseException.class)
    public void reportsUnavailableJdbcDriver() {
        new StandaloneConnectionPool().getConnection(
                "org.webharvest.test.MissingDriver",
                "jdbc:missing:test", "sa", "");
    }

    @Test
    public void releasesConnectionsWhenSessionCompletes() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        Connection connection = pool.getConnection(DRIVER,
                "jdbc:h2:mem:pool_completed;DB_CLOSE_DELAY=-1", "sa", "");
        Connection physical = ((ConnectionProxy) connection).getTargetConnection();
        ScraperSession session = mock(ScraperSession.class);
        when(session.getMetrics()).thenReturn(mock(SessionMetrics.class));
        when(session.getSessionId()).thenReturn("pool_completed_session");
        EventBus eventBus = new EventBus();
        pool.registerForSession(port(eventBus), "pool_completed_session");

        eventBus.post(new SessionCompletedEvent(session));

        assertTrue(physical.isClosed());
    }

    @Test
    public void releasesConnectionsWhenSessionFails() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        Connection connection = pool.getConnection(DRIVER,
                "jdbc:h2:mem:pool_failed;DB_CLOSE_DELAY=-1", "sa", "");
        Connection physical = ((ConnectionProxy) connection).getTargetConnection();
        EventBus eventBus = new EventBus();
        ScraperSession session = mock(ScraperSession.class);
        when(session.getSessionId()).thenReturn("pool_failed_session");
        pool.registerForSession(port(eventBus), "pool_failed_session");

        eventBus.post(new SessionFailedEvent(session,
                new IllegalStateException("expected test failure")));

        assertTrue(physical.isClosed());
    }

    @Test
    public void releasesConnectionsWhenSessionIsCancelled() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        Connection connection = pool.getConnection(DRIVER,
                "jdbc:h2:mem:pool_cancelled;DB_CLOSE_DELAY=-1", "sa", "");
        Connection physical = ((ConnectionProxy) connection).getTargetConnection();
        EventBus eventBus = new EventBus();
        ScraperSession session = mock(ScraperSession.class);
        when(session.getSessionId()).thenReturn("pool_cancelled_session");
        pool.registerForSession(port(eventBus), "pool_cancelled_session");

        eventBus.post(new SessionCancelledEvent(session));

        assertTrue(physical.isClosed());
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsNullSessionEventBus() {
        new StandaloneConnectionPool().registerForSession(null);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsOwnerlessEventBusRegistration() {
        new StandaloneConnectionPool().registerForSession(port(new EventBus()));
    }

    @Test
    public void repeatedRegistrationWithSameEventBusIsIdempotent() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        EventBus eventBus = new EventBus();
        RuntimeEventPort eventPort = port(eventBus);
        pool.registerForSession(eventPort, "same-session");
        pool.registerForSession(eventPort, "same-session");
        pool.closeAllConnections();
        pool.closeAllConnections();
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void rejectsRegistrationWithDifferentEventBus() {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        pool.registerForSession(port(new EventBus()), "session-a");
        try {
            pool.registerForSession(port(new EventBus()), "session-a");
        } finally {
            pool.closeAllConnections();
        }
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void rejectsChangingOwnerOnTheSameEventBus() {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        EventBus eventBus = new EventBus();
        RuntimeEventPort eventPort = port(eventBus);
        pool.registerForSession(eventPort, "session-a");
        try {
            pool.registerForSession(eventPort, "session-b");
        } finally {
            pool.closeAllConnections();
        }
    }

    @Test
    public void sharedEventBusCompletionClosesOnlyTheMatchingSessionPool() throws Exception {
        EventBus eventBus = new EventBus();
        StandaloneConnectionPool firstPool = new StandaloneConnectionPool();
        StandaloneConnectionPool secondPool = new StandaloneConnectionPool();
        Connection first = firstPool.getConnection(DRIVER,
            "jdbc:h2:mem:pool_session_a;DB_CLOSE_DELAY=-1", "sa", "");
        Connection second = secondPool.getConnection(DRIVER,
            "jdbc:h2:mem:pool_session_b;DB_CLOSE_DELAY=-1", "sa", "");
        Connection firstPhysical = ((ConnectionProxy) first).getTargetConnection();
        Connection secondPhysical = ((ConnectionProxy) second).getTargetConnection();

        RuntimeEventPort sharedPort = port(eventBus);
        firstPool.registerForSession(sharedPort, "session-a");
        secondPool.registerForSession(sharedPort, "session-b");

        ScraperSession sessionA = mock(ScraperSession.class);
        when(sessionA.getSessionId()).thenReturn("session-a");
        eventBus.post(new SessionCompletedEvent(sessionA));

        assertTrue(firstPhysical.isClosed(), "Session A must close its own pool");
        assertFalse(secondPhysical.isClosed(), "Session A must not close session B's pool");

        ScraperSession sessionB = mock(ScraperSession.class);
        when(sessionB.getSessionId()).thenReturn("session-b");
        eventBus.post(new SessionCompletedEvent(sessionB));
        assertTrue(secondPhysical.isClosed());
    }

    @Test
    public void closesEmptyPoolWithoutSessionEventBus() {
        new StandaloneConnectionPool().closeAllConnections();
    }


    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsNullSessionIdForOwnerRegistration() {
        new StandaloneConnectionPool().registerForSession(port(new EventBus()), null);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsBlankSessionIdForOwnerRegistration() {
        new StandaloneConnectionPool().registerForSession(port(new EventBus()), "  ");
    }

    @Test
    public void ignoresCompletionFailureAndCancellationFromOtherSessions() throws Exception {
        EventBus eventBus = new EventBus();
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        Connection connection = pool.getConnection(DRIVER,
            "jdbc:h2:mem:pool_non_owner_events;DB_CLOSE_DELAY=-1", "sa", "");
        Connection physical = ((ConnectionProxy) connection).getTargetConnection();
        pool.registerForSession(port(eventBus), "owner-session");

        ScraperSession otherSession = mock(ScraperSession.class);
        when(otherSession.getSessionId()).thenReturn("different-session");
        eventBus.post(new SessionCompletedEvent(otherSession));
        eventBus.post(new SessionFailedEvent(otherSession,
            new IllegalStateException("non-owner failure")));
        eventBus.post(new SessionCancelledEvent(otherSession));

        assertFalse(physical.isClosed(),
            "Events from another session must not close this pool's physical connection");

        ScraperSession ownerSession = mock(ScraperSession.class);
        when(ownerSession.getSessionId()).thenReturn("owner-session");
        eventBus.post(new SessionCompletedEvent(ownerSession));
        assertTrue(physical.isClosed());
    }
    @Test
    public void attemptsEveryPhysicalCloseAndPreservesSubsequentFailures() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        String firstUrl = "jdbc:webharvest-test:first";
        String secondUrl = "jdbc:webharvest-test:second";
        Connection firstPhysical = mock(Connection.class);
        Connection secondPhysical = mock(Connection.class);
        java.sql.SQLException firstFailure = new java.sql.SQLException("first close failed");
        java.sql.SQLException secondFailure = new java.sql.SQLException("second close failed");
        org.mockito.Mockito.doThrow(firstFailure).when(firstPhysical).close();
        org.mockito.Mockito.doThrow(secondFailure).when(secondPhysical).close();
        FailingCloseDriver.connections.put(firstUrl, firstPhysical);
        FailingCloseDriver.connections.put(secondUrl, secondPhysical);
        try {
            pool.getConnection(FailingCloseDriver.class.getName(), firstUrl, "user", "password");
            pool.getConnection(FailingCloseDriver.class.getName(), secondUrl, "user", "password");

            DatabaseException failure = expectDatabaseException(pool);

            assertSame(failure.getCause(), firstFailure,
                "The first physical close failure must remain the primary cause");
            assertEquals(firstFailure.getSuppressed().length, 1);
            assertSame(firstFailure.getSuppressed()[0], secondFailure,
                "Later close failures must be retained as suppressed exceptions");
            org.mockito.Mockito.verify(firstPhysical).close();
            org.mockito.Mockito.verify(secondPhysical).close();
            pool.closeAllConnections();
        } finally {
            FailingCloseDriver.connections.remove(firstUrl);
            FailingCloseDriver.connections.remove(secondUrl);
        }
    }

    @Test
    public void detachesSessionAfterPhysicalCloseFailureAndCanBeReassigned() throws Exception {
        StandaloneConnectionPool pool = new StandaloneConnectionPool();
        EventBus originalBus = new EventBus();
        String failingUrl = "jdbc:webharvest-test:session-close-failure";
        Connection failingPhysical = mock(Connection.class);
        java.sql.SQLException closeFailure = new java.sql.SQLException("session close failed");
        org.mockito.Mockito.doThrow(closeFailure).when(failingPhysical).close();
        FailingCloseDriver.connections.put(failingUrl, failingPhysical);
        try {
            pool.getConnection(FailingCloseDriver.class.getName(), failingUrl, "user", "password");
            pool.registerForSession(port(originalBus), "original-session");

            ScraperSession originalSession = mock(ScraperSession.class);
            when(originalSession.getSessionId()).thenReturn("original-session");
            originalBus.post(new SessionCompletedEvent(originalSession));

            org.mockito.Mockito.verify(failingPhysical).close();

            EventBus replacementBus = new EventBus();
            String replacementUrl = "jdbc:h2:mem:pool_reassigned;DB_CLOSE_DELAY=-1";
            Connection replacement = pool.getConnection(DRIVER, replacementUrl, "sa", "");
            Connection replacementPhysical = ((ConnectionProxy) replacement).getTargetConnection();
            pool.registerForSession(port(replacementBus), "replacement-session");

            ScraperSession staleSession = mock(ScraperSession.class);
            when(staleSession.getSessionId()).thenReturn("original-session");
            originalBus.post(new SessionCompletedEvent(staleSession));
            assertFalse(replacementPhysical.isClosed(),
                "A stale event bus must not retain ownership after failed physical cleanup");

            ScraperSession replacementSession = mock(ScraperSession.class);
            when(replacementSession.getSessionId()).thenReturn("replacement-session");
            replacementBus.post(new SessionCompletedEvent(replacementSession));
            assertTrue(replacementPhysical.isClosed(),
                "The reassigned owner must still be able to retire its connection");
        } finally {
            FailingCloseDriver.connections.remove(failingUrl);
            pool.closeAllConnections();
        }
    }

    private DatabaseException expectDatabaseException(StandaloneConnectionPool pool) {
        try {
            pool.closeAllConnections();
            fail("Expected physical connection close failures to be reported");
            return null;
        } catch (DatabaseException expected) {
            return expected;
        }
    }

    /** Minimal JDBC driver seam for deterministic physical-close failure tests. */
    public static final class FailingCloseDriver implements java.sql.Driver {
        private static final java.util.Map<String, Connection> connections =
            new java.util.concurrent.ConcurrentHashMap<String, Connection>();
        private static final java.util.Map<String, CountDownLatch> connectionStarted =
            new java.util.concurrent.ConcurrentHashMap<String, CountDownLatch>();
        private static final java.util.Map<String, CountDownLatch> connectionRelease =
            new java.util.concurrent.ConcurrentHashMap<String, CountDownLatch>();

        @Override
        public Connection connect(String url, java.util.Properties info) throws SQLException {
            if (!acceptsURL(url)) {
                return null;
            }
            CountDownLatch started = connectionStarted.get(url);
            if (started != null) {
                started.countDown();
            }
            CountDownLatch release = connectionRelease.get(url);
            if (release != null) {
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("Interrupted while creating test connection", interrupted);
                }
            }
            return connections.get(url);
        }

        @Override
        public boolean acceptsURL(String url) {
            return url != null && url.startsWith("jdbc:webharvest-test:");
        }

        @Override
        public java.sql.DriverPropertyInfo[] getPropertyInfo(
                String url, java.util.Properties info) {
            return new java.sql.DriverPropertyInfo[0];
        }

        @Override
        public int getMajorVersion() {
            return 1;
        }

        @Override
        public int getMinorVersion() {
            return 0;
        }

        @Override
        public boolean jdbcCompliant() {
            return false;
        }

        @Override
        public java.util.logging.Logger getParentLogger()
                throws java.sql.SQLFeatureNotSupportedException {
            throw new java.sql.SQLFeatureNotSupportedException();
        }
    }

}
