/*
 Copyright (c) 2006-2012 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
*/

package org.webharvest.runtime.database;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.AbstractRegistry;
import org.webharvest.AlreadyBoundException;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.runtime.session.events.SessionFailedEvent;
import org.webharvest.runtime.session.events.SessionCancelledEvent;
import org.webharvest.exception.DatabaseException;

/**
 * Default, standalone {@link ConnectionFactory} interface implementation. It
 * provides very simple connection pooling - {@link Connection} created once for
 * the given driver, url and username is reused later. While this will work fine
 * with the short-living object lifecycle (as it is in case of {@link org.webharvest.runtime.Scraper}),
 * it is discouraged to use {@link StandaloneConnectionPool} as an
 * application-wide singleton having long lifecycle.
 * <p>
 * Registry access and pool lifecycle transitions are serialized. Connections
 * returned to callers are not protected against concurrent JDBC operations,
 * and this class does not provide advanced connection pooling features. It
 * can not execute interval connection validation, does not support connection
 * retrieval and so forth. Additionally,
 * in case of having too long lifecycle it is vulnerable for connection
 * timeouts. For production deployments you should certainly use another
 * {@link ConnectionFactory} implementation.
 *
 * @author Piotr Dyraga
 * @since 2.1.0-SNAPSHOT
 * @version %I%, %G%
 */
public final class StandaloneConnectionPool implements ConnectionFactory {

    private static final Logger LOG = LoggerFactory.getLogger(
            StandaloneConnectionPool.class);

    private final ConnectionsRegistry registry = new ConnectionsRegistry();
    private final Object lifecycleLock = new Object();

    private final DriverManager driverManager = DefaultDriverManager.INSTANCE;
    private RuntimeEventPort registeredEventPort;
    private final List<RuntimeEventSubscription> sessionSubscriptions = new ArrayList<>();
    private String registeredSessionId;
    private boolean abortRequested;
    private long lifecycleGeneration;

    /**
     * Registers this pool with the execution context's session event port so its
     * physical connections are released when the session completes or fails.
     *
     * @param eventPort the event port owned by the current execution session
     * @param sessionId ID of the session that owns this pool registration
     * @throws IllegalArgumentException if the event port is null or the session ID is blank
     * @throws IllegalStateException if the pool is aborting, retired or registered to another session
     */
    public void registerForSession(final RuntimeEventPort eventPort, final String sessionId) {
        if (eventPort == null) {
            throw new IllegalArgumentException("Event port cannot be null");
        }
        if (sessionId == null || sessionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Session ID cannot be null or empty");
        }
        synchronized (lifecycleLock) {
            if (abortRequested) {
                throw new IllegalStateException("Connection pool is aborting or retired");
            }
            if (registeredEventPort == eventPort && sessionId.equals(registeredSessionId)) {
                return;
            }
            if (registeredEventPort != null) {
                throw new IllegalStateException("Connection pool is already registered for another session");
            }
            sessionSubscriptions.add(eventPort.subscribe(
                SessionCompletedEvent.class, event -> onExecutionEnd((SessionCompletedEvent) event)));
            sessionSubscriptions.add(eventPort.subscribe(
                SessionFailedEvent.class, event -> onExecutionError((SessionFailedEvent) event)));
            sessionSubscriptions.add(eventPort.subscribe(
                SessionCancelledEvent.class, event -> onExecutionCancelled((SessionCancelledEvent) event)));
            registeredEventPort = eventPort;
            registeredSessionId = sessionId;
        }
    }

    /**
     * Unsafe legacy registration without an owner identity is deliberately
     * rejected: a shared event port must never close another session's pool.
     *
     * @param eventPort event port on which legacy unscoped registration was attempted
     * @throws IllegalArgumentException because an owner session ID is required
     * @deprecated supply the exact owning session ID
     */
    @Deprecated
    public void registerForSession(final RuntimeEventPort eventPort) {
        throw new IllegalArgumentException("Session ID is required for event-port resource ownership");
    }

