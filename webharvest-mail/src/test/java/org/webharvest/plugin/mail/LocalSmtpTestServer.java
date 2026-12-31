/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSocket;

/**
 * Minimal loopback SMTP server for deterministic transport/auth tests.
 */
final class LocalSmtpTestServer implements AutoCloseable {

    private static final String KEYSTORE_PASSWORD = "changeit";

    enum Mode {
        PLAIN,
        STARTTLS,
        IMPLICIT_TLS
    }

    private final Mode mode;
    private final String keystoreResource;
    private final String expectedUsername;
    private final String expectedPassword;
    private final boolean advertiseStartTls;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final Thread thread;
    private final ServerSocket serverSocket;

    LocalSmtpTestServer(Mode mode) throws Exception {
        this(mode, null, null, null);
    }

    LocalSmtpTestServer(Mode mode, String expectedUsername, String expectedPassword) throws Exception {
        this(mode, null, expectedUsername, expectedPassword);
    }

    LocalSmtpTestServer(Mode mode, String keystoreResource, String expectedUsername, String expectedPassword)
            throws Exception {
        this.mode = mode;
        this.keystoreResource = keystoreResource == null ? "greenmail.p12" : keystoreResource;
        this.expectedUsername = expectedUsername;
        this.expectedPassword = expectedPassword;
        this.advertiseStartTls = mode == Mode.STARTTLS;

        if (mode == Mode.IMPLICIT_TLS) {
            SSLServerSocketFactory factory = sslContext().getServerSocketFactory();
            SSLServerSocket sslServerSocket = (SSLServerSocket) factory.createServerSocket(
                    0, 1, InetAddress.getLoopbackAddress());
            this.serverSocket = sslServerSocket;
        } else {
            this.serverSocket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        }
        this.thread = new Thread(this::serveLoop, "local-smtp-test-server-" + mode);
        this.thread.start();
    }

    int getPort() {
        return serverSocket.getLocalPort();
    }

    private void serveLoop() {
        while (running.get()) {
            try {
                Socket socket = serverSocket.accept();
                handleClient(socket);
            } catch (IOException acceptFailure) {
                if (running.get()) {
                    failure.compareAndSet(null, acceptFailure);
                }
                return;
            }
        }
    }

