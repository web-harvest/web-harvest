/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright notice,
 *   this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote products
 *   derived from this software without specific prior written permission.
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
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISING OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */
package org.webharvest.plugin.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Executes one JDBC statement, serializes its result, and retires statement resources.
 *
 * <p>Connection acquisition and ownership remain with {@link DatabasePlugin}.
 * This class owns only the per-operation statement lifecycle and the legacy
 * XML result representation.</p>
 */
final class DatabaseSqlExecutor {

    private DatabaseSqlExecutor() {
        // Utility class.
    }

    /**
     * Executes a prepared statement and serializes the result using the legacy XML contract.
     *
     * @param connection connection already acquired by the caller
     * @param sql SQL statement to execute
     * @param queryTimeoutSeconds JDBC query timeout in seconds, or zero for the driver default
     * @param resourceAccess optional owner-scoped access used to register statement cancellation and cleanup
     * @return query result XML or the affected-row count
     * @throws SQLException if statement execution or cleanup fails
     */
    static Variable execute(final Connection connection, final String sql, final int queryTimeoutSeconds,
                            final ExecutionResourceAccess resourceAccess) throws SQLException {
        PreparedStatement statement = null;
        ResultSet resultSet = null;
        ExecutionResourceAccess.OperationResource statementResource = null;
        ExecutionResourceAccess.Lease statementLease = null;
        CountDownLatch statementCloseCompleted = null;
        Throwable primaryFailure = null;
        try {
            statement = connection.prepareStatement(sql);
            if (queryTimeoutSeconds > 0) {
                statement.setQueryTimeout(queryTimeoutSeconds);
            }
            if (resourceAccess != null) {
                PreparedStatement activeStatement = statement;
                CountDownLatch closeCompleted = new CountDownLatch(1);
                statementCloseCompleted = closeCompleted;
                statementResource = resourceAccess.registerOperationResource(
                    "jdbc/statement/" + UUID.randomUUID(),
                    activeStatement::cancel,
                    () -> {
                        try {
                            activeStatement.close();
                        } catch (SQLException | RuntimeException failure) {
                            throw failure;
                        } finally {
                            closeCompleted.countDown();
                        }
                    });
                statementLease = statementResource.acquire();
            }

            if (sql.trim().toLowerCase().startsWith("select")) {
                // Query operation
                resultSet = statement.executeQuery();
                StringBuilder result = new StringBuilder();
                result.append("<results>");

                while (resultSet.next()) {
                    result.append("<row>");
                    int columnCount = resultSet.getMetaData().getColumnCount();
                    for (int i = 1; i <= columnCount; i++) {
                        String columnName = resultSet.getMetaData().getColumnLabel(i);
                        String value = resultSet.getString(i);
                        result.append("<column name=\"")
                              .append(escapeXml(columnName != null ? columnName : ""))
                              .append("\">")
                              .append(escapeXml(value != null ? value : ""))
                              .append("</column>");
                    }
                    result.append("</row>");
                }

                result.append("</results>");
                return new NodeVariable(result.toString());

            } else {
                // Update/Insert/Delete operation
                int rowsAffected = statement.executeUpdate();
                return new NodeVariable("Rows affected: " + rowsAffected);
            }

        } catch (SQLException failure) {
            primaryFailure = failure;
            throw failure;
        } catch (RuntimeException | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            SQLException cleanupFailure = null;
            if (resultSet != null) {
                try {
                    resultSet.close();
                } catch (SQLException failure) {
                    cleanupFailure = failure;
                }
            }
            if (statementLease != null) {
                try {
                    statementLease.close();
                } catch (RuntimeException | Error failure) {
                    if (cleanupFailure == null) {
                        cleanupFailure = new SQLException("Failed to release JDBC statement lease", failure);
                    } else {
                        cleanupFailure.addSuppressed(failure);
                    }
                }
            }
            if (statementResource != null) {
                try {
                    statementResource.close();
                } catch (RuntimeException | Error failure) {
                    if (cleanupFailure == null) {
                        cleanupFailure = new SQLException("Failed to close managed JDBC statement", failure);
                    } else {
                        cleanupFailure.addSuppressed(failure);
                    }
                } finally {
                    // The connection lease is released by doExecute only after this
                    // callback completes, so a delayed abort cannot race pool close.
                    awaitResourceClose(statementResource, statementCloseCompleted);
                }
                if (statementResource.getState() != ExecutionResourceAccess.ResourceState.CLOSED) {
                    SQLException failure = new SQLException(
                        "Managed JDBC statement did not retire: " + statementResource.getState(),
                        statementResource.getCloseFailure());
                    if (cleanupFailure == null) {
                        cleanupFailure = failure;
                    } else {
                        cleanupFailure.addSuppressed(failure);
                    }
                }
            } else if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException failure) {
                    if (cleanupFailure == null) {
                        cleanupFailure = failure;
                    } else if (cleanupFailure != failure) {
                        cleanupFailure.addSuppressed(failure);
                    }
                }
            }
            if (cleanupFailure != null) {
                if (primaryFailure != null) {
                    if (primaryFailure != cleanupFailure) {
                        primaryFailure.addSuppressed(cleanupFailure);
                    }
                } else {
                    throw cleanupFailure;
                }
            }
        }
    }


    /**
     * Waits for the provider callback and the ledger's subsequent state/token
     * publication. The provider latch is signalled before the ledger marks the
     * registration CLOSED, so observing the latch alone is not a retirement proof.
     *
     * @param resource registered resource whose retirement must be observed
     * @param providerCloseCompleted latch signalled when the provider close callback returns
     */
    static void awaitResourceClose(final ExecutionResourceAccess.ResourceHandle resource,
                                    final CountDownLatch providerCloseCompleted) {
        if (resource == null || providerCloseCompleted == null) {
            return;
        }
        boolean interrupted = false;
        while (true) {
            ExecutionResourceAccess.ResourceState state = resource.getState();
            if (state == ExecutionResourceAccess.ResourceState.CLOSED) {
                while (!resource.isRetired()) {
                    Thread.yield();
                }
                break;
            }
            if (state == ExecutionResourceAccess.ResourceState.CLOSE_FAILED
                || state == ExecutionResourceAccess.ResourceState.QUARANTINED) {
                break;
            }
            try {
                if (providerCloseCompleted.getCount() > 0) {
                    providerCloseCompleted.await();
                } else {
                    // The provider callback returned; the ledger publishes CLOSED
                    // and retires the token immediately after this callback.
                    Thread.yield();
                }
            } catch (InterruptedException interruption) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }


    /**
     * Escapes a JDBC value or column label for inclusion in the legacy XML result document.
     *
     * @param value value to escape
     * @return XML-safe text
     */
    private static String escapeXml(final String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