    /**
     * Aborts current JDBC use without detaching the owner registration. Connection
     * creation runs outside the lifecycle lock, so this method never waits for a
     * driver connect call to return.
     */
    public void abortActiveConnections() {
        List<ConnectionProxy> connections;
        synchronized (lifecycleLock) {
            abortRequested = true;
            lifecycleGeneration++;
            connections = detachAllConnectionsLocked();
        }
        closeConnections(connections);
    }

    /**
     * Closes current connections and preserves the legacy ability to reassign
     * this pool to another event-port session after cleanup has completed.
     */
    public void closeAllConnections() {
        closeConnectionsAndDetachOwner(false, null);
    }

    /**
     * Permanently retires a pool owned by the execution resource ledger.
     * Admission remains closed after the physical connections are released.
     */
    public void closeAndRetire() {
        closeConnectionsAndDetachOwner(true, null);
    }

    private void closeForSession(String sessionId) {
        closeConnectionsAndDetachOwner(false, sessionId);
    }

    private void closeConnectionsAndDetachOwner(boolean retire, String expectedSessionId) {
        List<ConnectionProxy> connections;
        List<RuntimeEventSubscription> subscriptions;
        boolean alreadyAborting;
        synchronized (lifecycleLock) {
            if (expectedSessionId != null && !isOwningSessionLocked(expectedSessionId)) {
                return;
            }
            alreadyAborting = abortRequested;
            abortRequested = true;
            lifecycleGeneration++;
            connections = detachAllConnectionsLocked();
            subscriptions = new ArrayList<>(sessionSubscriptions);
            sessionSubscriptions.clear();
            registeredEventPort = null;
            registeredSessionId = null;
        }

        Throwable failure = null;
        try {
            closeConnections(connections);
        } catch (RuntimeException | Error closeFailure) {
            failure = closeFailure;
        }
        for (RuntimeEventSubscription subscription : subscriptions) {
            try {
                subscription.close();
            } catch (RuntimeException | Error unregisterFailure) {
                failure = combineFailures(failure, unregisterFailure);
            }
        }
        if (!retire && !alreadyAborting) {
            synchronized (lifecycleLock) {
                abortRequested = false;
            }
        }
        rethrowFailure(failure);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Connection getConnection(final String driver, final String url,
            final String username, final String password) {

        final String connectionKey = getConnectionKey(driver, url, username);
        final long generation;
        synchronized (lifecycleLock) {
            if (abortRequested) {
                throw new IllegalStateException("Connection pool is aborting or retired");
            }
            generation = lifecycleGeneration;
            ConnectionProxy existing = registry.lookup(connectionKey);
            if (existing != null) {
                return existing;
            }
        }

        // DriverManager may block on DNS, TCP connect or authentication. Never
        // hold the lifecycle lock while invoking a JDBC driver.
        Connection physical = createNewConnection(driver, url, username, password);
        ConnectionProxy candidate = createConnectionProxy(physical);
        ConnectionProxy existing;
        boolean rejected;
        synchronized (lifecycleLock) {
            rejected = abortRequested || generation != lifecycleGeneration;
            existing = rejected ? null : registry.lookup(connectionKey);
            if (!rejected && existing == null) {
                try {
                    registry.bind(connectionKey, candidate);
                } catch (AlreadyBoundException failure) {
                    existing = registry.lookup(connectionKey);
                    if (existing == null) {
                        rejected = true;
                    }
                }
            }
        }

        if (rejected) {
            IllegalStateException failure =
                new IllegalStateException("Connection pool was aborted while JDBC connection was being created");
            try {
                physical.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
        if (existing != null) {
            try {
                physical.close();
            } catch (SQLException closeFailure) {
                throw new DatabaseException(closeFailure);
            }
            return existing;
        }
        return candidate;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Connection getConnection(final String name) {
        throw new UnsupportedOperationException(
                "Does not support retrieval of connection by name");
    }

    /**
     * Reacts on the end of configuration execution releasing all pooled
     * database connections.
     *
     * @param event {@link SessionCompletedEvent} occurred (v2.2.1: updated from ScraperExecutionEndEvent)
     */
    public void onExecutionEnd(final SessionCompletedEvent event) {
        LOG.debug("POOL: " + this);
        closeForSession(event.getSessionId());
    }

    /**
     * Reacts on the configuration execution error releasing all pooled database
     * connections.
     *
     * @param event {@link SessionFailedEvent} occurred (v2.2.1: updated from ScraperExecutionErrorEvent)
     */
    public void onExecutionError(final SessionFailedEvent event) {
        closeForSession(event.getSessionId());
    }

    /**
     * Reacts on explicit session cancellation and releases all pooled
     * database connections.
     *
     * @param event the cancellation event
     */
    public void onExecutionCancelled(final SessionCancelledEvent event) {
        closeForSession(event.getSessionId());
    }

    private boolean isOwningSessionLocked(String sessionId) {
        return registeredEventPort != null && registeredSessionId != null
            && registeredSessionId.equals(sessionId);
    }

    private List<ConnectionProxy> detachAllConnectionsLocked() {
        List<ConnectionProxy> connections = new ArrayList<>();
        for (String key : new ArrayList<String>(registry.listBound())) {
            ConnectionProxy connection = registry.lookup(key);
            if (connection != null) {
                connections.add(connection);
            }
            registry.unbind(key);
        }
        return connections;
    }

    private void closeConnections(List<ConnectionProxy> connections) {
        LOG.info("Releasing all database connections...");
        SQLException firstFailure = null;
        for (ConnectionProxy connection : connections) {
            try {
                connection.getTargetConnection().close();
            } catch (SQLException failure) {
                if (firstFailure == null) {
                    firstFailure = failure;
                } else if (firstFailure != failure) {
                    firstFailure.addSuppressed(failure);
                }
            }
        }
        LOG.info("Connections released.");
        if (firstFailure != null) {
            throw new DatabaseException(firstFailure);
        }
    }

    private Throwable combineFailures(Throwable primary, Throwable next) {
        if (primary == null) {
            return next;
        }
        if (primary != next) {
            primary.addSuppressed(next);
        }
        return primary;
    }

    private void rethrowFailure(Throwable failure) {
        if (failure instanceof RuntimeException) {
            throw (RuntimeException) failure;
        }
        if (failure instanceof Error) {
            throw (Error) failure;
        }
    }

    private Connection createNewConnection(final String driver,
            final String url, final String username, final String password) {
        try {
            LOG.info("Creating new database connection for url: {}", url);
            driverManager.registerDriver(driver);
            return java.sql.DriverManager.getConnection(
                    url, username, password);
        } catch (ClassNotFoundException e) {
            throw new DatabaseException(e);
        } catch (SQLException e) {
            throw new DatabaseException(e);
        }
    }

    private String getConnectionKey(final String driver, final String url,
            final String username) {
        return new StringBuilder(driver)
            .append(url)
            .append(username)
            .toString();
    }

    private ConnectionProxy createConnectionProxy(final Connection delegate) {
        return (ConnectionProxy) Proxy.newProxyInstance(
                this.getClass().getClassLoader(),
                new Class< ? >[] {ConnectionProxy.class},
                new ConnectionProxyInvocationHandler(delegate));
    }

    /**
     * Registry binding string-based key with proxied database
     * {@link Connection} instance.
     */
    private static final class ConnectionsRegistry extends
            AbstractRegistry<String, ConnectionProxy> {
    }

    /**
     * Dynamic proxy {@link InvocationHandler}. Suppress calls to
     * {@link Connection#close()} method as well as implements
     * {@link ConnectionProxy#getTargetConnection()} method returning proxied
     * delegate instance.
     * <p>
     * Connection close is suppressed to make it possible to reuse existing
     * connections and because only the pool itself should decide when to close
     * the connection.
     */
    private static final class ConnectionProxyInvocationHandler implements
            InvocationHandler {

        private final Connection delegate;

        public ConnectionProxyInvocationHandler(final Connection delegate) {
            this.delegate = delegate;
        }

        @Override
        public Object invoke(final Object proxy, final Method method,
                final Object[] args) throws Throwable {

            if (ConnectionProxy.class.getMethod("getTargetConnection")
                    .equals(method)) {
                return this.delegate;
            }

            if (Connection.class.getMethod("close")
                    .equals(method)) {
                return null;
            }
            return method.invoke(delegate, args);
        }
    }
}
