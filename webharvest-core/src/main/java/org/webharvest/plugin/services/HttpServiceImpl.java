/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.services;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import javax.inject.Inject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.RuntimeResourceManager;

/**
 * Default implementation of {@link HttpService} using Apache HttpClient 5.x.
 *
 * <p>Migrated from HttpClient 4.5.14 to 5.5.1 in October 2025 for:</p>
 * <ul>
 *   <li>Latest security updates</li>
 *   <li>Improved performance</li>
 *   <li>Modern Java support</li>
 * </ul>
 *
 * <h2>Bug #36: Redirect Header Preservation (v2.2.0)</h2>
 * <p>Added support for:</p>
 * <ul>
 *   <li><code>followRedirects</code> - control redirect behavior</li>
 *   <li><code>preserveHeaders</code> - maintain headers across redirects</li>
 * </ul>
 *
 * @author Robert Bala
 * @since 2.2.0
 * @version 2.2.0
 */
public class HttpServiceImpl implements ExecutionAwareHttpService, AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpServiceImpl.class);

    private static final Duration DEFAULT_RESPONSE_TIMEOUT = Duration.ofSeconds(30);
    private static final Timeout DEFAULT_CONNECT_TIMEOUT = Timeout.ofSeconds(30);

    private final CloseableHttpClient httpClient;
    private final boolean followRedirects;
    private final boolean configurePerRequestTimeouts;
    private final Object requestLifecycleMonitor = new Object();
    private int activeRequests;
    private boolean closeRequested;
    private boolean closeInProgress;
    private boolean closed;
    private IOException closeFailure;

    /**
     * Creates the default Guice-managed HTTP service and registers its shared
     * client for runtime retirement.
     *
     * @param runtimeResources runtime-owned resource manager
     */
    @Inject
    public HttpServiceImpl(RuntimeResourceManager runtimeResources) {
        this();
        Objects.requireNonNull(runtimeResources, "Runtime resource manager cannot be null")
            .register("http-client", this);
    }

    /**
     * Creates a new HttpServiceImpl with a default HttpClient.
     *
     * <p>Default behavior:</p>
     * <ul>
     *   <li>Redirects: ENABLED (follows 301/302)</li>
     *   <li>Header preservation: NONE</li>
     * </ul>
     */
    public HttpServiceImpl() {
        this.httpClient = createHttpClientBuilder().build();
        this.followRedirects = true;
        this.configurePerRequestTimeouts = true;
    }

    /**
     * Creates a new HttpServiceImpl with custom HttpClient.
     *
     * @param httpClient the HTTP client to use; its request configuration is preserved
     */
    public HttpServiceImpl(CloseableHttpClient httpClient) {
        this(httpClient, false);
    }

    /** Package-private constructor for exercising request-scoped settings with a controlled client. */
    HttpServiceImpl(CloseableHttpClient httpClient, boolean configurePerRequestTimeouts) {
        this.httpClient = Objects.requireNonNull(httpClient, "HTTP client cannot be null");
        this.followRedirects = true;
        this.configurePerRequestTimeouts = configurePerRequestTimeouts;
    }

    /**
     * Creates HttpServiceImpl with redirect configuration.
     *
     * <p><strong>Bug #36 Fix:</strong> This constructor enables control over
     * redirect behavior and header preservation.</p>
     *
     * @param followRedirects whether to follow HTTP redirects (301/302)
     *
     * @since 2.2.0
     */
    public HttpServiceImpl(boolean followRedirects) {
        this(followRedirects, new HashMap<>());
    }

    /**
     * Creates HttpServiceImpl with redirect and header preservation.
     *
     * <p><strong>Bug #36 Fix:</strong> This constructor solves the problem of
     * headers being lost during redirects (e.g., login → redirect → logout).</p>
     *
     * <h4>Use Cases:</h4>
     * <ul>
     *   <li><strong>Login workflows:</strong> Preserve Cookie, Referer on redirect</li>
     *   <li><strong>API auth:</strong> Preserve X-API-Key, Authorization headers</li>
     *   <li><strong>Custom headers:</strong> Maintain any custom headers across redirects</li>
     * </ul>
     *
     * @param followRedirects whether to follow HTTP redirects
     * @param defaultHeaders headers to add to ALL requests (initial + redirects)
     *
     * @since 2.2.0
     */
    public HttpServiceImpl(boolean followRedirects, Map<String, String> defaultHeaders) {
        LOGGER.debug("Creating HttpServiceImpl: followRedirects={}, defaultHeaders={}",
            followRedirects, defaultHeaders != null ? defaultHeaders.size() : 0);

        HttpClientBuilder builder = createHttpClientBuilder();

        // Configure redirect behavior
        RequestConfig requestConfig = RequestConfig.custom()
            .setRedirectsEnabled(followRedirects)
            .build();
        builder.setDefaultRequestConfig(requestConfig);

        // Add header preservation interceptor if needed
        if (defaultHeaders != null && !defaultHeaders.isEmpty()) {
            HeaderPreservingInterceptor interceptor = new HeaderPreservingInterceptor(defaultHeaders);
            builder.addRequestInterceptorFirst(interceptor);

            LOGGER.info("HTTP client configured with {} default headers for redirect preservation",
                defaultHeaders.size());
        }

        this.httpClient = builder.build();
        this.followRedirects = followRedirects;
        this.configurePerRequestTimeouts = true;
    }

    /**
     * Executes a GET request with the default response timeout.
     *
     * @param url request URL
     * @param headers request headers
     * @return HTTP response, including non-2xx status codes
     * @throws HttpServiceException when the request cannot be executed
     */
    @Override
    public HttpResponse get(final String url, final Map<String, String> headers) throws HttpServiceException {
        return request("GET", url, null, headers, DEFAULT_RESPONSE_TIMEOUT, null);
    }

    /**
     * Executes a POST request with the default response timeout.
     *
     * @param url request URL
     * @param body request entity body
     * @param headers request headers
     * @return HTTP response, including non-2xx status codes
     * @throws HttpServiceException when the request cannot be executed
     */
    @Override
    public HttpResponse post(final String url, final String body, final Map<String, String> headers)
            throws HttpServiceException {
        return request("POST", url, body, headers, DEFAULT_RESPONSE_TIMEOUT, null);
    }

    /**
     * Executes an HTTP request with the default response timeout.
     *
     * @param method HTTP method
     * @param url request URL
     * @param body request entity body, or {@code null} when absent
     * @param headers request headers
     * @return HTTP response, including non-2xx status codes
     * @throws HttpServiceException when the request cannot be executed
     */
    @Override
    public HttpResponse request(final String method, final String url, final String body,
            final Map<String, String> headers) throws HttpServiceException {
        return request(method, url, body, headers, DEFAULT_RESPONSE_TIMEOUT, null);
    }

    /**
     * Executes an HTTP request using an explicit timeout and optional execution-owned resource access.
     *
     * @param method HTTP method
     * @param url request URL
     * @param body request entity body, or {@code null} when absent
     * @param headers request headers
     * @param timeout positive request timeout
     * @param resourceAccess execution-owned cancellation/resource capability, or {@code null}
     * @return HTTP response, including non-2xx status codes
     * @throws HttpServiceException when arguments are invalid or the request cannot be executed
     */
    @Override
    public HttpResponse request(final String method, final String url, final String body,
            final Map<String, String> headers, final Duration timeout,
            final ExecutionResourceAccess resourceAccess) throws HttpServiceException {
        if (method == null || method.isBlank()) {
            throw new HttpServiceException("HTTP method is required");
        }
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new HttpServiceException("HTTP request timeout must be positive");
        }

        final long timeoutMillis;
        try {
            timeoutMillis = timeout.toMillis();
        } catch (ArithmeticException overflow) {
            throw new HttpServiceException("HTTP request timeout is too large", overflow);
        }
        if (timeoutMillis <= 0) {
            throw new HttpServiceException("HTTP request timeout must be at least one millisecond");
        }

        String normalizedMethod = method.trim().toUpperCase(java.util.Locale.ROOT);
        LOGGER.debug("Executing {} request to: {}", normalizedMethod, url);
        HttpUriRequestBase request = new HttpUriRequestBase(normalizedMethod, URI.create(url));
        addHeaders(request, headers);
        if (body != null && !body.isEmpty()
                && !"GET".equals(normalizedMethod) && !"HEAD".equals(normalizedMethod)) {
            request.setEntity(new StringEntity(body));
        }

        if (configurePerRequestTimeouts) {
            request.setConfig(createPerRequestConfig(followRedirects, timeoutMillis));
        }

        beginRequest();
        try {
            if (resourceAccess == null) {
                return executeRequest(request);
            }

            // The operation handle owns only this request. It must never close the
            // runtime-wide pooled client, which may be serving other executions.
            try (ExecutionResourceAccess.OperationResource operation =
                     resourceAccess.registerOperationResource(
                         "http-request-" + UUID.randomUUID(), request::cancel, () -> { });
                 ExecutionResourceAccess.Lease lease = operation.acquire()) {
                return executeRequest(request);
            }
        } finally {
            endRequest();
        }
    }

    /**
     * Builds immutable request-scoped timeouts. RequestConfig's connect timeout is
     * deprecated in HttpClient 5.6.5, but remains the request-level override consumed
     * by the classic execution runtime when it calls the connection manager's connect
     * operation. ConnectionConfig is route/connection scoped and cannot safely carry
     * different owner deadlines for concurrent requests to the same route.
     */
    @SuppressWarnings("deprecation")
    private static RequestConfig createPerRequestConfig(boolean followRedirects, long timeoutMillis) {
        Timeout requestTimeout = Timeout.ofMilliseconds(timeoutMillis);
        Timeout connectTimeout = Timeout.ofMilliseconds(effectiveConnectTimeoutMillis(timeoutMillis));
        return RequestConfig.custom()
            .setRedirectsEnabled(followRedirects)
            .setConnectTimeout(connectTimeout)
            .setResponseTimeout(requestTimeout)
            .setConnectionRequestTimeout(requestTimeout)
            .setHardCancellationEnabled(true)
            .build();
    }

    /** Package-private for lifecycle regression coverage of the configured connect cap. */
    static long effectiveConnectTimeoutMillis(long requestTimeoutMillis) {
        return Math.min(DEFAULT_CONNECT_TIMEOUT.toMilliseconds(), requestTimeoutMillis);
    }

    private static HttpClientBuilder createHttpClientBuilder() {
        // Retry policy belongs to the workflow/host. Apache's default strategy
        // retries 429 and 503 responses (including Retry-After delays), which
        // would otherwise create hidden traffic and violate one-request semantics.
        return HttpClients.custom()
            .disableAutomaticRetries()
            .setConnectionManager(
                PoolingHttpClientConnectionManagerBuilder.create()
                    .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(DEFAULT_CONNECT_TIMEOUT)
                        .build())
                    .build());
    }

    /**
     * Adds headers to the HTTP request.
     *
     * @param request the HTTP request
     * @param headers the headers to add
     */
    private void addHeaders(ClassicHttpRequest request, Map<String, String> headers) {
        if (headers != null && !headers.isEmpty()) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                request.addHeader(entry.getKey(), entry.getValue());
            }
        }
    }

    /** Atomically admits a request before it can register or use the shared client. */
    private void beginRequest() throws HttpServiceException {
        synchronized (requestLifecycleMonitor) {
            if (closeRequested || closed || closeFailure != null) {
                throw new HttpServiceException("HTTP service is closing or closed");
            }
            activeRequests++;
        }
    }

    /** Releases request admission only after its execution-resource lease is released. */
    private void endRequest() {
        synchronized (requestLifecycleMonitor) {
            activeRequests--;
            if (activeRequests == 0) {
                requestLifecycleMonitor.notifyAll();
            }
        }
    }

    /** Package-private lifecycle observation for deterministic concurrency tests. */
    boolean isCloseRequested() {
        synchronized (requestLifecycleMonitor) {
            return closeRequested;
        }
    }

    /**
     * Executes one HTTP request and consumes its response before releasing
     * the shared client admission permit.
     *
     * <p>Response bodies are read as binary data to avoid corrupting images,
     * PDFs and other non-text content.</p>
     *
     * @param request the HTTP request to execute
     * @return the HTTP response
     * @throws HttpServiceException if the request fails
     */
    private HttpResponse executeRequest(ClassicHttpRequest request) throws HttpServiceException {
        Integer responseStatusCode = null;
        try (CloseableHttpResponse response = httpClient.execute(request)) {
            int statusCode = response.getCode();
            responseStatusCode = statusCode;

            // Bug #39 Fix: Get response body as BINARY first
            // This prevents corruption of image/PDF/video data
            byte[] binaryData = new byte[0];
            HttpEntity entity = response.getEntity();
            if (entity != null) {
                binaryData = EntityUtils.toByteArray(entity);
            }

            // Preserve the legacy single-value projection while retaining every
            // received field value for the additive workflow metadata contract.
            Map<String, String> responseHeaders = new HashMap<>();
            Map<String, List<String>> responseHeaderValues = new LinkedHashMap<>();
            for (Header header : response.getHeaders()) {
                String name = header.getName();
                String value = header.getValue();
                responseHeaders.put(name, value);

                String existingName = responseHeaderValues.keySet().stream()
                        .filter(existing -> existing.equalsIgnoreCase(name))
                        .findFirst()
                        .orElse(null);
                if (existingName == null) {
                    existingName = name;
                    responseHeaderValues.put(existingName, new ArrayList<>());
                }
                responseHeaderValues.get(existingName).add(value);
            }

            LOGGER.debug("HTTP request completed with status code: {}, body size: {} bytes",
                statusCode, binaryData.length);

            return new HttpResponseImpl(statusCode, binaryData, responseHeaders, responseHeaderValues);

        } catch (IOException e) {
            LOGGER.error("HTTP request failed: {}", e.getMessage(), e);
            ExternalEffectDisposition disposition = responseStatusCode == null
                ? ExternalEffectDisposition.UNKNOWN : classifyResponseStatus(responseStatusCode);
            throw new HttpServiceException("HTTP request failed: " + e.getMessage(),
                disposition, responseStatusCode, e);
        }
    }

    static ExternalEffectDisposition classifyResponseStatus(int statusCode) {
        if (statusCode == 202) {
            return ExternalEffectDisposition.IN_PROGRESS;
        }
        if (statusCode >= 200 && statusCode < 300) {
            return ExternalEffectDisposition.CONFIRMED;
        }
        if (statusCode >= 400) {
            return ExternalEffectDisposition.FAILED;
        }
        return ExternalEffectDisposition.UNKNOWN;
    }

    /**
     * Closes the underlying HTTP client and releases its connection resources.
     *
     * @throws IOException if the client cannot be closed
     */
    @Override
    public void close() throws IOException {
        synchronized (requestLifecycleMonitor) {
            closeRequested = true;
            while (activeRequests > 0 || closeInProgress) {
                if (closed) {
                    return;
                }
                if (closeFailure != null) {
                    throw closeFailure;
                }
                try {
                    requestLifecycleMonitor.wait();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while waiting for active HTTP requests to finish",
                        interrupted);
                }
            }
            if (closed) {
                return;
            }
            if (closeFailure != null) {
                throw closeFailure;
            }
            closeInProgress = true;
        }

        IOException failure = null;
        try {
            httpClient.close();
        } catch (IOException closeException) {
            failure = closeException;
        } catch (RuntimeException closeException) {
            failure = new IOException("HTTP client close failed", closeException);
        } catch (Error fatalFailure) {
            synchronized (requestLifecycleMonitor) {
                closeInProgress = false;
                requestLifecycleMonitor.notifyAll();
            }
            throw fatalFailure;
        }

        synchronized (requestLifecycleMonitor) {
            closeInProgress = false;
            if (failure == null) {
                closed = true;
            } else {
                closeFailure = failure;
            }
            requestLifecycleMonitor.notifyAll();
        }
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Simple implementation of {@link HttpResponse}.
     *
     * Bug #39 Fix: Stores response as byte[] to support binary content
     * without corruption.
     */
    private static class HttpResponseImpl implements HttpResponse {

        private final int statusCode;
        private final byte[] binaryData;  // Bug #39: Store as binary
        private final Map<String, String> headers;
        private final Map<String, List<String>> headerValues;

        public HttpResponseImpl(int statusCode, byte[] binaryData, Map<String, String> headers,
                Map<String, List<String>> headerValues) {
            this.statusCode = statusCode;
            this.binaryData = binaryData;
            this.headers = headers;
            Map<String, List<String>> copy = new LinkedHashMap<>();
            if (headerValues != null) {
                for (Map.Entry<String, List<String>> entry : headerValues.entrySet()) {
                    copy.put(entry.getKey(), List.copyOf(entry.getValue()));
                }
            }
            this.headerValues = Collections.unmodifiableMap(copy);
        }

        @Override
        public int getStatusCode() {
            return statusCode;
        }

        @Override
        public String getBody() {
            // Convert binary to String (for text content)
            if (binaryData == null || binaryData.length == 0) {
                return "";
            }

            // Use UTF-8 by default for String conversion
            // (HttpPlugin can use charset from Content-Type if needed)
            return new String(binaryData, java.nio.charset.StandardCharsets.UTF_8);
        }

        @Override
        public byte[] getBodyAsBinary() {
            // Bug #39 Fix: Return binary data directly (no String conversion)
            return binaryData != null ? binaryData : new byte[0];
        }

        @Override
        public Map<String, String> getHeaders() {
            return headers;
        }

        @Override
        public String getHeader(String name) {
            if (name == null) {
                return null;
            }
            for (Map.Entry<String, String> header : headers.entrySet()) {
                if (name.equalsIgnoreCase(header.getKey())) {
                    return header.getValue();
                }
            }
            return null;
        }

        @Override
        public List<String> getHeaderValues(final String name) {
            if (name == null) {
                return List.of();
            }
            for (Map.Entry<String, List<String>> header : headerValues.entrySet()) {
                if (name.equalsIgnoreCase(header.getKey())) {
                    return header.getValue();
                }
            }
            return List.of();
        }

        @Override
        public String getContentType() {
            return getHeader("Content-Type");
        }

        @Override
        public String getCharset() {
            String contentType = getContentType();
            if (contentType != null && contentType.contains("charset=")) {
                int index = contentType.indexOf("charset=");
                String charset = contentType.substring(index + 8);
                int semicolonIndex = charset.indexOf(';');
                if (semicolonIndex > 0) {
                    charset = charset.substring(0, semicolonIndex);
                }
                return charset.trim();
            }
            return "UTF-8"; // Default charset
        }
    }
}





