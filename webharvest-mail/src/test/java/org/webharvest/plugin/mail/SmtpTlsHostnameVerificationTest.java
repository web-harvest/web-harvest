/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.security.KeyStore;

import static org.testng.Assert.fail;

/**
 * Proves HTTPS endpoint identification rejects a trusted certificate whose name does not match the peer host.
 */
public class SmtpTlsHostnameVerificationTest {

    @Test
    public void trustedCertificateForDifferentHostnameIsRejected() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.IMPLICIT_TLS);
        try {
            SSLContext trustGreenmailOnly = sslContextTrustingTestKeystore();
            try (SSLSocket socket = (SSLSocket) trustGreenmailOnly.getSocketFactory()
                    .createSocket("127.0.0.1", server.getPort())) {
                SSLParameters parameters = socket.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                socket.setSSLParameters(parameters);
                try {
                    socket.startHandshake();
                    fail("Expected hostname verification failure");
                } catch (SSLHandshakeException expected) {
                    // trusted cert, wrong hostname for HTTPS endpoint identification
                }
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // Server may record aborted client handshakes during negative tests.
            }
        }
    }

    private static SSLContext sslContextTrustingTestKeystore() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream keystoreStream =
                SmtpTlsHostnameVerificationTest.class.getResourceAsStream("/greenmail.p12")) {
            if (keystoreStream == null) {
                throw new IllegalStateException("greenmail.p12 missing from test classpath");
            }
            keyStore.load(keystoreStream, "changeit".toCharArray());
        }
        TrustManagerFactory trustManagerFactory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trustManagerFactory.init(keyStore);
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, trustManagerFactory.getTrustManagers(), null);
        return sslContext;
    }
}