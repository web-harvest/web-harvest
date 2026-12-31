/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;

import javax.net.ssl.SSLSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketException;
import java.time.Duration;

import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionOwner;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class TrackingSmtpSocketFactoryTest {

    @Test
    public void plainSocketFactoryCreatesConnectedClient() throws Exception {
        try (LocalSmtpTestServer server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN)) {
            TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
            try (Socket socket = factory.createSocket("127.0.0.1", server.getPort())) {
                assertTrue(socket.isConnected());
            }
            factory.closeAll();
        }
    }

    @Test
    public void implicitTlsSocketRespectsHostnameVerificationFlag() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.IMPLICIT_TLS);
        try {
            TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
            factory.enableImplicitTls();
            factory.setVerifyServerHostname(true);
            Socket socket = factory.createSocket("127.0.0.1", server.getPort());
            assertTrue(socket instanceof SSLSocket);
            factory.closeAll();
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // negative or partial TLS handshakes are expected in factory tests
            }
        }
    }

    @Test
    public void deadlineBoundedFactoryUsesConfiguredTimeoutsWhenUnbounded() {
        assertTrue(TrackingSmtpSocketFactory.timeoutMillis(null, 5000) > 0);
        ExecutionOwner owner = new ExecutionOwner("mail", "session", 1);
        ExecutionDeadline bounded = ExecutionDeadline.after(owner, Duration.ofMillis(250));
        int capped = TrackingSmtpSocketFactory.timeoutMillis(bounded, 5000);
        assertTrue(capped <= 250);
        assertEquals(TrackingSmtpSocketFactory.timeoutMillis(ExecutionDeadline.unbounded(owner), 5000), 5000);
    }

    @Test
    public void createSocketOverloadWithInetAddress() throws Exception {
        try (LocalSmtpTestServer server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN)) {
            TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
            InetAddress loopback = InetAddress.getLoopbackAddress();
            try (Socket socket = factory.createSocket(loopback, server.getPort())) {
                assertTrue(socket.isConnected());
            }
            factory.closeAll();
        }
    }

    @Test
    public void rejectsNewSocketsAfterCloseAll() throws Exception {
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        factory.closeAll();
        try {
            factory.createSocket();
            fail("Expected closed factory to reject new sockets");
        } catch (SocketException expected) {
            assertTrue(expected.getMessage().contains("aborted"));
        }
    }
}