    private void handleClient(Socket socket) {
        try {
            serveSession(socket, true, credentials -> expectedUsername == null
                    || (expectedUsername.equals(credentials.username())
                    && expectedPassword.equals(credentials.password())));
        } catch (IOException sessionFailure) {
            failure.compareAndSet(null, sessionFailure);
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Test cleanup only.
            }
        }
    }

    @FunctionalInterface
    private interface AuthValidator {
        boolean accept(AuthCredentials credentials);
    }

    private record AuthCredentials(String username, String password) {
    }

    private void serveSession(Socket socket, boolean sendGreeting, AuthValidator authValidator)
            throws IOException {
        boolean authenticated = expectedUsername == null;
        BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII));
        if (sendGreeting) {
            reply(writer, "220 local-test-smtp ready");
        }
        String command;
        while ((command = readLine(socket)) != null) {
                String upper = command.toUpperCase(Locale.ROOT);
                if (upper.startsWith("EHLO")) {
                    reply(writer, "250-local.test");
                    if (expectedUsername != null) {
                        reply(writer, "250-AUTH LOGIN PLAIN");
                    }
                    if (advertiseStartTls) {
                        reply(writer, "250-STARTTLS");
                    }
                    reply(writer, "250 OK");
                } else if (upper.startsWith("HELO")) {
                    reply(writer, "250 OK");
                } else if (upper.startsWith("STARTTLS")) {
                    reply(writer, "220 Ready to start TLS");
                    writer.flush();
                    SSLSocket sslSocket = upgradeToServerTls(socket);
                    serveSession(sslSocket, false, authValidator);
                    return;
                } else if (upper.startsWith("AUTH PLAIN")) {
                    AuthCredentials credentials = parseAuthPlain(command);
                    authenticated = authValidator.accept(credentials);
                    reply(writer, authenticated ? "235 authenticated" : "535 authentication failed");
                } else if (upper.equals("AUTH LOGIN")) {
                    reply(writer, "334 VXNlcm5hbWU6");
                    String usernameLine = readLine(socket);
                    reply(writer, "334 UGFzc3dvcmQ6");
                    String passwordLine = readLine(socket);
                    AuthCredentials credentials = new AuthCredentials(
                            decodeBase64(usernameLine), decodeBase64(passwordLine));
                    authenticated = authValidator.accept(credentials);
                    reply(writer, authenticated ? "235 authenticated" : "535 authentication failed");
                } else if (upper.startsWith("MAIL") || upper.startsWith("RCPT")) {
                    if (!authenticated) {
                        reply(writer, "530 authentication required");
                        return;
                    }
                    reply(writer, "250 OK");
                } else if (upper.startsWith("DATA")) {
                    if (!authenticated) {
                        reply(writer, "530 authentication required");
                        return;
                    }
                    reply(writer, "354 end with <CRLF>.<CRLF>");
                    String line;
                    while ((line = readLine(socket)) != null && !".".equals(line)) {
                        // consume message
                    }
                    reply(writer, "250 queued");
                } else if (upper.startsWith("QUIT")) {
                    reply(writer, "221 bye");
                    return;
                } else {
                    reply(writer, "250 OK");
                }
        }
    }

    private static String readLine(Socket socket) throws IOException {
        InputStream input = socket.getInputStream();
        StringBuilder line = new StringBuilder();
        int value;
        while ((value = input.read()) != -1) {
            if (value == '\n') {
                break;
            }
            if (value != '\r') {
                line.append((char) value);
            }
        }
        if (value == -1 && line.length() == 0) {
            return null;
        }
        return line.toString();
    }

    private static String decodeBase64(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private static AuthCredentials parseAuthPlain(String command) {
        String payload = command.substring("AUTH PLAIN".length()).trim();
        byte[] decoded = Base64.getDecoder().decode(payload);
        String combined = new String(decoded, StandardCharsets.UTF_8);
        String[] parts = combined.split("\000", 3);
        String username = parts.length > 1 ? parts[1] : "";
        String password = parts.length > 2 ? parts[2] : "";
        return new AuthCredentials(username, password);
    }

    private SSLSocket upgradeToServerTls(Socket plainSocket) throws IOException {
        plainSocket.getOutputStream().flush();
        try {
            SSLSocket sslSocket = (SSLSocket) sslContext().getSocketFactory().createSocket(
                    plainSocket, plainSocket.getInetAddress().getHostAddress(),
                    plainSocket.getPort(), true);
            sslSocket.setUseClientMode(false);
            sslSocket.startHandshake();
            return sslSocket;
        } catch (Exception tlsFailure) {
            throw new IOException("Failed to upgrade SMTP session to TLS", tlsFailure);
        }
    }

    private SSLContext sslContext() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        InputStream keystore = LocalSmtpTestServer.class.getClassLoader().getResourceAsStream(keystoreResource);
        if (keystore == null) {
            throw new IllegalStateException("Missing test keystore " + keystoreResource + " on the classpath");
        }
        try (InputStream keystoreStream = keystore) {
            keyStore.load(keystoreStream, KEYSTORE_PASSWORD.toCharArray());
        }
        KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(
                KeyManagerFactory.getDefaultAlgorithm());
        keyManagerFactory.init(keyStore, KEYSTORE_PASSWORD.toCharArray());
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagerFactory.getKeyManagers(), null, null);
        return context;
    }

    private static void reply(BufferedWriter writer, String line) throws IOException {
        writer.write(line);
        writer.write("\r\n");
        writer.flush();
    }

    Throwable failure() {
        return failure.get();
    }

    @Override
    public void close() throws Exception {
        running.set(false);
        serverSocket.close();
        thread.join(3000);
        Throwable serverFailure = failure.get();
        if (serverFailure != null && !(serverFailure instanceof java.net.SocketException)) {
            throw new Exception("Local SMTP test server failed", serverFailure);
        }
    }
}