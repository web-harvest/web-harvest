package org.webharvest.plugin.ftp;

import org.apache.commons.net.ftp.FTPClient;
import org.webharvest.runtime.session.ExecutionDeadline;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.net.ServerSocketFactory;

/**
 * Creates FTP clients with explicit transport bounds and safe PASV handling.
 *
 * <p>Timeout defaults are intentionally finite: 10 seconds to connect and
 * 30 seconds for control-channel reads and data-channel reads. They bound
 * otherwise unbounded legacy operations; deployments with slower servers
 * may need a later per-plugin configuration surface.</p>
 */
final class FtpClientFactory {

    static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    static final int CONTROL_TIMEOUT_MILLIS = 30_000;
    static final int DATA_TIMEOUT_MILLIS = 30_000;

    private FtpClientFactory() {
    }

    static FTPClient create() {
        return create(null);
    }

    static FTPClient create(ExecutionDeadline deadline) {
        int connectTimeout = timeoutMillis(deadline, CONNECT_TIMEOUT_MILLIS);
        int controlTimeout = timeoutMillis(deadline, CONTROL_TIMEOUT_MILLIS);
        int dataTimeout = timeoutMillis(deadline, DATA_TIMEOUT_MILLIS);
        ManagedFtpClient client = new ManagedFtpClient(deadline);
        client.setIpAddressFromPasvResponse(false);
        client.setConnectTimeout(connectTimeout);
        client.setDefaultTimeout(controlTimeout);
        client.setDataTimeout(Duration.ofMillis(dataTimeout));
        return client;
    }

    private static int timeoutMillis(ExecutionDeadline deadline, int configuredMillis) {
        if (deadline == null || !deadline.isBounded()) {
            return configuredMillis;
        }
        long remainingNanos = deadline.remainingNanos();
        if (remainingNanos <= 0L) {
            throw new IllegalStateException("Execution deadline expired before FTP operation");
        }
        long remainingMillis = Math.max(1L, remainingNanos / 1_000_000L
            + (remainingNanos % 1_000_000L == 0L ? 0L : 1L));
        return (int) Math.min(configuredMillis, Math.min(Integer.MAX_VALUE, remainingMillis));
    }

    /**
     * Commons Net keeps the active data socket local to its blocking transfer
     * method. Closing only the control socket is not sufficient to guarantee
     * that a blocked data read/write is released, so retain every opened data
     * socket until this one-operation client is disconnected. Active-mode
     * accepts are tracked immediately, before the server-side peer can observe
     * the data connection and an owner abort can race the later return path.
     */
    static final class ManagedFtpClient extends FTPClient {

        private final Set<Socket> activeDataSockets = ConcurrentHashMap.newKeySet();
        private final Set<ServerSocket> activeServerSockets = ConcurrentHashMap.newKeySet();
        private final Object dataSocketLock = new Object();
        private final CountDownLatch firstDataSocketTracked = new CountDownLatch(1);
        private boolean disconnecting;
        private final ExecutionDeadline deadline;

        ManagedFtpClient() {
            this(null);
        }

        ManagedFtpClient(ExecutionDeadline deadline) {
            this.deadline = deadline;
            setServerSocketFactory(new TrackingServerSocketFactory());
        }

        void applyDeadlineToConnectedSocket() throws IOException {
            if (deadline != null && deadline.isBounded()) {
                setSoTimeout(timeoutMillis(deadline, CONTROL_TIMEOUT_MILLIS));
            }
        }

        @Override
        protected Socket _openDataConnection_(String command, String argument) throws IOException {
            if (deadline != null && deadline.isBounded()) {
                setDataTimeout(Duration.ofMillis(timeoutMillis(deadline, DATA_TIMEOUT_MILLIS)));
            }
            Socket socket = super._openDataConnection_(command, argument);
            if (socket != null) {
                trackDataSocket(socket);
            }
            return socket;
        }

        int getActiveDataSocketCount() {
            return activeDataSockets.size();
        }

