package org.webharvest.server.security;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.ee9.servlet.ServletContextHandler;
import org.eclipse.jetty.ee9.servlet.ServletHolder;
import org.testng.annotations.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Integration tests for the production loopback/origin guard on privileged routes. */
public class LoopbackRequestGuardFilterIntegrationTest {

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    @Test
    public void rejectsCrossOriginPostBeforeApiServletAndAllowsSameOriginPost() throws Exception {
        AtomicBoolean servletReached = new AtomicBoolean();
        Server server = createServer(servletReached);
        try {
            server.start();
            int port = ((ServerConnector) server.getConnectors()[0]).getLocalPort();

            assertEquals(request(port, "POST", "http://attacker.example:" + port, false), 403);
            assertFalse(servletReached.get(), "Cross-origin request must not reach the API servlet");

            assertEquals(request(port, "POST", "http://127.0.0.1:" + port, false), 200);
            assertTrue(servletReached.get(), "Same-origin local request should reach the API servlet");
        } finally {
            server.stop();
        }
    }

    @Test
    public void rejectsStateChangingRequestWithoutOriginAndWebSocketUpgradeWithoutOrigin()
            throws Exception {
        AtomicBoolean servletReached = new AtomicBoolean();
        Server server = createServer(servletReached);
        try {
            server.start();
            int port = ((ServerConnector) server.getConnectors()[0]).getLocalPort();

            assertEquals(request(port, "POST", null, false), 403);
            assertEquals(request(port, "GET", null, true), 403);
            assertFalse(servletReached.get(), "Requests without a trusted origin must be rejected");
        } finally {
            server.stop();
        }
    }

    private static Server createServer(AtomicBoolean servletReached) {
        Server server = new Server();
        ServerConnector connector = new ServerConnector(server);
        connector.setHost("127.0.0.1");
        connector.setPort(0);
        server.addConnector(connector);

        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");
        LoopbackRequestGuardFilter.install(context);
        context.addServlet(new ServletHolder(new HttpServlet() {
            @Override
            protected void doPost(HttpServletRequest request, HttpServletResponse response) {
                servletReached.set(true);
                response.setStatus(HttpServletResponse.SC_OK);
            }
        }), "/api/execute");
        server.setHandler(context);
        return server;
    }

    private static int request(int port, String method, String origin, boolean websocketUpgrade)
            throws Exception {
        if (websocketUpgrade) {
            return websocketUpgradeWithoutOrigin(port);
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/execute"));
        if (origin != null) {
            builder.header("Origin", origin);
        }
        if ("POST".equals(method)) {
            builder.POST(HttpRequest.BodyPublishers.noBody());
        } else {
            builder.GET();
        }
        return HTTP_CLIENT.send(builder.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static int websocketUpgradeWithoutOrigin(int port) throws Exception {
        try (Socket socket = new Socket(InetAddress.getByName("127.0.0.1"), port)) {
            socket.setSoTimeout(3000);
            String request = "GET /ws/execution HTTP/1.1\\r\\n"
                    + "Host: 127.0.0.1:" + port + "\\r\\n"
                    + "Connection: Upgrade\\r\\n"
                    + "Upgrade: websocket\\r\\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\\r\\n"
                    + "Sec-WebSocket-Version: 13\\r\\n\\r\\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.US_ASCII));
            String statusLine = reader.readLine();
            if (statusLine == null || !statusLine.startsWith("HTTP/1.1 ")) {
                throw new IllegalStateException("Unexpected WebSocket guard response: " + statusLine);
            }
            return Integer.parseInt(statusLine.split(" ")[1]);
        }
    }
}
