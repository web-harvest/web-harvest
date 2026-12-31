/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.net.SocketFactory;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import org.webharvest.runtime.session.ExecutionDeadline;

/**
 * Tracks the sockets created for one SMTP send operation.
 *
 * <p>JavaMail's static {@code Transport.send} hides the SMTPTransport instance
 * from the plugin. Its SocketFetcher does, however, accept a SocketFactory
 * instance in the session properties. This factory captures the underlying
 * sockets so the execution owner can close them without reflection or global
 * transport state.</p>
 */
final class TrackingSmtpSocketFactory extends SocketFactory {

    private final Object lock = new Object();
    private final Set<Socket> sockets = new HashSet<>();
    private final ExecutionDeadline deadline;
    private final SSLSocketFactory sslSocketFactory;
    private boolean implicitTls;
    private boolean verifyServerHostname = true;
    private boolean closed;

    TrackingSmtpSocketFactory() {
        this(null, null);
    }

    TrackingSmtpSocketFactory(ExecutionDeadline deadline) {
        this(deadline, null);
    }

    TrackingSmtpSocketFactory(ExecutionDeadline deadline, SSLSocketFactory sslSocketFactory) {
        this.deadline = deadline;
        this.sslSocketFactory = sslSocketFactory == null
                ? (SSLSocketFactory) SSLSocketFactory.getDefault()
                : sslSocketFactory;
    }

    SSLSocketFactory sslSocketFactory() {
        return sslSocketFactory;
    }

    void enableImplicitTls() {
        this.implicitTls = true;
    }

    void setVerifyServerHostname(boolean verifyServerHostname) {
        this.verifyServerHostname = verifyServerHostname;
    }

    static int timeoutMillis(ExecutionDeadline deadline, int configuredMillis) {
        if (deadline == null || !deadline.isBounded()) {
            return configuredMillis;
        }
        long remainingNanos = deadline.remainingNanos();
        if (remainingNanos <= 0L) {
            throw new IllegalStateException("Execution deadline expired before SMTP operation");
        }
        long remainingMillis = remainingNanos / 1_000_000L
            + (remainingNanos % 1_000_000L == 0L ? 0L : 1L);
        return (int) Math.min(configuredMillis, Math.max(1L, remainingMillis));
    }

    private int connectTimeoutMillis() {
        return timeoutMillis(deadline, SmtpSocketResource.CONNECT_TIMEOUT_MILLIS);
    }

    private int readTimeoutMillis() {
        return timeoutMillis(deadline, SmtpSocketResource.READ_TIMEOUT_MILLIS);
    }

    @Override
    public Socket createSocket() throws IOException {
        int readTimeout = readTimeoutMillis();
        Socket socket = register(new Socket());
        try {
            socket.setSoTimeout(readTimeout);
            return socket;
        } catch (IOException | RuntimeException failure) {
            closeAfterFailure(socket, failure);
            throw failure;
        }
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        return createAndConnect(new InetSocketAddress(host, port), null);
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localAddress, int localPort)
            throws IOException {
        InetSocketAddress local = localAddress == null ? null : new InetSocketAddress(localAddress, localPort);
        return createAndConnect(new InetSocketAddress(host, port), local);
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        return createAndConnect(new InetSocketAddress(host, port), null);
    }

    @Override
    public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
            throws IOException {
        InetSocketAddress local = localAddress == null ? null : new InetSocketAddress(localAddress, localPort);
        return createAndConnect(new InetSocketAddress(address, port), local);
    }

    private Socket createAndConnect(InetSocketAddress remoteAddress,
                                   InetSocketAddress localAddress) throws IOException {
        int connectTimeout = connectTimeoutMillis();
        Socket socket = createTransportSocket();
        try {
            if (localAddress != null) {
                socket.bind(localAddress);
            }
            if (socket instanceof SSLSocket sslSocket) {
                sslSocket.connect(remoteAddress, connectTimeout);
            } else {
                socket.connect(remoteAddress, connectTimeout);
            }
            socket.setSoTimeout(readTimeoutMillis());
            configureSslHostnameVerification(socket);
            return socket;
        } catch (IOException | RuntimeException failure) {
            closeAfterFailure(socket, failure);
            throw failure;
        }
    }

    private Socket createTransportSocket() throws IOException {
        if (implicitTls) {
            return register(sslSocketFactory.createSocket());
        }
        return register(new Socket());
    }

    private void configureSslHostnameVerification(Socket socket) {
        if (!(socket instanceof SSLSocket sslSocket)) {
            return;
        }
        SSLParameters parameters = sslSocket.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm(verifyServerHostname ? "HTTPS" : null);
        sslSocket.setSSLParameters(parameters);
    }

    private static void closeAfterFailure(Socket socket, Throwable failure) {
        try {
            socket.close();
        } catch (IOException closeFailure) {
            failure.addSuppressed(closeFailure);
        }
    }

    private Socket register(Socket socket) throws IOException {
        synchronized (lock) {
            if (closed) {
                SocketException aborted = new SocketException("SMTP operation is already aborted");
                try {
                    socket.close();
                } catch (IOException closeFailure) {
                    aborted.addSuppressed(closeFailure);
                }
                throw aborted;
            }
            sockets.add(socket);
            return socket;
        }
    }

    /**
     * Permanently closes this operation's socket admission and all sockets
     * already created. Safe to call from abort and final-close callbacks.
     */
    void closeAll() throws IOException {
        List<Socket> toClose;
        synchronized (lock) {
            closed = true;
            toClose = new ArrayList<>(sockets);
            sockets.clear();
        }

        IOException failure = null;
        for (Socket socket : toClose) {
            try {
                socket.close();
            } catch (IOException closeFailure) {
                if (failure == null) {
                    failure = closeFailure;
                } else if (failure != closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
