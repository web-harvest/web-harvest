package org.webharvest.plugin.services;

import static org.testng.Assert.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.testng.annotations.Test;

/** Tests for the immutable workflow-facing HTTP response metadata snapshot. */
public class HttpResponseMetadataTest {

    @Test
    public void legacyHttpResponseImplementationsUseDefaultSingleValueHeaderFallback() {
        HttpResponse response = new LegacyResponse();
        assertEquals(response.getHeaderValues("etag"), List.of("legacy-etag"));

        HttpResponseMetadata metadata = HttpResponseMetadata.from(response);
        assertEquals(metadata.getHeaderValues("ETAG"), List.of("legacy-etag"));
        assertEquals(metadata.getStatusCode(), 200);
    }

    @Test
    public void metadataSnapshotPreservesRepeatedValuesAndProtectsSensitiveHeaderValues() {
        HttpResponse response = new LegacyResponse() {
            @Override
            public List<String> getHeaderValues(final String name) {
                if ("set-cookie".equalsIgnoreCase(name)) {
                    return List.of("session=secret-one", "session=secret-two");
                }
                String value = getHeader(name);
                return value == null ? List.of() : List.of(value);
            }

            @Override
            public Map<String, String> getHeaders() {
                Map<String, String> values = new LinkedHashMap<>();
                values.put("ETag", "v1");
                values.put("Set-Cookie", "session=secret-two");
                return values;
            }
        };

        HttpResponseMetadata metadata = HttpResponseMetadata.from(response);

        assertEquals(metadata.getHeaderValues("etag"), List.of("v1"));
        assertEquals(metadata.getHeaderValues("SET-cookie"),
                List.of("session=secret-one", "session=secret-two"));
        assertFalse(metadata.toString().contains("secret-one"));
        assertFalse(metadata.toString().contains("secret-two"));
        try {
            metadata.getHeaders().put("X-Test", List.of("value"));
            fail("Metadata header map must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }
        try {
            metadata.getHeaderValues("Set-Cookie").add("session=mutated");
            fail("Metadata header value lists must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }
    }

    private static class LegacyResponse implements HttpResponse {
        @Override
        public int getStatusCode() {
            return 200;
        }

        @Override
        public String getBody() {
            return "body";
        }

        @Override
        public byte[] getBodyAsBinary() {
            return new byte[]{1, 2, 3};
        }

        @Override
        public Map<String, String> getHeaders() {
            return Map.of("ETag", "legacy-etag", "Content-Type", "application/json");
        }

        @Override
        public String getHeader(final String name) {
            if (name == null) {
                return null;
            }
            for (Map.Entry<String, String> entry : getHeaders().entrySet()) {
                if (name.equalsIgnoreCase(entry.getKey())) {
                    return entry.getValue();
                }
            }
            return null;
        }

        @Override
        public String getContentType() {
            return "application/json";
        }

        @Override
        public String getCharset() {
            return "UTF-8";
        }
    }
}
