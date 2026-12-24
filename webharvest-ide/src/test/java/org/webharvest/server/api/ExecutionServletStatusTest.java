package org.webharvest.server.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.eclipse.jetty.ee9.websocket.api.WebSocketAdapter;
import org.eclipse.jetty.ee9.websocket.client.ClientUpgradeRequest;
import org.eclipse.jetty.ee9.websocket.client.WebSocketClient;
import org.testng.annotations.Test;
import org.webharvest.server.support.EmbeddedIdeTestServer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Verifies that legacy execution routes report the authoritative ExecutionJob state.
 */
public class ExecutionServletStatusTest {

    private static final EmbeddedIdeTestServer SERVER = EmbeddedIdeTestServer.getInstance();
    private static final String BASE_URL = SERVER.getBaseHttpUrl();
    private static final String WS_BASE_URL = SERVER.getBaseWsUrl();

    @Test(timeOut = 30000)
    public void legacyStatusRouteMatchesExecutionInfoAndReportsTerminalState() throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        WebSocketClient wsClient = new WebSocketClient();
        CountDownLatch completed = new CountDownLatch(1);
        String executionId = null;

        try {
            String configXml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<sleep milliseconds=\"1500\"/><def var=\"done\">yes</def></config>";
            JsonObject requestBody = new JsonObject();
            requestBody.addProperty("configName", "legacy-status-test.xml");
            requestBody.addProperty("configXml", configXml);

            HttpResponse<String> startResponse = httpClient.send(
                HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/api/execute"))
                    .header("Origin", BASE_URL)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                    .build(),
                HttpResponse.BodyHandlers.ofString());

            assertEquals(startResponse.statusCode(), 200);
            executionId = JsonParser.parseString(startResponse.body()).getAsJsonObject()
                .get("executionId").getAsString();
            assertNotNull(executionId);

            JsonObject queuedStatus = getJson(httpClient, "/api/execute/" + executionId + "/status");
            JsonObject queuedInfo = getJson(httpClient, "/api/execution/" + executionId + "/info");
            assertEquals(queuedStatus.get("status").getAsString(), queuedInfo.get("status").getAsString(),
                "The legacy status route must read the same job state as the execution info route");
            assertTrue(queuedStatus.has("progress"));
            assertTrue(queuedStatus.has("message"));

            String wsUrl = WS_BASE_URL + "/ws/execution?id=" + executionId;
            WebSocketAdapter socket = new WebSocketAdapter() {
                @Override
                public void onWebSocketText(String message) {
                    JsonObject update = JsonParser.parseString(message).getAsJsonObject();
                    if (update.has("status") && "COMPLETED".equals(update.get("status").getAsString())) {
                        completed.countDown();
                    }
                }
            };
            wsClient.start();
            ClientUpgradeRequest upgradeRequest = new ClientUpgradeRequest();
            upgradeRequest.setHeader("Origin", BASE_URL);
            wsClient.connect(socket, URI.create(wsUrl), upgradeRequest).get(5, TimeUnit.SECONDS);

            assertTrue(completed.await(7, TimeUnit.SECONDS), "Execution should complete after WebSocket connection");

            JsonObject completedStatus = getJson(httpClient, "/api/execute/" + executionId + "/status");
            assertEquals(completedStatus.get("status").getAsString(), "COMPLETED");

            HttpResponse<String> invalidPause = post(httpClient,
                "/api/execute/" + executionId + "/pause");
            assertEquals(invalidPause.statusCode(), 409,
                "A completed execution cannot be paused");
            assertEquals(JsonParser.parseString(invalidPause.body()).getAsJsonObject()
                .get("status").getAsString(), "COMPLETED");

            HttpResponse<String> invalidResume = post(httpClient,
                "/api/execute/" + executionId + "/resume");
            assertEquals(invalidResume.statusCode(), 409,
                "A completed execution cannot be resumed");
            assertEquals(JsonParser.parseString(invalidResume.body()).getAsJsonObject()
                .get("status").getAsString(), "COMPLETED");
        } finally {
            if (wsClient.isStarted()) {
                wsClient.stop();
            }
        }
    }

    @Test(timeOut = 30000)
    public void legacyControlAliasesReturnActualPostActionState() throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        WebSocketClient wsClient = new WebSocketClient();
        CountDownLatch stopped = new CountDownLatch(1);
        String executionId = null;

        try {
            String configXml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<sleep milliseconds=\"10000\"/></config>";
            JsonObject requestBody = new JsonObject();
            requestBody.addProperty("configName", "legacy-control-test.xml");
            requestBody.addProperty("configXml", configXml);

            HttpResponse<String> startResponse = httpClient.send(
                HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/api/execute"))
                    .header("Origin", BASE_URL)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
            assertEquals(startResponse.statusCode(), 200);
            executionId = JsonParser.parseString(startResponse.body()).getAsJsonObject()
                .get("executionId").getAsString();

            WebSocketAdapter socket = new WebSocketAdapter() {
                @Override
                public void onWebSocketText(String message) {
                    JsonObject update = JsonParser.parseString(message).getAsJsonObject();
                    if (update.has("status")) {
                        String status = update.get("status").getAsString();
                        if ("STOPPED".equals(status)) {
                            stopped.countDown();
                        }
                    }
                }
            };
            wsClient.start();
            ClientUpgradeRequest upgradeRequest = new ClientUpgradeRequest();
            upgradeRequest.setHeader("Origin", BASE_URL);
            wsClient.connect(socket, URI.create(WS_BASE_URL + "/ws/execution?id=" + executionId),
                upgradeRequest).get(5, TimeUnit.SECONDS);

            awaitStatus(httpClient, "/api/execute/" + executionId + "/status", "RUNNING");

            HttpResponse<String> pauseResponse = post(httpClient,
                "/api/execute/" + executionId + "/pause");
            assertEquals(pauseResponse.statusCode(), 200);
            String pauseStatus = JsonParser.parseString(pauseResponse.body()).getAsJsonObject()
                .get("status").getAsString();
            assertTrue("PAUSED".equals(pauseStatus) || "PAUSE_REQUESTED".equals(pauseStatus),
                "Pause alias must return the actual manager state, not a synthetic status");
            JsonObject statusAfterPause = getJson(httpClient, "/api/execute/" + executionId + "/status");
            assertEquals(statusAfterPause.get("status").getAsString(), pauseStatus);

            HttpResponse<String> resumeResponse = post(httpClient,
                "/api/execute/" + executionId + "/resume");
            assertEquals(resumeResponse.statusCode(), 200);
            assertEquals(JsonParser.parseString(resumeResponse.body()).getAsJsonObject()
                .get("status").getAsString(), "RUNNING");

            HttpResponse<String> stopResponse = post(httpClient,
                "/api/execute/" + executionId + "/stop");
            assertEquals(stopResponse.statusCode(), 200);
            assertEquals(JsonParser.parseString(stopResponse.body()).getAsJsonObject()
                .get("status").getAsString(), "STOPPED");
            assertTrue(stopped.await(5, TimeUnit.SECONDS), "Stop alias should publish STOPPED");
            assertEquals(getJson(httpClient, "/api/execute/" + executionId + "/status")
                .get("status").getAsString(), "STOPPED");
        } finally {
            if (executionId != null && stopped.getCount() > 0) {
                post(httpClient, "/api/execute/" + executionId + "/stop");
            }
            if (wsClient.isStarted()) {
                wsClient.stop();
            }
        }
    }

    @Test
    public void unknownExecutionStatusReturnsNotFound() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/api/execute/unknown-execution-id/status"))
                .header("Origin", BASE_URL)
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());

        assertEquals(response.statusCode(), 404);
        assertEquals(JsonParser.parseString(response.body()).getAsJsonObject()
            .get("error").getAsString(), "Execution not found");
    }

    @Test
    public void unknownExecutionControlActionReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(HttpClient.newHttpClient(),
            "/api/execute/unknown-execution-id/pause");

        assertEquals(response.statusCode(), 404);
        assertEquals(JsonParser.parseString(response.body()).getAsJsonObject()
            .get("error").getAsString(), "Execution not found");
    }

    private static JsonObject awaitStatus(HttpClient client, String path, String expectedStatus)
            throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        JsonObject latest;
        do {
            latest = getJson(client, path);
            if (expectedStatus.equals(latest.get("status").getAsString())) {
                return latest;
            }
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);

        throw new AssertionError("Expected execution status " + expectedStatus
            + " but last observed " + latest.get("status").getAsString());
    }

    private static JsonObject getJson(HttpClient client, String path) throws Exception {
        HttpResponse<String> response = client.send(
            HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + path))
                .header("Origin", BASE_URL)
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
        assertEquals(response.statusCode(), 200, "GET " + path + " should succeed");
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static HttpResponse<String> post(HttpClient client, String path) throws Exception {
        return client.send(
            HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + path))
                .header("Origin", BASE_URL)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
    }
}
