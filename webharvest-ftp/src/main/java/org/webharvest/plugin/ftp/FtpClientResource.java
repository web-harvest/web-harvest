/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.ftp;

import org.apache.commons.net.ftp.FTPClient;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ExecutionDeadline;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Owns one FTP operation's client, cancellation boundary and resource lease.
 *
 * <p>Managed executions register the client before any network I/O. Owner
 * termination disconnects both control and active data sockets; final close
 * independently attempts logout and disconnect after the operation lease drains.
 * Legacy contexts without resource access retain local finally-based cleanup.</p>
 */
final class FtpClientResource implements AutoCloseable {

    private final FTPClient client;
    private final ExecutionResourceAccess.OperationResource operation;
    private final ExecutionResourceAccess.Lease lease;
    private final AtomicBoolean abortRequested;

    private FtpClientResource(FTPClient client,
                              ExecutionResourceAccess.OperationResource operation,
                              ExecutionResourceAccess.Lease lease,
                              AtomicBoolean abortRequested) {
        this.client = client;
        this.operation = operation;
        this.lease = lease;
        this.abortRequested = abortRequested;
    }

    static FtpClientResource open(DynamicScopeContext context) {
        ExecutionDeadline deadline = context == null ? null : context.getExecutionDeadline();
        FTPClient client = FtpClientFactory.create(deadline);
        ExecutionResourceAccess access = context == null ? null : context.getResourceAccess();
        if (access == null) {
            return new FtpClientResource(client, null, null, new AtomicBoolean());
        }

        AtomicBoolean abortRequested = new AtomicBoolean();
        ExecutionResourceAccess.OperationResource operation;
        try {
            operation = access.registerOperationResource(
                "ftp/client/" + UUID.randomUUID(),
                () -> {
                    abortRequested.set(true);
                    disconnect(client);
                },
                () -> closeClient(client));
        } catch (RuntimeException | Error failure) {
            try {
                closeClient(client);
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }

        ExecutionResourceAccess.Lease lease;
        try {
            lease = operation.acquire();
        } catch (RuntimeException | Error failure) {
            operation.close();
            throw failure;
        }
        return new FtpClientResource(client, operation, lease, abortRequested);
    }

    FTPClient getClient() {
        return client;
    }

    boolean wasAbortRequested() {
        return abortRequested.get();
    }

    void applyDeadlineToConnectedSocket() throws IOException {
        if (client instanceof FtpClientFactory.ManagedFtpClient) {
            ((FtpClientFactory.ManagedFtpClient) client).applyDeadlineToConnectedSocket();
        }
    }

    @Override
    public void close() throws IOException {
        if (lease != null) {
            lease.close();
        }
        if (operation != null) {
            operation.close();
            return;
        }
        closeClient(client);
    }

    private static void disconnect(FTPClient client) throws IOException {
        // This is the abort path: never wait for the FTPClient monitor, which may
        // be held by the blocking transfer being aborted. ManagedFtpClient uses
        // its own data-socket admission lock to close data and control sockets.
        client.disconnect();
    }

    static void closeClient(FTPClient client) throws IOException {
        synchronized (client) {
            IOException failure = null;
            if (client.isConnected()) {
                try {
                    client.logout();
                } catch (IOException logoutFailure) {
                    failure = logoutFailure;
                }
            }
            try {
                // Always attempt disconnect, even if logout failed.
                client.disconnect();
            } catch (IOException disconnectFailure) {
                if (failure == null) {
                    failure = disconnectFailure;
                } else if (failure != disconnectFailure) {
                    failure.addSuppressed(disconnectFailure);
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }
}
