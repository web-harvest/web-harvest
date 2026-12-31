package org.webharvest.server.manager;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.eclipse.jetty.ee9.websocket.api.WebSocketAdapter;
import org.eclipse.jetty.ee9.websocket.client.ClientUpgradeRequest;
import org.eclipse.jetty.ee9.websocket.client.WebSocketClient;
import org.testng.annotations.Test;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.core.SleepPlugin;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.server.support.EmbeddedIdeTestServer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.testng.Assert.*;

/**
 * TDD Test: Pause/Resume Execution Control
 * 
 * <h3>Requirements:</h3>
 * <ul>
 *   <li>POST /api/execution/{id}/pause pauses running execution</li>
 *   <li>POST /api/execution/{id}/resume resumes paused execution</li>
 *   <li>POST /api/execution/{id}/stop stops execution completely</li>
 *   <li>WebSocket sends PAUSED/RESUMED status updates</li>
 *   <li>Execution state preserved during pause (variables, context)</li>
 *   <li>Resume continues from exact point where paused</li>
 * </ul>
 * 
 * @author Robert Bala
 * @since 2.2.0
 */
@Test(singleThreaded = true)
public class PauseResumeTest {
    
    private static final EmbeddedIdeTestServer SERVER = EmbeddedIdeTestServer.getInstance();
    private static final String BASE_URL = SERVER.getBaseHttpUrl();
    private static final String WS_BASE_URL = SERVER.getBaseWsUrl();
    
    /**
     * Test: Pause execution mid-run
     * 
     * <p>Scenario:</p>
     * <ol>
     *   <li>Start execution with slow operations (sleep)</li>
     *   <li>Send pause command after 1 second</li>
     *   <li>Verify PAUSED status received via WebSocket</li>
     *   <li>Execution should stop</li>
     * </ol>
     */
    @Test
    public void testPauseExecution() throws Exception {
        prepareBlockingPlugin();
        String configXml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">" +
                "<def var=\"step1\">Starting</def>" +
                "<pause-test-blocking milliseconds=\"1\"/>" +
                "<def var=\"step2\">Must wait until resume</def>" +
                "</config>";

        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("configName", "pause-test.xml");
        requestBody.addProperty("configXml", configXml);
        HttpClient httpClient = HttpClient.newHttpClient();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/api/execute"))
                .header("Origin", BASE_URL)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(response.statusCode(), 200, "Execution must start successfully");
        String executionId = JsonParser.parseString(response.body()).getAsJsonObject()
                .get("executionId").getAsString();

        WebSocketClient wsClient = new WebSocketClient();
        wsClient.start();
        CountDownLatch pausedLatch = new CountDownLatch(1);
        WebSocketAdapter socket = new WebSocketAdapter() {
            @Override
            public void onWebSocketText(String message) {
                JsonObject json = JsonParser.parseString(message).getAsJsonObject();
                if (json.has("status") && "PAUSED".equals(json.get("status").getAsString())) {
                    pausedLatch.countDown();
                }
            }
        };

        try {
            ClientUpgradeRequest upgradeRequest = new ClientUpgradeRequest();
            upgradeRequest.setHeader("Origin", BASE_URL);
            wsClient.connect(socket, URI.create(WS_BASE_URL + "/ws/execution?id=" + executionId),
                    upgradeRequest).get(5, TimeUnit.SECONDS);

            assertTrue(BlockingPlugin.awaitEntered(10, TimeUnit.SECONDS),
                    "The registered blocking test plugin must be executing before pause is requested");
            HttpResponse<String> pauseResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/pause"))
                            .header("Origin", BASE_URL)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(pauseResponse.statusCode(), 200, "Pause request must be accepted");
            BlockingPlugin.release();
            assertTrue(pausedLatch.await(10, TimeUnit.SECONDS),
                    "Worker must publish PAUSED only after reaching a safe checkpoint");

            HttpResponse<String> infoResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/info"))
                            .header("Origin", BASE_URL)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            JsonObject info = JsonParser.parseString(infoResponse.body()).getAsJsonObject();
            assertEquals(info.get("status").getAsString(), "PAUSED",
                    "Execution state must remain PAUSED until an explicit resume");

            HttpResponse<String> stopResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/stop"))
                            .header("Origin", BASE_URL)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(stopResponse.statusCode(), 200,
                    "The paused worker must be stoppable so the test leaves no suspended execution behind");
        } finally {
            BlockingPlugin.release();
            wsClient.stop();
        }
    }