        boolean awaitDataSocketTracked(long timeout, TimeUnit unit) throws InterruptedException {
            return firstDataSocketTracked.await(timeout, unit);
        }

        void trackDataSocket(Socket socket) throws IOException {
            if (socket == null) {
                return;
            }
            synchronized (dataSocketLock) {
                if (!disconnecting) {
                    activeDataSockets.add(socket);
                    firstDataSocketTracked.countDown();
                    return;
                }
            }
            // A data socket returned concurrently with owner abort must not
            // escape the disconnect snapshot and remain live after retirement.
            socket.close();
            throw new IOException("FTP client is already disconnecting");
        }

        @Override
        public void disconnect() throws IOException {
            List<Socket> socketsToClose;
            List<ServerSocket> serversToClose;
            synchronized (dataSocketLock) {
                disconnecting = true;
                socketsToClose = new ArrayList<>(activeDataSockets);
                serversToClose = new ArrayList<>(activeServerSockets);
                activeDataSockets.clear();
                activeServerSockets.clear();
            }

            IOException failure = null;
            for (Socket socket : socketsToClose) {
                failure = closeAndCollect(socket, failure);
            }
            for (ServerSocket server : serversToClose) {
                failure = closeAndCollect(server, failure);
            }

            try {
                super.disconnect();
            } catch (IOException disconnectFailure) {
                if (failure != null && failure != disconnectFailure) {
                    disconnectFailure.addSuppressed(failure);
                }
                throw disconnectFailure;
            }
            if (failure != null) {
                throw failure;
            }
        }

        private ServerSocket trackServerSocket(ServerSocket server) throws IOException {
            if (server == null) {
                return null;
            }
            synchronized (dataSocketLock) {
                if (!disconnecting) {
                    activeServerSockets.add(server);
                    return server;
                }
            }
            server.close();
            throw new IOException("FTP client is already disconnecting");
        }

        private static IOException closeAndCollect(Socket socket, IOException failure) {
            try {
                socket.close();
            } catch (IOException closeFailure) {
                return collectFailure(failure, closeFailure);
            }
            return failure;
        }

        private static IOException closeAndCollect(ServerSocket server, IOException failure) {
            try {
                server.close();
            } catch (IOException closeFailure) {
                return collectFailure(failure, closeFailure);
            }
            return failure;
        }

        private static IOException collectFailure(IOException failure, IOException closeFailure) {
            if (failure == null) {
                return closeFailure;
            }
            if (failure != closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            return failure;
        }

        private final class TrackingServerSocketFactory extends ServerSocketFactory {
            @Override
            public ServerSocket createServerSocket() throws IOException {
                return trackServerSocket(new TrackingServerSocket());
            }

            @Override
            public ServerSocket createServerSocket(int port) throws IOException {
                return trackServerSocket(new TrackingServerSocket(port));
            }

            @Override
            public ServerSocket createServerSocket(int port, int backlog) throws IOException {
                return trackServerSocket(new TrackingServerSocket(port, backlog));
            }

            @Override
            public ServerSocket createServerSocket(int port, int backlog, InetAddress ifAddress)
                    throws IOException {
                return trackServerSocket(new TrackingServerSocket(port, backlog, ifAddress));
            }
        }

        private final class TrackingServerSocket extends ServerSocket {
            TrackingServerSocket() throws IOException {
                super();
            }

            TrackingServerSocket(int port) throws IOException {
                super(port);
            }

            TrackingServerSocket(int port, int backlog) throws IOException {
                super(port, backlog);
            }

            TrackingServerSocket(int port, int backlog, InetAddress bindAddr) throws IOException {
                super(port, backlog, bindAddr);
            }

            @Override
            public Socket accept() throws IOException {
                Socket accepted = super.accept();
                trackDataSocket(accepted);
                return accepted;
            }

            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    activeServerSockets.remove(this);
                }
            }
        }
    }
}
