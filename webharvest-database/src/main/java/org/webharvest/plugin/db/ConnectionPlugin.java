/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.db;

import java.sql.Connection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.database.StandaloneConnectionPool;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Connection plugin for defining named JDBC connection configurations.
 * Each definition reuses a single connection through its session-scoped factory; it is not a configurable multi-connection pool.
 * 
 * Example usage:
 * <pre>
 * &lt;connection id="mainDB" driver="org.postgresql.Driver" 
 *             url="jdbc:postgresql://localhost/mydb"
 *             username="user" password="pass" poolSize="10"/&gt;
 * 
 * &lt;database connection="mainDB" sql="SELECT * FROM users"/&gt;
 * </pre>
 * 
 * @author WebHarvest Team
 * @since 2.2.0
 */
@CorePlugin(elementName = "connection", namespace = "http://org.webharvest/schema/2.1/core")
public class ConnectionPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConnectionPlugin.class);

    private static final String ID_ATT_NAME = "id";
    private static final String DRIVER_ATT_NAME = "driver";
    private static final String URL_ATT_NAME = "url";
    private static final String USERNAME_ATT_NAME = "username";
    private static final String PASSWORD_ATT_NAME = "password";
    private static final String POOL_SIZE_ATT_NAME = "poolSize";
    
    // Internal context keys must obey VariableName rules (names cannot start with underscores).
    private static final String CONNECTION_FACTORY_KEY_PREFIX = "webharvest_db_factory_";

    /**
     * Validates the named JDBC connection configuration during initialization.
     *
     * @param configuration configuration supplied for this plugin instance
     * @throws PluginException if the configuration is null or a required attribute is missing
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        doValidateConfiguration(configuration);
    }

    /**
     * Creates a session-owned connection factory and registers it under the configured ID.
     *
     * @param context execution context receiving the named connection factory
     * @return the empty variable after the connection factory has been registered
     * @throws InterruptedException if execution is interrupted
     * @throws RuntimeException if the named connection factory cannot be registered
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        String id = config.getProperty(ID_ATT_NAME, "");
        String driver = config.getProperty(DRIVER_ATT_NAME, "");
        String url = config.getProperty(URL_ATT_NAME, "");
        String username = config.getProperty(USERNAME_ATT_NAME, "");
        String password = config.getProperty(PASSWORD_ATT_NAME, "");
        
        LOGGER.info("Creating connection: id=" + id + ", driver=" + driver + ", url=" + url);
        
        try {
            // Create connection factory for this connection
            StandaloneConnectionPool connectionFactory = new StandaloneConnectionPool();
            ExecutionResourceAccess resourceAccess = context.getResourceAccess();
            ExecutionResourceAccess.ResourceHandle resourceHandle = null;
            if (resourceAccess != null) {
                // SQL statements own OPERATION-scoped abort handles. The SESSION pool
                // must remain physically open until every operation lease has drained.
                resourceHandle = resourceAccess.registerSessionResource(
                    "jdbc/named/" + id, null, connectionFactory::closeAndRetire);
            } else if (context.getEventPort() != null && context.getSession() != null) {
                // Compatibility for contexts created outside the managed service.
                connectionFactory.registerForSession(
                    context.getEventPort(), context.getSession().getSessionId());
            }

            // Store the session-owned factory and its lease token for later use.
            String factoryKey = CONNECTION_FACTORY_KEY_PREFIX + id;
            context.setLocalVar(factoryKey, new ConnectionFactoryVariable(
                connectionFactory, driver, url, username, password, resourceHandle));
            
            LOGGER.info("Connection '" + id + "' registered successfully");
            
            return EmptyVariable.INSTANCE;
            
        } catch (Exception e) {
            LOGGER.error("Failed to create connection: " + id, e);
            throw new RuntimeException("Failed to create connection '" + id + "': " + e.getMessage(), e);
        }
    }

    /**
     * Validates the required connection ID, JDBC driver and URL attributes.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException if the configuration is null or a required attribute is missing
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String id = configuration.getProperty(ID_ATT_NAME, "");
        if (id.isEmpty()) {
            throw new PluginValidationException("Connection 'id' attribute is required");
        }
        
        String driver = configuration.getProperty(DRIVER_ATT_NAME, "");
        if (driver.isEmpty()) {
            throw new PluginValidationException("Connection 'driver' attribute is required");
        }
        
        String url = configuration.getProperty(URL_ATT_NAME, "");
        if (url.isEmpty()) {
            throw new PluginValidationException("Connection 'url' attribute is required");
        }
    }

    /**
     * Returns the metadata that identifies the named JDBC connection plugin.
     *
     * @return metadata descriptor for the {@code connection} element
     */
    @Override
    public PluginMetadata getMetadata() {
        return new PluginMetadata() {
            @Override
            public String getName() { return "Connection Plugin"; }
            
            @Override
            public String getDescription() { 
                return "Plugin for defining named JDBC connections with per-session connection reuse"; 
            }
            
            @Override
            public String getId() { return "connection"; }
            
            @Override
            public String getVersion() { return "2.2.0"; }
            
            @Override
            public String getAuthor() { return "Web-Harvest Team"; }
            
            @Override
            public String getCategory() { return "database"; }
            
            @Override
            public String[] getTags() { return new String[]{"database", "connection", "reuse"}; }
            
            @Override
            public String[] getDependencies() { return new String[0]; }
            
            @Override
            public String getClassName() { return ConnectionPlugin.class.getName(); }
            
            @Override
            public boolean isCorePlugin() { return false; }
            
            @Override
            public String getElementName() { return "connection"; }
            
            @Override
            public String getNamespace() { return "http://org.webharvest/schema/2.1/core"; }
            
            @Override
            public PluginConfigurationSchema getConfigurationSchema() {
                return ConnectionPlugin.this.getConfigurationSchema();
            }
        };
    }

    /**
     * Returns the schema for a named JDBC connection declaration.
     * The schema requires id, driver and url; accepts optional username,
     * password and legacy poolSize attributes; and does not permit a body or child elements.
     * The poolSize attribute does not configure a multi-connection pool.
     *
     * @return the named connection configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new PluginConfigurationSchema() {
            @Override
            public AttributeDefinition[] getAttributeDefinitions() {
                return new AttributeDefinition[0];
            }
            
            @Override
            public String getVersion() { return "2.2.0"; }
            
            @Override
            public boolean allowsBody() { return false; }
            
            @Override
            public String[] getRequiredSubElements() { return new String[0]; }
            
            @Override
            public String[] getAllowedSubElements() { return new String[0]; }
            
            @Override
            public String[] getOptionalAttributes() { 
                return new String[]{USERNAME_ATT_NAME, PASSWORD_ATT_NAME, POOL_SIZE_ATT_NAME}; 
            }
            
            @Override
            public String[] getRequiredAttributes() { 
                return new String[]{ID_ATT_NAME, DRIVER_ATT_NAME, URL_ATT_NAME}; 
            }
            
            @Override
            public AttributeDefinition getAttribute(String name) {
                for (AttributeDefinition attr : getAttributeDefinitions()) {
                    if (attr.getName().equals(name)) {
                        return attr;
                    }
                }
                return null;
            }
            
            @Override
            public void validate(PluginConfiguration configuration) throws PluginValidationException {
                doValidateConfiguration(configuration);
            }
        };
    }
    
    /**
     * Variable wrapper for ConnectionFactory with connection parameters.
     */
    private static class ConnectionFactoryVariable extends NodeVariable {
        private final StandaloneConnectionPool factory;
        private final String driver;
        private final String url;
        private final String username;
        private final String password;
        private final ExecutionResourceAccess.ResourceHandle resourceHandle;

        public ConnectionFactoryVariable(StandaloneConnectionPool factory, String driver,
                                         String url, String username, String password,
                                         ExecutionResourceAccess.ResourceHandle resourceHandle) {
            super("Connection[" + url + "]");
            this.factory = factory;
            this.driver = driver;
            this.url = url;
            this.username = username;
            this.password = password;
            this.resourceHandle = resourceHandle;
        }

        public Connection getConnection() throws Exception {
            if (resourceHandle != null) {
                throw new IllegalStateException(
                    "Managed JDBC connections must be acquired with a resource lease");
            }
            return createConnection();
        }

        private Connection createConnection() throws Exception {
            return factory.getConnection(driver, url, username, password);
        }

        public NamedConnectionLease acquireConnection() throws Exception {
            ExecutionResourceAccess.Lease lease =
                resourceHandle == null ? null : resourceHandle.acquire();
            try {
                return new NamedConnectionLease(createConnection(), lease);
            } catch (Exception | Error failure) {
                if (lease != null) {
                    try {
                        lease.close();
                    } catch (RuntimeException | Error cleanupFailure) {
                        if (failure != cleanupFailure) {
                            failure.addSuppressed(cleanupFailure);
                        }
                    }
                }
                throw failure;
            }
        }

        public void close() {
            if (resourceHandle != null) {
                throw new IllegalStateException(
                    "Managed JDBC pools are closed by their execution resource owner");
            }
            factory.closeAllConnections();
        }
    }

    /** A named JDBC connection protected by its owning session resource lease. */
    public static final class NamedConnectionLease implements AutoCloseable {
        private final Connection connection;
        private final ExecutionResourceAccess.Lease lease;
        private final java.util.concurrent.atomic.AtomicBoolean closed =
            new java.util.concurrent.atomic.AtomicBoolean();

        private NamedConnectionLease(Connection connection, ExecutionResourceAccess.Lease lease) {
            this.connection = connection;
            this.lease = lease;
        }

        /**
         * Returns the JDBC connection associated with this lease.
         *
         * @return the leased JDBC connection
         */
        public Connection getConnection() {
            return connection;
        }

        /**
         * Releases this lease at most once; physical connection closure remains owned by the pool.
         */
        @Override
        public void close() {
            if (closed.compareAndSet(false, true) && lease != null) {
                lease.close();
            }
        }
    }
    
    /**
     * Legacy unleased connection lookup. Managed execution should use
     * {@link #acquireNamedConnection(DynamicScopeContext, String)}.
     *
     * @param context execution context containing the named connection factory
     * @param connectionId ID used when the connection was declared
     * @return a JDBC connection without an execution-scoped resource lease
     * @throws Exception if the JDBC connection cannot be created
     * @throws RuntimeException if the named connection is not registered or is not a connection factory
     * @deprecated does not hold a resource lease while the connection is used
     */
    @Deprecated
    public static Connection getNamedConnection(DynamicScopeContext context, String connectionId) throws Exception {
        String factoryKey = CONNECTION_FACTORY_KEY_PREFIX + connectionId;
        Variable var = context.getVar(factoryKey);
        
        if (var == null) {
            throw new RuntimeException("Connection '" + connectionId + "' not found. Define it using <connection id=\"" + connectionId + "\" .../>");
        }
        
        if (!(var instanceof ConnectionFactoryVariable)) {
            throw new RuntimeException("Variable '" + connectionId + "' is not a database connection");
        }
        
        ConnectionFactoryVariable factoryVar = (ConnectionFactoryVariable) var;
        return factoryVar.getConnection();
    }

    /**
     * Acquires a named connection together with its execution-scoped resource lease.
     *
     * @param context execution context containing the named connection factory
     * @param connectionId ID used when the connection was declared
     * @return a connection lease that must be closed when the SQL operation ends
     * @throws Exception if the JDBC connection cannot be created
     * @throws RuntimeException if the named connection is not registered
     */
    public static NamedConnectionLease acquireNamedConnection(
        DynamicScopeContext context, String connectionId) throws Exception {
        String factoryKey = CONNECTION_FACTORY_KEY_PREFIX + connectionId;
        Variable var = context.getVar(factoryKey);
        if (!(var instanceof ConnectionFactoryVariable)) {
            throw new RuntimeException("Connection '" + connectionId + "' is not registered");
        }
        return ((ConnectionFactoryVariable) var).acquireConnection();
    }

    /**
     * Releases a named connection pool only for legacy contexts without the
     * execution resource access capability.
     *
     * @param context execution context containing the named connection factory
     * @param connectionId ID used when the connection was declared
     * @deprecated managed execution owns the pool through its resource ledger
     */
    @Deprecated
    public static void closeNamedConnection(DynamicScopeContext context, String connectionId) {
        String factoryKey = CONNECTION_FACTORY_KEY_PREFIX + connectionId;
        Variable var = context.getVar(factoryKey);
        if (var instanceof ConnectionFactoryVariable) {
            ((ConnectionFactoryVariable) var).close();
        }
    }
}