    /**
     * Test: Resume paused execution
     * 
     * <p>Scenario:</p>
     * <ol>
     *   <li>Start execution</li>
     *   <li>Pause after 0.5 seconds</li>
     *   <li>Wait 2 seconds (verify still paused)</li>
     *   <li>Send resume command</li>
     *   <li>Verify execution continues and completes</li>
     * </ol>
     */
    @Test
    public void testResumeExecution() throws Exception {
        prepareBlockingPlugin();
        String configXml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">" +
                "<def var=\"before\">Before pause</def>" +
                "<pause-test-blocking milliseconds=\"1\"/>" +
                "<def var=\"after\">After resume</def>" +
                "</config>";

        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("configName", "resume-test.xml");
        requestBody.addProperty("configXml", configXml);
        HttpClient httpClient = HttpClient.newHttpClient();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/api/execute"))
                .header("Origin", BASE_URL)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(response.statusCode(), 200, "Execution must start successfully");
        String executionId = JsonParser.parseString(response.body()).getAsJsonObject()
                .get("executionId").getAsString();

        WebSocketClient wsClient = new WebSocketClient();
        wsClient.start();
        List<String> statusUpdates = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<JsonObject> messages = new java.util.concurrent.CopyOnWriteArrayList<>();
        CountDownLatch pausedLatch = new CountDownLatch(1);
        CountDownLatch completedLatch = new CountDownLatch(1);
        WebSocketAdapter socket = new WebSocketAdapter() {
            @Override
            public void onWebSocketText(String message) {
                JsonObject json = JsonParser.parseString(message).getAsJsonObject();
                messages.add(json);
                if (json.has("status")) {
                    String status = json.get("status").getAsString();
                    statusUpdates.add(status);
                    if ("PAUSED".equals(status)) {
                        pausedLatch.countDown();
                    } else if ("COMPLETED".equals(status)) {
                        completedLatch.countDown();
                    }
                }
            }
        };

        try {
            ClientUpgradeRequest upgradeRequest = new ClientUpgradeRequest();
            upgradeRequest.setHeader("Origin", BASE_URL);
            wsClient.connect(socket, URI.create(WS_BASE_URL + "/ws/execution?id=" + executionId),
                    upgradeRequest).get(5, TimeUnit.SECONDS);

            assertTrue(BlockingPlugin.awaitEntered(10, TimeUnit.SECONDS),
                    "The registered blocking test plugin must be executing before pause is requested");
            HttpResponse<String> pauseResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/pause"))
                            .header("Origin", BASE_URL)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(pauseResponse.statusCode(), 200, "Pause request must be accepted");
            BlockingPlugin.release();
            assertTrue(pausedLatch.await(10, TimeUnit.SECONDS),
                    "Worker must acknowledge PAUSED before resume is requested");

            HttpResponse<String> infoResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/info"))
                            .header("Origin", BASE_URL)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            JsonObject info = JsonParser.parseString(infoResponse.body()).getAsJsonObject();
            assertEquals(info.get("status").getAsString(), "PAUSED");

            HttpResponse<String> resumeResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/resume"))
                            .header("Origin", BASE_URL)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(resumeResponse.statusCode(), 200, "Resume request must be accepted");
            assertTrue(completedLatch.await(10, TimeUnit.SECONDS),
                    "Execution must complete after resume");

            int pausedIndex = statusUpdates.indexOf("PAUSED");
            int resumedIndex = statusUpdates.indexOf("RUNNING");
            int completedIndex = statusUpdates.indexOf("COMPLETED");
            assertTrue(pausedIndex >= 0, "PAUSED status must be published");
            assertTrue(resumedIndex > pausedIndex, "RUNNING must follow PAUSED");
            assertTrue(completedIndex > resumedIndex, "COMPLETED must follow RUNNING");

            JsonObject completed = messages.stream()
                    .filter(message -> message.has("status")
                            && "COMPLETED".equals(message.get("status").getAsString()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Completion message must be received"));
            JsonObject results = completed.getAsJsonObject("results");
            assertTrue(results.has("before"), "Variables created before pause must survive resume");
            assertTrue(results.has("after"), "Execution must continue with the same context after resume");
        } finally {
            BlockingPlugin.release();
            wsClient.stop();
        }
    }

    /**
     * Test: Stop execution (cannot resume after stop)
     */
    @Test
    public void testStopExecution() throws Exception {
        prepareBlockingPlugin();
        String configXml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">" +
                "<pause-test-blocking milliseconds=\"1\"/>" +
                "<def var=\"shouldNotExecute\">After stop</def>" +
                "</config>";

        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("configName", "stop-test.xml");
        requestBody.addProperty("configXml", configXml);
        HttpClient httpClient = HttpClient.newHttpClient();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/api/execute"))
                .header("Origin", BASE_URL)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(response.statusCode(), 200, "Execution must start successfully");
        String executionId = JsonParser.parseString(response.body()).getAsJsonObject()
                .get("executionId").getAsString();

        WebSocketClient wsClient = new WebSocketClient();
        wsClient.start();
        try {
            ClientUpgradeRequest upgradeRequest = new ClientUpgradeRequest();
            upgradeRequest.setHeader("Origin", BASE_URL);
            wsClient.connect(new WebSocketAdapter(),
                    URI.create(WS_BASE_URL + "/ws/execution?id=" + executionId),
                    upgradeRequest).get(5, TimeUnit.SECONDS);

            assertTrue(BlockingPlugin.awaitEntered(10, TimeUnit.SECONDS),
                    "The blocking test plugin must be executing before stop is requested");
            HttpResponse<String> stopResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/stop"))
                            .header("Origin", BASE_URL)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(stopResponse.statusCode(), 200, "Stop request must be accepted");

            HttpResponse<String> infoResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/info"))
                            .header("Origin", BASE_URL)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            JsonObject info = JsonParser.parseString(infoResponse.body()).getAsJsonObject();
            assertEquals(info.get("status").getAsString(), "STOPPED");

            HttpResponse<String> resumeResponse = httpClient.send(
                    HttpRequest.newBuilder()
                            .uri(URI.create(BASE_URL + "/api/execution/" + executionId + "/resume"))
                            .header("Origin", BASE_URL)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(resumeResponse.statusCode(), 400,
                    "A stopped execution must not be resumable");
        } finally {
            BlockingPlugin.release();
            wsClient.stop();
        }
    }

    private void prepareBlockingPlugin() {
        BlockingPlugin.prepare();
    }

    /**
     * Test-only plugin that holds an execution thread at a deterministic in-flight boundary.
     */
    @CorePlugin(
            elementName = "pause-test-blocking",
            description = "Pause/resume integration-test blocking plugin",
            version = "2.3.1",
            category = "Test")
    public static final class BlockingPlugin extends SleepPlugin {

        private static volatile CountDownLatch entered = new CountDownLatch(0);
        private static volatile CountDownLatch release = new CountDownLatch(0);

        static void prepare() {
            entered = new CountDownLatch(1);
            release = new CountDownLatch(1);
        }

        static boolean awaitEntered(long timeout, TimeUnit unit) throws InterruptedException {
            return entered.await(timeout, unit);
        }

        static void release() {
            release.countDown();
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
            entered.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) {
                throw new InterruptedException("Timed out waiting for the test to release the blocking plugin");
            }
            return EmptyVariable.INSTANCE;
        }
    }

}

