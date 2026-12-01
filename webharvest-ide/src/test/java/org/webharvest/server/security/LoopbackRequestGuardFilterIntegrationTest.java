package org.webharvest.server.security;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.ee9.servlet.ServletContextHandler;
import org.eclipse.jetty.ee9.servlet.ServletHolder;
import org.testng.annotations.Test;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Integration tests for the production loopback/origin guard on privileged routes. */
public class LoopbackRequestGuardFilterIntegrationTest {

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
        HttpURLConnection connection = (HttpURLConnection) new URL(
                "http://127.0.0.1:" + port + (websocketUpgrade ? "/ws/execution" : "/api/execute"))
                .openConnection();
        try {
            connection.setRequestMethod(method);
            if (origin != null) {
                connection.setRequestProperty("Origin", origin);
            }
            if (websocketUpgrade) {
                connection.setRequestProperty("Upgrade", "websocket");
            }
            if ("POST".equals(method)) {
                connection.setDoOutput(true);
                connection.getOutputStream().close();
            }
            int status = connection.getResponseCode();
            InputStream response = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (response != null) {
                response.close();
            }
            return status;
        } finally {
            connection.disconnect();
        }
    }
}
