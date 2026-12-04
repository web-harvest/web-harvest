package org.webharvest.plugin.services;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

/**
 * Deterministic loopback tests for the HTTP service redirect contract.
 */
public class HttpServiceRedirectContractTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicInteger finalRequestCount = new AtomicInteger();
    private final AtomicInteger rateLimitRequestCount = new AtomicInteger();
    private final AtomicInteger serviceUnavailableRequestCount = new AtomicInteger();
    private final AtomicReference<String> finalApiKey = new AtomicReference<>();

    @BeforeClass(alwaysRun = true)
    public void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().set("Location", "/final");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/repeated-headers", exchange -> {
            exchange.getResponseHeaders().add("X-Repeat", "first");
            exchange.getResponseHeaders().add("X-Repeat", "second");
            byte[] body = "headers".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.createContext("/not-modified", exchange -> {
            exchange.getResponseHeaders().set("ETag", "etag-v2");
            exchange.sendResponseHeaders(304, -1);
            exchange.close();
        });
        server.createContext("/rate-limit", exchange -> {
            rateLimitRequestCount.incrementAndGet();
            exchange.getResponseHeaders().set("Retry-After", "30");
            byte[] body = "rate limited".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(429, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.createContext("/service-unavailable", exchange -> {
            serviceUnavailableRequestCount.incrementAndGet();
            exchange.getResponseHeaders().set("Retry-After", "0");
            byte[] body = "unavailable".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.createContext("/final", exchange -> {
            finalRequestCount.incrementAndGet();
            finalApiKey.set(exchange.getRequestHeaders().getFirst("X-Api-Key"));
            byte[] body = "redirected".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterClass(alwaysRun = true)
    public void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @BeforeMethod(alwaysRun = true)
    public void resetObservations() {
        finalRequestCount.set(0);
        rateLimitRequestCount.set(0);
        serviceUnavailableRequestCount.set(0);
        finalApiKey.set(null);
    }

    @Test
    public void followsRedirectWhenEnabled() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(true)) {
            HttpResponse response = service.get(baseUrl + "/redirect", Map.of());
            assertEquals(response.getStatusCode(), 200);
            assertEquals(response.getBody(), "redirected");
            assertEquals(finalRequestCount.get(), 1);
        }
    }

    @Test
    public void doesNotFollowRedirectWhenDisabled() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(false)) {
            HttpResponse response = service.get(baseUrl + "/redirect", Map.of());
            assertEquals(response.getStatusCode(), 302);
            assertEquals(finalRequestCount.get(), 0);
        }
    }

    @Test
    public void appliesConfiguredDefaultHeadersToRedirectRequests() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(true, Map.of("X-Api-Key", "contract-test"))) {
            HttpResponse response = service.get(baseUrl + "/redirect", Map.of());
            assertEquals(response.getStatusCode(), 200);
            assertEquals(finalApiKey.get(), "contract-test");
            assertEquals(finalRequestCount.get(), 1);
        }
    }

    @Test
    public void acceptsNullDefaultHeaders() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(true, null)) {
            HttpResponse response = service.get(baseUrl + "/redirect", Map.of());
            assertEquals(response.getStatusCode(), 200);
            assertNull(finalApiKey.get());
            assertEquals(finalRequestCount.get(), 1);
        }
    }

    @Test
    public void preservesRepeatedResponseHeaderValuesWithoutChangingLegacySingleValueAccess() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(false)) {
            HttpResponse response = service.get(baseUrl + "/repeated-headers", Map.of());
            assertEquals(response.getStatusCode(), 200);
            assertEquals(response.getHeaderValues("x-repeat"), List.of("first", "second"));
            assertEquals(response.getHeader("X-Repeat"), "second");
            HttpResponseMetadata metadata = HttpResponseMetadata.from(response);
            assertEquals(metadata.getHeaderValues("X-REPEAT"), List.of("first", "second"));
        }
    }

    @Test
    public void returnsNotModifiedStatusAndValidatorFromLoopbackServer() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(false)) {
            HttpResponse response = service.get(baseUrl + "/not-modified", Map.of());
            assertEquals(response.getStatusCode(), 304);
            assertEquals(response.getBody(), "");
            assertEquals(response.getHeaderValues("etag"), List.of("etag-v2"));
        }
    }

    @Test
    public void returnsRateLimitResponseWithoutRetryingTheRequest() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(false)) {
            HttpResponse response = service.get(baseUrl + "/rate-limit", Map.of());
            assertEquals(response.getStatusCode(), 429);
            assertEquals(response.getBody(), "rate limited");
            assertEquals(response.getHeaderValues("retry-after"), List.of("30"));
            assertEquals(rateLimitRequestCount.get(), 1);
        }
    }

    @Test
    public void returnsServiceUnavailableWithoutRetryingTheRequest() throws Exception {
        try (HttpServiceImpl service = new HttpServiceImpl(false)) {
            HttpResponse response = service.get(baseUrl + "/service-unavailable", Map.of());
            assertEquals(response.getStatusCode(), 503);
            assertEquals(response.getBody(), "unavailable");
            assertEquals(response.getHeaderValues("retry-after"), List.of("0"));
            assertEquals(serviceUnavailableRequestCount.get(), 1);
        }
    }
}
