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

    @Test(timeOut = 15000)
    public void legacyStatusRouteMatchesExecutionInfoAndReportsTerminalState() throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        WebSocketClient wsClient = new WebSocketClient();
        CountDownLatch completed = new CountDownLatch(1);
        String executionId = null;

        try {
            String configXml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<sleep millis=\"1500\"/><def var=\"done\">yes</def></config>";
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
            if (executionId != null) {
                wsClient.stop();
            } else if (wsClient.isStarted()) {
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
