package org.webharvest.plugin.ftp;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.net.ftp.FTPClient;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.testng.annotations.Test;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.resource.ExecutionResourceAccess;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

/** Contract tests for the FTP operation resource adapter. */
public class FtpClientResourceTest {

    @Test
    public void managedClientIsRegisteredAndLeasePrecedesOperationClose() throws Exception {
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        ExecutionResourceAccess access = mock(ExecutionResourceAccess.class);
        ExecutionResourceAccess.OperationResource operation =
            mock(ExecutionResourceAccess.OperationResource.class);
        ExecutionResourceAccess.Lease lease = mock(ExecutionResourceAccess.Lease.class);
        when(context.getResourceAccess()).thenReturn(access);
        when(access.registerOperationResource(anyString(),
                any(ExecutionResourceAccess.AbortAction.class),
                any(ExecutionResourceAccess.CloseAction.class))).thenReturn(operation);
        when(operation.acquire()).thenReturn(lease);

        FtpClientResource resource = FtpClientResource.open(context);
        FTPClient client = resource.getClient();

        assertNotNull(client);
        assertEquals(client.getConnectTimeout(), FtpClientFactory.CONNECT_TIMEOUT_MILLIS);
        assertEquals(client.getDefaultTimeout(), FtpClientFactory.CONTROL_TIMEOUT_MILLIS);
        assertEquals(client.getDataTimeout().toMillis(), (long) FtpClientFactory.DATA_TIMEOUT_MILLIS);

        ArgumentCaptor<ExecutionResourceAccess.AbortAction> abort =
            ArgumentCaptor.forClass(ExecutionResourceAccess.AbortAction.class);
        ArgumentCaptor<ExecutionResourceAccess.CloseAction> close =
            ArgumentCaptor.forClass(ExecutionResourceAccess.CloseAction.class);
        verify(access).registerOperationResource(anyString(), abort.capture(), close.capture());
        assertNotNull(abort.getValue(), "Managed FTP operations require an abort action");
        assertNotNull(close.getValue(), "Managed FTP operations require a final close action");
        close.getValue().close();

        resource.close();

        InOrder order = inOrder(lease, operation);
        order.verify(lease).close();
        order.verify(operation).close();
    }

    @Test
    public void finalCloseAttemptsDisconnectWhenLogoutFails() throws Exception {
        FTPClient client = mock(FTPClient.class);
        java.io.IOException logoutFailure = new java.io.IOException("logout failed");
        when(client.isConnected()).thenReturn(true);
        doThrow(logoutFailure).when(client).logout();

        try {
            FtpClientResource.closeClient(client);
            throw new AssertionError("Logout failure must be surfaced");
        } catch (java.io.IOException actual) {
            assertSame(actual, logoutFailure);
        }

        verify(client).disconnect();
    }

    @Test
    public void legacyContextCanOpenAndCloseWithoutResourceAccess() throws Exception {
        FtpClientResource resource = FtpClientResource.open(null);
        assertNotNull(resource.getClient());
        resource.close();
    }

