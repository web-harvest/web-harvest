/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable workflow-facing snapshot of HTTP response metadata.
 *
 * <p>The response body is deliberately excluded; {@code <http>} continues to
 * return its existing text or binary body variable. Header names are retained
 * as received and can be looked up case-insensitively. Repeated values are
 * preserved in their received order.</p>
 *
 * <p>{@link #toString()} reports only the status and number of header names;
 * it never serializes header values, which may contain credentials or cookies.</p>
 *
 * @since 2.3.1
 */
public final class HttpResponseMetadata {

    private final int statusCode;
    private final Map<String, List<String>> headers;
    private final String contentType;
    private final String charset;

    private HttpResponseMetadata(final int statusCode, final Map<String, List<String>> headers,
            final String contentType, final String charset) {
        this.statusCode = statusCode;
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null) {
                    copy.put(entry.getKey(), entry.getValue() == null
                            ? List.of() : List.copyOf(entry.getValue()));
                }
            }
        }
        this.headers = Collections.unmodifiableMap(copy);
        this.contentType = contentType;
        this.charset = charset;
    }

    /**
     * Creates an immutable metadata snapshot from an HTTP service response.
     *
     * <p>The factory uses {@link HttpResponse#getHeaderValues(String)} where
     * available and falls back to the legacy header map/single-value accessor
     * for older response implementations.</p>
     *
     * @param response HTTP response to snapshot
     * @return immutable response metadata
     * @throws NullPointerException if {@code response} is {@code null}
     */
    public static HttpResponseMetadata from(final HttpResponse response) {
        Objects.requireNonNull(response, "response");
        Map<String, List<String>> values = new LinkedHashMap<>();
        Map<String, String> legacyHeaders = response.getHeaders();
        if (legacyHeaders != null) {
            for (Map.Entry<String, String> entry : legacyHeaders.entrySet()) {
                String name = entry.getKey();
                if (name == null || findKey(values, name) != null) {
                    continue;
                }
                List<String> headerValues = response.getHeaderValues(name);
                if (headerValues == null || headerValues.isEmpty()) {
                    String value = response.getHeader(name);
                    if (value == null) {
                        value = entry.getValue();
                    }
                    headerValues = value == null ? List.of() : List.of(value);
                }
                List<String> safeValues = new ArrayList<>();
                for (String value : headerValues) {
                    if (value != null) {
                        safeValues.add(value);
                    }
                }
                values.put(name, List.copyOf(safeValues));
            }
        }
        return new HttpResponseMetadata(response.getStatusCode(), values,
                response.getContentType(), response.getCharset());
    }

    /**
     * Returns the HTTP status code.
     *
     * @return response status code
     */
    public int getStatusCode() {
        return statusCode;
    }

    /**
     * Returns all response headers and their values.
     *
     * <p>The map and each value list are immutable. Header names retain the
     * casing supplied by the response; use {@link #getHeaderValues(String)}
     * for case-insensitive lookup.</p>
     *
     * @return immutable response header map
     */
    public Map<String, List<String>> getHeaders() {
        return headers;
    }

    /**
     * Returns all values for a header name using case-insensitive matching.
     *
     * @param name header name to find
     * @return immutable values in received order, or an empty list when absent
     */
    public List<String> getHeaderValues(final String name) {
        if (name == null) {
            return List.of();
        }
        String key = findKey(headers, name);
        return key == null ? List.of() : headers.get(key);
    }

    /**
     * Returns the response content type.
     *
     * @return content type, or {@code null} when not supplied
     */
    public String getContentType() {
        return contentType;
    }

    /**
     * Returns the response character set.
     *
     * @return character set, or {@code null} when not supplied by the response
     */
    public String getCharset() {
        return charset;
    }

    /**
     * Returns a safe summary without serializing response header values.
     *
     * @return status and header-name count
     */
    @Override
    public String toString() {
        return "HttpResponseMetadata{statusCode=" + statusCode
                + ", headerCount=" + headers.size() + "}";
    }

    private static String findKey(final Map<String, ?> values, final String name) {
        for (String key : values.keySet()) {
            if (key.equalsIgnoreCase(name)) {
                return key;
            }
        }
        return null;
    }
}
