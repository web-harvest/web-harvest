package org.webharvest.server.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mockito.Mockito;
import org.testng.annotations.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies the product and metadata-schema version contract exposed by the IDE API.
 */
public class PluginMetadataVersionContractTest {

    @Test
    public void versionEndpointSeparatesProductAndSchemaVersions() throws Exception {
        StringWriter body = new StringWriter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = responseWritingTo(body);
        when(request.getRequestURI()).thenReturn("/api/plugins/metadata/version");

        new TestServlet().doGet(request, response);

        JsonObject json = JsonParser.parseString(body.toString()).getAsJsonObject();
        assertEquals(json.get("version").getAsString(), "2.3.1");
        assertEquals(json.get("schemaVersion").getAsString(), "2.3.0");
        verify(response).setStatus(HttpServletResponse.SC_OK);
    }

    @Test
    public void metadataFallbackKeepsProductAndSchemaVersionsDistinct() throws Exception {
        StringWriter body = new StringWriter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = responseWritingTo(body);
        when(request.getRequestURI()).thenReturn("/api/plugins/metadata");
        when(request.getContextPath()).thenReturn("/webharvest");

        new TestServlet().doGet(request, response);

        JsonObject json = JsonParser.parseString(body.toString()).getAsJsonObject();
        assertEquals(json.get("version").getAsString(), "2.3.1");
        assertEquals(json.get("schemaVersion").getAsString(), "2.3.0");
        assertEquals(json.get("count").getAsInt(), 1);
        assertTrue(json.getAsJsonArray("plugins").get(0).getAsJsonObject().has("id"));
        verify(response).setStatus(HttpServletResponse.SC_OK);
    }

    private HttpServletResponse responseWritingTo(StringWriter body) throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(body));
        return response;
    }

    private static final class TestServlet extends PluginMetadataServlet {
        @Override
        String getProductVersion() {
            return "2.3.1";
        }

        @Override
        String getSchemaVersion() {
            return "2.3.0";
        }

        @Override
        List<Map<String, Object>> getPluginMetadataFromCatalog() {
            throw new IllegalStateException("Simulated catalog projection failure");
        }

        @Override
        List<Map<String, Object>> getPluginMetadataFromRegistry() {
            return List.of(Map.of("id", "fallback-plugin"));
        }
    }
}