    @Test
    public void registrationFailureClosesUnregisteredClient() {
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        ExecutionResourceAccess access = mock(ExecutionResourceAccess.class);
        when(context.getResourceAccess()).thenReturn(access);
        when(access.registerOperationResource(anyString(),
                any(ExecutionResourceAccess.AbortAction.class),
                any(ExecutionResourceAccess.CloseAction.class)))
            .thenThrow(new IllegalStateException("registration rejected"));

        try {
            FtpClientResource.open(context);
            throw new AssertionError("Expected registration failure");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "registration rejected");
        }
    }

    @Test
    public void leaseAdmissionFailureClosesRegisteredOperation() {
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        ExecutionResourceAccess access = mock(ExecutionResourceAccess.class);
        ExecutionResourceAccess.OperationResource operation =
            mock(ExecutionResourceAccess.OperationResource.class);
        when(context.getResourceAccess()).thenReturn(access);
        when(access.registerOperationResource(anyString(),
                any(ExecutionResourceAccess.AbortAction.class),
                any(ExecutionResourceAccess.CloseAction.class))).thenReturn(operation);
        when(operation.acquire()).thenThrow(new IllegalStateException("lease rejected"));

        try {
            FtpClientResource.open(context);
            throw new AssertionError("Expected lease admission failure");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "lease rejected");
        }

        verify(operation).close();
    }

    @Test
    public void finalCloseSurfacesDisconnectFailureWhenLogoutIsNotAttempted() throws Exception {
        FTPClient client = mock(FTPClient.class);
        java.io.IOException disconnectFailure = new java.io.IOException("disconnect failed");
        when(client.isConnected()).thenReturn(false);
        doThrow(disconnectFailure).when(client).disconnect();

        try {
            FtpClientResource.closeClient(client);
            throw new AssertionError("Disconnect failure must be surfaced");
        } catch (java.io.IOException actual) {
            assertSame(actual, disconnectFailure);
        }
    }

    @Test
    public void finalCloseSuppressesDisconnectFailureBehindLogoutFailure() throws Exception {
        FTPClient client = mock(FTPClient.class);
        java.io.IOException logoutFailure = new java.io.IOException("logout failed");
        java.io.IOException disconnectFailure = new java.io.IOException("disconnect failed");
        when(client.isConnected()).thenReturn(true);
        doThrow(logoutFailure).when(client).logout();
        doThrow(disconnectFailure).when(client).disconnect();

        try {
            FtpClientResource.closeClient(client);
            throw new AssertionError("Logout failure must be surfaced");
        } catch (java.io.IOException actual) {
            assertSame(actual, logoutFailure);
            assertEquals(actual.getSuppressed().length, 1);
            assertSame(actual.getSuppressed()[0], disconnectFailure);
        }
    }

    @Test
    public void finalCloseDoesNotSuppressTheSameFailureTwice() throws Exception {
        FTPClient client = mock(FTPClient.class);
        java.io.IOException failure = new java.io.IOException("shared close failure");
        when(client.isConnected()).thenReturn(true);
        doThrow(failure).when(client).logout();
        doThrow(failure).when(client).disconnect();

        try {
            FtpClientResource.closeClient(client);
            throw new AssertionError("Close failure must be surfaced");
        } catch (java.io.IOException actual) {
            assertSame(actual, failure);
            assertEquals(actual.getSuppressed().length, 0);
        }
    }

    @Test
    public void managedDisconnectAttemptsAllDataSocketsAndAggregatesFailures() throws Exception {
        FtpClientFactory.ManagedFtpClient client = new FtpClientFactory.ManagedFtpClient();
        Socket first = mock(Socket.class);
        Socket second = mock(Socket.class);
        java.io.IOException firstFailure = new java.io.IOException("first data close");
        java.io.IOException secondFailure = new java.io.IOException("second data close");
        doThrow(firstFailure).when(first).close();
        doThrow(secondFailure).when(second).close();
        client.trackDataSocket(first);
        client.trackDataSocket(second);

        try {
            client.disconnect();
            throw new AssertionError("Data socket close failures must be surfaced");
        } catch (java.io.IOException actual) {
            assertTrue(actual == firstFailure || actual == secondFailure);
            assertEquals(actual.getSuppressed().length, 1);
            assertTrue(actual.getSuppressed()[0] == firstFailure
                || actual.getSuppressed()[0] == secondFailure);
            assertTrue(actual.getSuppressed()[0] != actual);
        }

        verify(first).close();
        verify(second).close();
    }

    @Test
    public void managedDisconnectDoesNotSelfSuppressRepeatedDataSocketFailure() throws Exception {
        FtpClientFactory.ManagedFtpClient client = new FtpClientFactory.ManagedFtpClient();
        Socket first = mock(Socket.class);
        Socket second = mock(Socket.class);
        java.io.IOException failure = new java.io.IOException("shared data close failure");
        doThrow(failure).when(first).close();
        doThrow(failure).when(second).close();
        client.trackDataSocket(first);
        client.trackDataSocket(second);

        try {
            client.disconnect();
            throw new AssertionError("Data socket close failure must be surfaced");
        } catch (java.io.IOException actual) {
            assertSame(actual, failure);
            assertEquals(actual.getSuppressed().length, 0);
        }

        verify(first).close();
        verify(second).close();
    }

    @Test
    public void graceTerminationAbortsBlockedRetrieveAndWaitsForWorkerExit() throws Exception {
        ServerSocket controlServer = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
        ServerSocket dataServer = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
        CountDownLatch dataAccepted = new CountDownLatch(1);
        CountDownLatch dataClosed = new CountDownLatch(1);
        AtomicReference<Throwable> serverFailure = new AtomicReference<>();
        Thread serverThread = new Thread(() -> serveBlockedRetrieve(
            controlServer, dataServer, dataAccepted, dataClosed, serverFailure), "ftp-grace-test-server");
        serverThread.start();

        ExecutionOwner owner = new ExecutionOwner("ftp-grace-runtime", "ftp-grace-session", 1);
        ResourceLedger ledger = new ResourceLedger(owner.getRuntimeId());
        LedgerExecutionResourceCoordinator resources =
            new LedgerExecutionResourceCoordinator(ledger, owner);
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        ExecutionResourceAccess delegate = resources.getAccess();
        AtomicReference<ExecutionResourceAccess.OperationResource> operationHandle = new AtomicReference<>();
        ExecutionResourceAccess access = new ExecutionResourceAccess() {
            @Override
            public org.webharvest.runtime.session.ExecutionOwner getOwner() {
                return delegate.getOwner();
            }

            @Override
            public ResourceHandle registerSessionResource(String resourceId,
                    AbortAction abortAction, CloseAction closeAction) {
                return delegate.registerSessionResource(resourceId, abortAction, closeAction);
            }

            @Override
            public OperationResource registerOperationResource(String resourceId,
                    AbortAction abortAction, CloseAction closeAction) {
                OperationResource registered = delegate.registerOperationResource(
                    resourceId, abortAction, closeAction);
                operationHandle.set(registered);
                return registered;
            }
        };
        when(context.getResourceAccess()).thenReturn(access);

        ExecutorService worker = Executors.newSingleThreadExecutor();
        FtpClientResource resource = null;
        try {
            resource = FtpClientResource.open(context);
            FTPClient client = resource.getClient();
            client.connect("127.0.0.1", controlServer.getLocalPort());
            assertTrue(client.login("user", "secret"));
            client.enterLocalPassiveMode();
            assertTrue(client.setFileType(FTPClient.BINARY_FILE_TYPE));

            Future<Boolean> transfer = worker.submit(
                () -> client.retrieveFile("blocked.bin", new ByteArrayOutputStream()));
            assertTrue(dataAccepted.await(3, TimeUnit.SECONDS),
                "The local server must observe the active data connection before GRACE");
            FtpClientFactory.ManagedFtpClient managedClient =
                (FtpClientFactory.ManagedFtpClient) client;
            assertTrue(managedClient.awaitDataSocketTracked(3, TimeUnit.SECONDS),
                "The client must publish the accepted data socket into its abort registry");
            assertTrue(managedClient.getActiveDataSocketCount() > 0,
                "The active data socket must be tracked by the managed client");

            // GRACE closes admission and requests provider abort, but it does not
            // claim owner quiescence or retire the operation while its lease is held.
            resources.requestTermination();
            ExecutionResourceAccess.OperationResource registered = operationHandle.get();
            assertNotNull(registered, "The FTP client must be registered with the real execution ledger");
            assertEquals(registered.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED,
                "The active FTP operation must remain quarantined while its worker still holds a lease");
            assertEquals(registered.getActiveLeaseCount(), 1,
                "The unresolved FTP transfer must retain its operation lease");
            assertEquals(managedClient.getActiveDataSocketCount(), 0,
                "Abort must remove and close every tracked data socket");
            assertFalse(client.isConnected(),
                "The control connection must be aborted together with the data connection");
            assertTrue(dataClosed.await(3, TimeUnit.SECONDS),
                "GRACE must close the tracked data socket and unblock the local server");
            assertEquals(ledger.size(), 1,
                "The operation registration must remain retained until the worker releases its lease");

            try {
                transfer.get(3, TimeUnit.SECONDS);
                throw new AssertionError("Aborted FTP transfer must not report success");
            } catch (ExecutionException expected) {
                // The worker has now exited the blocked provider call.
            }

            // Operation close releases the lease and retires the exact ledger token.
            resource.close();
            resource = null;
            assertTrue(ledger.awaitExecutionResourcesRetired(java.time.Duration.ofSeconds(3)),
                "The ledger must publish operation retirement after asynchronous provider close completes");
            assertEquals(registered.getState(), ExecutionResourceAccess.ResourceState.CLOSED,
                "The operation must reach CLOSED only after worker exit and lease release");
            assertTrue(registered.isRetired(), "The exact FTP registration token must be retired");
            assertEquals(ledger.size(), 0,
                "The operation resource may retire only after the worker has exited, its lease is released, "
                    + "and provider close completes");
        } finally {
            if (resource != null) {
                resource.close();
            }
            worker.shutdownNow();
            controlServer.close();
            dataServer.close();
            serverThread.join(3000);
        }
        if (serverFailure.get() != null && !(serverFailure.get() instanceof java.net.SocketException)) {
            throw new AssertionError("FTP test server failed", serverFailure.get());
        }
    }

    @Test
    public void graceTerminationAbortsBlockedStoreAfterPayloadWithoutCompletionReply() throws Exception {
        ServerSocket controlServer = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
        ServerSocket dataServer = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
        CountDownLatch payloadReceived = new CountDownLatch(1);
        CountDownLatch allowCompletionReply = new CountDownLatch(1);
        AtomicInteger receivedBytes = new AtomicInteger();
        AtomicReference<Throwable> serverFailure = new AtomicReference<>();
        Thread serverThread = new Thread(() -> serveBlockedStore(
            controlServer, dataServer, payloadReceived, allowCompletionReply, receivedBytes, serverFailure),
            "ftp-put-grace-test-server");
        serverThread.start();

        ExecutionOwner owner = new ExecutionOwner("ftp-put-grace-runtime", "ftp-put-grace-session", 1);
        ResourceLedger ledger = new ResourceLedger(owner.getRuntimeId());
        LedgerExecutionResourceCoordinator resources =
            new LedgerExecutionResourceCoordinator(ledger, owner);
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        ExecutionResourceAccess delegate = resources.getAccess();
        AtomicReference<ExecutionResourceAccess.OperationResource> operationHandle = new AtomicReference<>();
        ExecutionResourceAccess access = new ExecutionResourceAccess() {
            @Override
            public org.webharvest.runtime.session.ExecutionOwner getOwner() {
                return delegate.getOwner();
            }

            @Override
            public ResourceHandle registerSessionResource(String resourceId,
                    AbortAction abortAction, CloseAction closeAction) {
                return delegate.registerSessionResource(resourceId, abortAction, closeAction);
            }

            @Override
            public OperationResource registerOperationResource(String resourceId,
                    AbortAction abortAction, CloseAction closeAction) {
                OperationResource registered = delegate.registerOperationResource(
                    resourceId, abortAction, closeAction);
                operationHandle.set(registered);
                return registered;
            }
        };
        when(context.getResourceAccess()).thenReturn(access);

        ExecutorService worker = Executors.newSingleThreadExecutor();
        FtpClientResource resource = null;
        boolean terminationRequested = false;
        try {
            resource = FtpClientResource.open(context);
            FTPClient client = resource.getClient();
            client.connect("127.0.0.1", controlServer.getLocalPort());
            assertTrue(client.login("user", "secret"));
            client.enterLocalPassiveMode();
            assertTrue(client.setFileType(FTPClient.BINARY_FILE_TYPE));

            byte[] payload = new byte[128 * 1024];
            Future<Boolean> transfer = worker.submit(
                () -> client.storeFile("uncertain.bin", new ByteArrayInputStream(payload)));

            assertTrue(payloadReceived.await(3, TimeUnit.SECONDS),
                "The local server must receive the complete FTP PUT payload before cancellation");
            assertEquals(receivedBytes.get(), payload.length,
                "The test must establish that all upload bytes reached the server");
            assertFalse(transfer.isDone(),
                "The FTP PUT must remain pending until the server confirms transfer completion");

            // The server deliberately withholds the final 226 reply. The data
            // bytes have arrived, but the client cannot know whether the remote
            // side committed the file when owner termination aborts the control socket.
            resources.requestTermination();
            terminationRequested = true;
            allowCompletionReply.countDown();

            ExecutionResourceAccess.OperationResource registered = operationHandle.get();
            assertNotNull(registered, "The FTP PUT must be registered with the real execution ledger");
            assertEquals(registered.getState(), ExecutionResourceAccess.ResourceState.QUARANTINED,
                "The active FTP PUT must remain quarantined while its worker holds a lease");
            assertEquals(registered.getActiveLeaseCount(), 1,
                "The unresolved FTP PUT must retain its operation lease");
            assertFalse(client.isConnected(),
                "Owner abort must close the FTP control connection while completion is unconfirmed");

            try {
                boolean result = transfer.get(3, TimeUnit.SECONDS);
                assertFalse(result, "An upload without a server completion reply must not report success");
            } catch (ExecutionException expected) {
                // A closed control connection is also a valid failure result;
                // neither outcome confirms the remote file disposition.
            }

            resource.close();
            resource = null;
            assertTrue(ledger.awaitExecutionResourcesRetired(java.time.Duration.ofSeconds(3)),
                "The operation must retire after the blocked FTP PUT worker exits");
            assertEquals(registered.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertTrue(registered.isRetired());
            assertEquals(ledger.size(), 0);
        } finally {
            allowCompletionReply.countDown();
            if (!terminationRequested) {
                resources.requestTermination();
            }
            if (resource != null) {
                resource.close();
            }
            worker.shutdownNow();
            controlServer.close();
            dataServer.close();
            serverThread.join(3000);
        }
        if (serverThread.isAlive()) {
            throw new AssertionError("The controlled FTP server must terminate after the client abort");
        }
        if (serverFailure.get() != null && !(serverFailure.get() instanceof java.net.SocketException)) {
            throw new AssertionError("FTP PUT test server failed", serverFailure.get());
        }
    }

    @Test
    public void dataSocketReturnedDuringAbortIsClosedInsteadOfEscapingTracking() throws Exception {
        FtpClientFactory.ManagedFtpClient client = new FtpClientFactory.ManagedFtpClient();
        CountDownLatch firstCloseStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstClose = new CountDownLatch(1);
        Socket firstDataSocket = new Socket() {
            @Override
            public synchronized void close() throws java.io.IOException {
                firstCloseStarted.countDown();
                try {
                    if (!releaseFirstClose.await(3, TimeUnit.SECONDS)) {
                        throw new java.io.IOException("Timed out waiting to release first data socket");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException("Interrupted while closing first data socket", interrupted);
                }
                super.close();
            }
        };
        client.trackDataSocket(firstDataSocket);

        ExecutorService disconnector = Executors.newSingleThreadExecutor();
        try {
            Future<?> disconnect = disconnector.submit(() -> {
                client.disconnect();
                return null;
            });
            assertTrue(firstCloseStarted.await(3, TimeUnit.SECONDS),
                "Disconnect must snapshot the first socket before the late socket is returned");

            Socket lateDataSocket = mock(Socket.class);
            try {
                client.trackDataSocket(lateDataSocket);
                throw new AssertionError("A data socket must not be admitted after disconnect starts");
            } catch (java.io.IOException expected) {
                assertTrue(expected.getMessage().contains("already disconnecting"));
            }
            verify(lateDataSocket).close();

            releaseFirstClose.countDown();
            disconnect.get(3, TimeUnit.SECONDS);
            assertTrue(firstDataSocket.isClosed());
        } finally {
            releaseFirstClose.countDown();
            disconnector.shutdownNow();
        }
    }

    @Test
    public void activeModeAcceptTracksTheDataSocketBeforeReturning() throws Exception {
        FtpClientFactory.ManagedFtpClient client = new FtpClientFactory.ManagedFtpClient();
        ServerSocket listener = client.getServerSocketFactory().createServerSocket(
                0, 1, java.net.InetAddress.getLoopbackAddress());
        AtomicReference<Socket> accepted = new AtomicReference<>();
        AtomicReference<Throwable> acceptFailure = new AtomicReference<>();
        Thread acceptor = new Thread(() -> {
            try {
                accepted.set(listener.accept());
            } catch (Throwable failure) {
                acceptFailure.set(failure);
            }
        }, "ftp-active-accept-track");
        Socket peer = new Socket();
        try {
            acceptor.start();
            peer.connect(listener.getLocalSocketAddress());
            acceptor.join(3000);
            assertFalse(acceptor.isAlive(), "Active-mode accept must complete after the peer connects");
            if (acceptFailure.get() != null) {
                throw new AssertionError("Active-mode accept failed", acceptFailure.get());
            }
            assertNotNull(accepted.get(), "Active-mode accept must return the connected data socket");
            assertTrue(client.awaitDataSocketTracked(1, TimeUnit.SECONDS),
                    "Active-mode accept must publish the data socket before returning to Commons Net");
            assertEquals(client.getActiveDataSocketCount(), 1);

            client.disconnect();
            assertTrue(accepted.get().isClosed(),
                    "Owner abort must close an active-mode data socket accepted before transfer setup");
            assertEquals(client.getActiveDataSocketCount(), 0);
        } finally {
            peer.close();
            if (accepted.get() != null) {
                accepted.get().close();
            }
            listener.close();
            if (acceptor.isAlive()) {
                acceptor.interrupt();
                acceptor.join(1000);
            }
        }
    }

    @Test
    public void disconnectClosesActiveModeListenerAndUnblocksAccept() throws Exception {
        FtpClientFactory.ManagedFtpClient client = new FtpClientFactory.ManagedFtpClient();
        ServerSocket listener = client.getServerSocketFactory().createServerSocket(
                0, 1, java.net.InetAddress.getLoopbackAddress());
        AtomicReference<Throwable> acceptFailure = new AtomicReference<>();
        CountDownLatch acceptReturned = new CountDownLatch(1);
        Thread acceptor = new Thread(() -> {
            try {
                listener.accept();
            } catch (Throwable failure) {
                acceptFailure.set(failure);
            } finally {
                acceptReturned.countDown();
            }
        }, "ftp-active-accept-abort");
        try {
            acceptor.start();
            client.disconnect();
            assertTrue(acceptReturned.await(3, TimeUnit.SECONDS),
                    "Disconnect must unblock a blocked active-mode accept");
            acceptor.join(1000);
            assertFalse(acceptor.isAlive());
            assertTrue(listener.isClosed(), "Disconnect must close the active-mode data listener");
            assertNotNull(acceptFailure.get(), "A closed active-mode listener must fail accept");
        } finally {
            listener.close();
            if (acceptor.isAlive()) {
                acceptor.interrupt();
                acceptor.join(1000);
            }
        }
    }

    private static void serveBlockedStore(ServerSocket controlServer, ServerSocket dataServer,
                                          CountDownLatch payloadReceived, CountDownLatch allowCompletionReply,
                                          AtomicInteger receivedBytes, AtomicReference<Throwable> serverFailure) {
        try (Socket control = controlServer.accept();
             BufferedReader reader = new BufferedReader(new InputStreamReader(
                 control.getInputStream(), StandardCharsets.US_ASCII));
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                 control.getOutputStream(), StandardCharsets.US_ASCII))) {
            reply(writer, "220 test FTP ready");
            String command;
            while ((command = reader.readLine()) != null) {
                String verb = command.split(" ", 2)[0];
                if ("USER".equals(verb)) {
                    reply(writer, "331 password required");
                } else if ("PASS".equals(verb)) {
                    reply(writer, "230 logged in");
                } else if ("TYPE".equals(verb)) {
                    reply(writer, "200 binary type set");
                } else if ("EPSV".equals(verb)) {
                    reply(writer, "229 Entering Extended Passive Mode (|||"
                        + dataServer.getLocalPort() + "|)");
                } else if ("PASV".equals(verb)) {
                    int port = dataServer.getLocalPort();
                    reply(writer, "227 Entering Passive Mode (127,0,0,1,"
                        + (port / 256) + "," + (port % 256) + ")");
                } else if ("STOR".equals(verb)) {
                    reply(writer, "150 opening data connection");
                    try (Socket data = dataServer.accept()) {
                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = data.getInputStream().read(buffer)) != -1) {
                            receivedBytes.addAndGet(read);
                        }
                    }
                    payloadReceived.countDown();
                    if (!allowCompletionReply.await(5, TimeUnit.SECONDS)) {
                        throw new java.io.IOException("Timed out waiting to release the FTP completion reply");
                    }
                    // In the regression, owner abort closes the control socket
                    // before this reply can establish a confirmed remote outcome.
                    reply(writer, "226 transfer complete");
                } else if ("QUIT".equals(verb)) {
                    reply(writer, "221 goodbye");
                    return;
                } else {
                    reply(writer, "200 command accepted");
                }
            }
        } catch (Throwable failure) {
            if (allowCompletionReply.getCount() != 0 && !controlServer.isClosed()) {
                serverFailure.compareAndSet(null, failure);
            }
        }
    }

    private static void serveBlockedRetrieve(ServerSocket controlServer, ServerSocket dataServer,
                                             CountDownLatch dataAccepted, CountDownLatch dataClosed,
                                             AtomicReference<Throwable> serverFailure) {
        try (Socket control = controlServer.accept();
             BufferedReader reader = new BufferedReader(new InputStreamReader(
                 control.getInputStream(), StandardCharsets.US_ASCII));
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                 control.getOutputStream(), StandardCharsets.US_ASCII))) {
            reply(writer, "220 test FTP ready");
            String command;
            while ((command = reader.readLine()) != null) {
                String verb = command.split(" ", 2)[0];
                if ("USER".equals(verb)) {
                    reply(writer, "331 password required");
                } else if ("PASS".equals(verb)) {
                    reply(writer, "230 logged in");
                } else if ("TYPE".equals(verb)) {
                    reply(writer, "200 binary type set");
                } else if ("EPSV".equals(verb)) {
                    reply(writer, "229 Entering Extended Passive Mode (|||"
                        + dataServer.getLocalPort() + "|)");
                } else if ("PASV".equals(verb)) {
                    int port = dataServer.getLocalPort();
                    reply(writer, "227 Entering Passive Mode (127,0,0,1,"
                        + (port / 256) + "," + (port % 256) + ")");
                } else if ("RETR".equals(verb)) {
                    reply(writer, "150 opening data connection");
                    try (Socket data = dataServer.accept()) {
                        dataAccepted.countDown();
                        while (data.getInputStream().read() != -1) {
                            // Deliberately keep the data channel open until owner abort closes it.
                        }
                    }
                    dataClosed.countDown();
                } else if ("QUIT".equals(verb)) {
                    reply(writer, "221 goodbye");
                    return;
                } else {
                    reply(writer, "200 command accepted");
                }
            }
        } catch (Throwable failure) {
            if (!controlServer.isClosed()) {
                serverFailure.compareAndSet(null, failure);
            }
        }
    }

    private static void reply(BufferedWriter writer, String line) throws java.io.IOException {
        writer.write(line);
        writer.write("\r\n");
        writer.flush();
    }
}
