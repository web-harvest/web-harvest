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

package org.webharvest.plugin.core;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.VisualPluginMetadata;
import org.webharvest.plugin.InputPort;
import org.webharvest.plugin.OutputPort;
import org.webharvest.plugin.PortType;
import org.webharvest.plugin.KeyboardShortcut;
import org.webharvest.plugin.AccessibilityMetadata;
import org.webharvest.plugin.LinkedServiceMetadata;
import org.webharvest.plugin.ParentChildRelationship;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.services.HttpResponse;
import org.webharvest.plugin.services.HttpResponseMetadata;
import org.webharvest.plugin.services.ExecutionAwareHttpService;
import com.google.inject.Inject;
import org.webharvest.plugin.services.HttpService;
import org.webharvest.plugin.services.HttpServiceException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ScriptingVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.variables.NodeVariable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.scripting.ScriptingLanguage;

/**
 * HTTP/HTTPS request processor — dispatches through {@link HttpService} with nested headers and query parameters.
 *
 * <p>
 * The {@code &lt;http&gt;} element templates {@code url}, {@code method}, and {@code body}, reads child
 * {@code &lt;http-header&gt;} and {@code &lt;http-param&gt;} definitions from {@link PluginConfiguration}
 * (element body text is stored as {@code _textContent}), and returns the response in a {@link NodeVariable}.
 * </p>
 *
 * <h2>Request assembly</h2>
 * <ul>
 *   <li><strong>Headers</strong>: Collected from {@code http-header} children; names are case-insensitive and
 *       duplicate values are joined with {@code ", "}</li>
 *   <li><strong>Query parameters</strong>: Every {@code http-param} child is UTF-8 URL-encoded and appended to the
 *       request URL query string for all HTTP methods (including POST); use the {@code body} attribute for entity bodies</li>
 *   <li><strong>Service-managed runs</strong>: When {@link DynamicScopeContext#getResourceAccess()} is non-null,
 *       {@link ExecutionAwareHttpService} is required; {@code timeout} (default {@code 30000} ms) is capped by
 *       {@link ExecutionDeadline}</li>
 *   <li><strong>Legacy path</strong>: Without resource access, GET and POST use dedicated {@link HttpService} helpers;
 *       other methods use {@link HttpService#request(String, String, String, Map)}</li>
 * </ul>
 *
 * <h2>Response handling</h2>
 * <p>
 * Text responses are returned as {@link NodeVariable} strings. Binary MIME families ({@code image/*},
 * {@code video/*}, {@code application/pdf}, and similar) are returned as {@code byte[]} to avoid corruption (bug #39).
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: GET with query parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;http url="https://example.com/search"&gt;
 *   &lt;http-param name="q"&gt;web harvest&lt;/http-param&gt;
 * &lt;/http&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: POST with JSON body and headers</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;http url="https://api.example.com/users" method="POST" body='{"name":"John"}'&gt;
 *   &lt;http-header name="Content-Type"&gt;application/json&lt;/http-header&gt;
 *   &lt;http-header name="Authorization"&gt;Bearer ${apiToken}&lt;/http-header&gt;
 * &lt;/http&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 3: Capture response metadata</h3>
 * <pre>{@code
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 *   &lt;http url="https://example.com/feed.xml" response-var="feedResponse"/&gt;
 * &lt;/config&gt;
 * }</pre>
 * <p>The HTTP body remains the plugin result. Script expressions can inspect
 * {@code feedResponse.getStatusCode()} and
 * {@code feedResponse.getHeaderValues("ETag")} without changing body handling.</p>
 *
 * <h3>Attributes</h3>
 * <ul>
 *   <li><strong>{@code url}</strong> (required): Target URL; templated with {@link BaseTemplater}</li>
 *   <li><strong>{@code method}</strong> (optional): {@code GET}, {@code POST}, {@code PUT}, {@code PATCH},
 *       {@code DELETE}, {@code HEAD}, {@code OPTIONS}, or {@code TRACE}; default {@code GET}</li>
 *   <li><strong>{@code body}</strong> (optional): Request entity body; templated; default empty</li>
 *   <li><strong>{@code timeout}</strong> (optional): Positive timeout in milliseconds; default {@code 30000}</li>
 *   <li><strong>{@code response-var}</strong> (optional): Literal workflow variable name receiving immutable response
 *       status and header metadata; the normal body result is unchanged</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>Response body as {@link NodeVariable} (text or binary per Content-Type detection).
 * When {@code response-var} is configured, an immutable {@link HttpResponseMetadata}
 * snapshot is also bound to that variable in the current workflow scope; the body
 * remains the primary plugin result.</p>
 *
 * <h3>Failure behavior</h3>
 * <ul>
 *   <li>Missing or blank {@code url}, unsupported method, or invalid {@code timeout} → {@link IllegalStateException}
 *       (the request execution wrapper retains the original cause)</li>
 *   <li>Missing {@link HttpService}, unsupported execution-aware service, expired deadline, or transport errors →
 *       {@link IllegalStateException}</li>
 *   <li>{@link InterruptedException} is rethrown with the interrupt flag set</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;http-header&gt;} — request headers (detail child)</li>
 *   <li>{@code &lt;http-param&gt;} — URL query parameters (detail child)</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @see HttpHeaderPlugin
 * @see HttpParamPlugin
 */
@CorePlugin(
    elementName = "http",
    description = "Performs HTTP requests to retrieve web pages",
    version = "2.2.0",
    category = "Network"
)
@org.webharvest.plugin.annotations.UiField(
    attribute = "url",
    kind = org.webharvest.plugin.annotations.UiFieldKind.URL,
    group = "Request",
    order = 1,
    helperText = "Absolute or template-capable HTTP URL",
    placeholder = "https://example.com",
    localizationKey = "plugin.http.url",
    expressionCapable = true,
    minLength = 1,
    maxLength = 4096
)
@org.webharvest.plugin.annotations.UiField(
    attribute = "method",
    kind = org.webharvest.plugin.annotations.UiFieldKind.SELECT,
    group = "Request",
    order = 2,
    helperText = "HTTP method"
)
@org.webharvest.plugin.annotations.UiField(
    attribute = "body",
    kind = org.webharvest.plugin.annotations.UiFieldKind.TEXTAREA,
    group = "Request",
    order = 3,
    helperText = "Optional request body for methods that send content",
    advanced = true
)
@org.webharvest.plugin.annotations.UiField(
    attribute = "timeout",
    kind = org.webharvest.plugin.annotations.UiFieldKind.NUMBER,
    group = "Request",
    order = 4,
    helperText = "Positive HTTP request timeout in milliseconds; default 30000",
    advanced = true
)
@org.webharvest.plugin.annotations.UiField(
    attribute = "response-var",
    kind = org.webharvest.plugin.annotations.UiFieldKind.TEXT,
    group = "Response",
    order = 1,
    helperText = "Optional workflow variable for immutable HTTP response status and headers",
    advanced = true
)
@org.webharvest.plugin.annotations.ExpressionCapable(attribute = "url", context = "template")
@org.webharvest.plugin.annotations.UiTool(
    value = org.webharvest.plugin.metadata.CatalogUiToolMarkers.HttpInspector.class,
    id = "http-inspector",
    label = "HTTP Inspector",
    description = "Inspect request and response metadata",
    icon = "fa-search",
    placement = "panel"
)
public class HttpPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.HttpPlugin");

    @Inject
    private volatile HttpService httpService;

    /**
     * Supplies a runtime-composed HTTP service only when the host construction adapter
     * has not already injected one.
     *
     * <p>The provider is evaluated lazily so a host-provided service remains authoritative
     * and does not cause an unused default HTTP client to be created.</p>
     *
     * @param serviceProvider provider for the runtime's HTTP service
     */
    public synchronized void setHttpServiceIfAbsent(Supplier<? extends HttpService> serviceProvider) {
        if (httpService == null) {
            httpService = Objects.requireNonNull(serviceProvider, "HTTP service provider cannot be null")
                .get();
            Objects.requireNonNull(httpService, "HTTP service provider returned null");
        }
    }
    
    /**
     * Accepts configuration; no additional HTTP-specific initialization state is required.
     *
     * @param configuration parsed {@code http} element configuration
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) {
        // Plugin initialization logic
    }
    
    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    private static final String TEXT_CONTENT_PROPERTY = "_textContent";
    private static final String CHILD_HTTP_HEADER = "http-header";
    private static final String CHILD_HTTP_PARAM = "http-param";
    private static final List<String> SUPPORTED_METHODS = List.of(
            "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "TRACE");
    private static final List<String> METHODS_USING_GET = List.of("GET", "HEAD");

    /**
     * Resolves templates, assembles headers and query parameters, invokes {@link HttpService}, and maps the response.
     *
     * @param context execution scope (resource access, deadline, charset)
     * @return response body as {@link NodeVariable}; response metadata is additionally
     *         bound when {@code response-var} is configured
     * @throws InterruptedException when the HTTP call or a nested step is interrupted
     * @throws IllegalStateException when {@link HttpService} is missing, the deadline expired, or the request fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("HttpPlugin.doExecute: START - Method entered!");
        LOGGER.debug("HttpPlugin: context = {}", context);
        LOGGER.debug("HttpPlugin: httpService = {}", httpService);
        LOGGER.debug("HttpPlugin: httpService.getClass() = {}", (httpService != null ? httpService.getClass().getName() : "NULL"));
        
        // Check if HttpService is properly injected
        if (httpService == null) {
            throw new IllegalStateException("HttpService is not available from the runtime or host composition.");
        }
        
        try {
            String responseVariableName = getConfiguration().getProperty("response-var");
            if (responseVariableName != null) {
                responseVariableName = responseVariableName.trim();
                if (responseVariableName.isEmpty()) {
                    throw new IllegalArgumentException("HTTP response-var must be a non-blank variable name");
                }
            }

            String urlTemplate = getConfiguration().getProperty("url");
            String methodTemplate = getConfiguration().getProperty("method", "GET");

            if (urlTemplate == null || urlTemplate.trim().isEmpty()) {
                throw new RuntimeException("URL is required");
            }

            // Resolve templates for URL and method
            Variable urlVar = BaseTemplater.evaluateToVariable(urlTemplate, ScriptingLanguage.BEANSHELL, context);
            Variable methodVar = BaseTemplater.evaluateToVariable(methodTemplate, ScriptingLanguage.BEANSHELL, context);

            String url = urlVar != null ? urlVar.toString(context.getCharset()) : urlTemplate;
            String method = methodVar != null ? methodVar.toString(context.getCharset()) : methodTemplate;

            if (method == null) {
                method = "GET";
            }

            String normalizedMethod = method.trim().toUpperCase(Locale.ROOT);
            if (!SUPPORTED_METHODS.contains(normalizedMethod)) {
                throw new IllegalArgumentException("Unsupported HTTP method: " + method);
            }

            Map<String, String> headers = collectHeaders(getConfiguration());
            List<Map.Entry<String, String>> queryParams = collectParameters(getConfiguration());
            String urlWithParams = appendQueryParameters(url, queryParams);

            String bodyTemplate = getConfiguration().getProperty("body", "");
            Variable bodyVar = BaseTemplater.evaluateToVariable(bodyTemplate, ScriptingLanguage.BEANSHELL, context);
            String body = bodyVar != null ? bodyVar.toString(context.getCharset()) : bodyTemplate;

            if (body == null) {
                body = "";
            }

            String timeoutValue = getConfiguration().getProperty("timeout", "30000");
            if (timeoutValue == null || timeoutValue.isBlank()) {
                timeoutValue = "30000";
            }
            long timeoutMillis;
            try {
                timeoutMillis = Long.parseLong(timeoutValue.trim());
            } catch (NumberFormatException invalidTimeout) {
                throw new IllegalArgumentException("HTTP timeout must be a positive integer in milliseconds",
                    invalidTimeout);
            }
            if (timeoutMillis <= 0) {
                throw new IllegalArgumentException("HTTP timeout must be a positive integer in milliseconds");
            }

            // Clear any earlier value only after request inputs have been
            // evaluated, but before dispatch, so transport failure cannot leave
            // stale response metadata visible as the current result.
            if (responseVariableName != null) {
                context.setLocalVar(responseVariableName, EmptyVariable.INSTANCE);
            }

            // Only a service-managed execution can lend the HTTP provider an
            // owner-bound resource capability. Preserve the legacy service API
            // for standalone/legacy contexts that do not have one.
            HttpResponse response;
            if (context.getResourceAccess() != null) {
                if (!(httpService instanceof ExecutionAwareHttpService)) {
                    throw new IllegalStateException(
                        "HTTP provider does not support execution-owned request cancellation");
                }
                Duration requestTimeout = Duration.ofMillis(timeoutMillis);
                ExecutionDeadline deadline = context.getExecutionDeadline();
                if (deadline != null) {
                    requestTimeout = deadline.cap(requestTimeout);
                    if (requestTimeout.isZero()) {
                        throw new IllegalStateException(
                            "Execution deadline expired before HTTP request");
                    }
                }
                response = ((ExecutionAwareHttpService) httpService).request(
                    normalizedMethod,
                    urlWithParams,
                    body,
                    headers,
                    requestTimeout,
                    context.getResourceAccess());
            } else if ("GET".equals(normalizedMethod)) {
                response = httpService.get(urlWithParams, headers);
            } else if ("POST".equals(normalizedMethod)) {
                response = httpService.post(urlWithParams, body, headers);
            } else {
                response = httpService.request(normalizedMethod, urlWithParams, body, headers);
            }

            if (responseVariableName != null) {
                context.setLocalVar(responseVariableName,
                        new ScriptingVariable(HttpResponseMetadata.from(response)));
            }
            return toResponseVariable(response);

        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                throw (InterruptedException) e;
            }
            throw new IllegalStateException("HTTP request failed: " + e.getMessage(), e);
        }
    }

    private Variable toResponseVariable(HttpResponse response) {
        // Bug #39 Fix: Check if response should be treated as binary.
        String contentType = response.getContentType();
        if (isBinaryContentType(contentType)) {
            byte[] binaryData = response.getBodyAsBinary();
            LOGGER.debug("HttpPlugin: Binary response, {} bytes", binaryData.length);
            return new NodeVariable(binaryData);
        }
        String responseBody = response.getBody();
        LOGGER.debug("HttpPlugin: Text response, {} chars", responseBody.length());
        LOGGER.debug("HttpPlugin: First 200 chars = '{}'",
            responseBody.substring(0, Math.min(responseBody.length(), 200)));
        return new NodeVariable(responseBody);
    }

    private Map<String, String> collectHeaders(PluginConfiguration configuration) {
        Map<String, String> headers = new LinkedHashMap<>();

        if (configuration == null || !configuration.hasChildren()) {
            return headers;
        }

        for (PluginConfiguration child : configuration.getChildren()) {
            if (child == null) {
                continue;
            }

            String elementName = child.getElementName();
            if (elementName == null) {
                continue;
            }

            if (CHILD_HTTP_HEADER.equalsIgnoreCase(elementName)) {
                String name = child.getProperty("name");
                if (name == null || name.trim().isEmpty()) {
                    LOGGER.warn("Skipping http-header child with empty name.");
                    continue;
                }

                String value = child.getProperty(TEXT_CONTENT_PROPERTY, "");
                addHeader(headers, name.trim(), value == null ? "" : value);
            }
        }

        return headers;
    }

    private List<Map.Entry<String, String>> collectParameters(PluginConfiguration configuration) {
        List<Map.Entry<String, String>> params = new ArrayList<>();

        if (configuration == null || !configuration.hasChildren()) {
            return params;
        }

        for (PluginConfiguration child : configuration.getChildren()) {
            if (child == null) {
                continue;
            }

            String elementName = child.getElementName();
            if (elementName == null) {
                continue;
            }

            if (CHILD_HTTP_PARAM.equalsIgnoreCase(elementName)) {
                String name = child.getProperty("name");
                if (name == null || name.trim().isEmpty()) {
                    LOGGER.warn("Skipping http-param child with empty name.");
                    continue;
                }

                String value = child.getProperty(TEXT_CONTENT_PROPERTY, "");
                params.add(new AbstractMap.SimpleEntry<>(name.trim(), value == null ? "" : value));
            }
        }

        return params;
    }

    private String appendQueryParameters(String originalUrl, List<Map.Entry<String, String>> params) {
        if (params.isEmpty()) {
            return originalUrl;
        }

        StringBuilder urlBuilder = new StringBuilder(originalUrl);
        char separator = originalUrl.contains("?") ? '&' : '?';

        for (Map.Entry<String, String> param : params) {
            if (param.getKey() == null || param.getKey().isEmpty()) {
                continue;
            }

            urlBuilder.append(separator);
            separator = '&';

            urlBuilder.append(encode(param.getKey()));
            urlBuilder.append('=');
            urlBuilder.append(encode(param.getValue() == null ? "" : param.getValue()));
        }

        return urlBuilder.toString();
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void addHeader(Map<String, String> headers, String name, String value) {
        String existingKey = headers.keySet().stream()
                .filter(k -> k.equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);

        if (existingKey == null) {
            headers.put(name, value);
        } else {
            String current = headers.get(existingKey);
            if (current == null || current.isEmpty()) {
                headers.put(existingKey, value);
            } else if (value != null && !value.isEmpty()) {
                headers.put(existingKey, current + ", " + value);
            }
        }
    }
    
    /**
     * Determines if Content-Type indicates binary content.
     * 
     * <p>Bug #39 Fix: Detects binary MIME types (images, videos, PDFs, etc.)
     * to prevent String conversion corruption.</p>
     * 
     * @param contentType the Content-Type header value
     * @return true if binary content, false if text
     * @since 2.2.0
     */
    private boolean isBinaryContentType(String contentType) {
        if (contentType == null || contentType.isEmpty()) {
            return false;  // Unknown type, default to text
        }
        
        String mimeType = contentType.toLowerCase();
        
        // Remove parameters (e.g., "image/jpeg; charset=utf-8" → "image/jpeg")
        int semicolonIndex = mimeType.indexOf(';');
        if (semicolonIndex > 0) {
            mimeType = mimeType.substring(0, semicolonIndex).trim();
        }
        
        // Bug #39 Fix: Detect binary MIME types
        return mimeType.startsWith("image/")        // All images
            || mimeType.startsWith("video/")        // All videos
            || mimeType.startsWith("audio/")        // All audio
            || mimeType.equals("application/pdf")    // PDFs
            || mimeType.equals("application/zip")    // ZIP archives
            || mimeType.equals("application/gzip")   // GZIP
            || mimeType.equals("application/x-tar")  // TAR
            || mimeType.equals("application/octet-stream")  // Generic binary
            || mimeType.contains("binary");         // Any "binary" hint
    }
    
    /**
     * Ensures {@code url} is present and {@code method} is a supported HTTP verb.
     *
     * @param configuration configuration to validate
     * @throws IllegalArgumentException when {@code url} is missing or {@code method} is unsupported
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) {
        String url = configuration.getProperty("url");
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("URL is required");
        }
        
        String method = configuration.getProperty("method", "GET");
            if (method == null || method.trim().isEmpty()) {
                throw new IllegalArgumentException("HTTP method is required");
            }

            String normalized = method.trim().toUpperCase(Locale.ROOT);
            if (!SUPPORTED_METHODS.contains(normalized)) {
                throw new IllegalArgumentException("Unsupported HTTP method: " + method);
        }
    }
    
    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new HttpPluginMetadata();
    }
    
    
    /**
     * Metadata for HttpPlugin.
     * 
     * <p>Master plugin - allows http-header and http-param as children.</p>
     */
    public static class HttpPluginMetadata implements VisualPluginMetadata {
        
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "http";
        }
        
        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "HTTP Request";
        }
        
        /**
         * Returns a summary of what this processor does at runtime.
         *
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Performs HTTP/HTTPS requests with full support for headers, parameters, authentication, redirects, and binary content. Supports GET and POST methods.";
        }
        
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }
        
        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"http", "web", "request", "core", "network", "api"};
        }
        
        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[]{"HttpService"};
        }
        
        /**
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public org.webharvest.plugin.PluginConfigurationSchema getConfigurationSchema() {
            return new HttpPluginConfigurationSchema();
        }
        
        /**
         * Returns the XML namespace URI for this core element.
         *
         * @return core schema namespace
         */
        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }
        
        /**
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() {
            return "http";
        }
        
        /**
         * Reports whether this processor belongs to the core schema.
         *
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() {
            return true;
        }
        
        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return HttpPlugin.class.getName();
        }
        
        /**
         * Returns the documented author of this processor.
         *
         * @return author name
         */
        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }
        
        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = HttpPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Network";
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-globe";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#3B82F6"; // Blue for HTTP/Network
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "HTTP & Network";
        }
        
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 220;
        }
        
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 120;
        }
        
        /**
         * Returns input port metadata for visual tooling.
         *
         * @return input port descriptors
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("url", "URL to request (from url attribute)", PortType.STRING, true)
            };
        }
        
        /**
         * Returns output port metadata for visual tooling.
         *
         * @return output port descriptors
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "HTTP response (XML, JSON, or binary)", PortType.MIXED)
            };
        }
        
        /**
         * Returns the primary port type for this processor.
         *
         * @return port type
         */
        @Override
        public PortType getPortType() {
            return PortType.MIXED;
        }
        
        /**
         * Returns extended tooltip text for the visual editor.
         *
         * @return tooltip text
         */
        @Override
        public String getTooltip() {
            return "Performs HTTP/HTTPS requests with full support for headers, parameters, authentication, redirects, and binary content. Supports GET and POST methods. Allows http-header and http-param as children.";
        }
        
        /**
         * Returns keyboard shortcuts registered for this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+H", "Add HTTP Request", false)
            };
        }
        
        /**
         * Returns accessibility metadata for screen readers and tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "HTTP Request Plugin",
                "Performs HTTP/HTTPS requests with full support for headers, parameters, authentication, redirects, and binary content.",
                new String[]{"Tab", "Enter", "Escape"}
            );
        }
        
        /**
         * Returns external service links for integration metadata.
         *
         * @return linked service entries (empty when none)
         */
        @Override
        public LinkedServiceMetadata[] getLinkedServices() {
            return new LinkedServiceMetadata[0];
        }
        
        /**
         * Returns parent element requirements for detail plugins.
         *
         * @return parent relationship, or {@code null} when standalone
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Master plugin - no parent required
        }
        
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         *
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"http-header", "http-param"}; // Master plugin - allows these children
        }
    }
    
    /**
     * Configuration schema for HttpPlugin.
     */
    public static class HttpPluginConfigurationSchema implements org.webharvest.plugin.PluginConfigurationSchema {

        private org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition attributeDefinition(
                final String name,
                final org.webharvest.plugin.PluginConfigurationSchema.AttributeType type,
                final boolean required,
                final String defaultValue,
                final String description,
                final String[] allowedValues,
                final Number minValue,
                final Number maxValue,
                final String pattern) {
            return new org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition() {
                @Override
                public String getName() { return name; }

                @Override
                public org.webharvest.plugin.PluginConfigurationSchema.AttributeType getType() { return type; }

                @Override
                public boolean isRequired() { return required; }

                @Override
                public String getDefaultValue() { return defaultValue; }

                @Override
                public String getDescription() { return description; }

                @Override
                public String[] getAllowedValues() {
                    return allowedValues == null ? null : allowedValues.clone();
                }

                @Override
                public Number getMinValue() { return minValue; }

                @Override
                public Number getMaxValue() { return maxValue; }

                @Override
                public String getPattern() { return pattern; }
            };
        }

        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition[]{
                new org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() { return "url"; }
                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public org.webharvest.plugin.PluginConfigurationSchema.AttributeType getType() { return org.webharvest.plugin.PluginConfigurationSchema.AttributeType.URL; }
                    /**
                     * Reports whether the attribute must be present on the element.
                     *
                     * @return {@code true} when required
                     */
                    @Override
                    public boolean isRequired() { return true; }
                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() { return null; }
                    /**
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() { return "The URL to request"; }
                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() { return null; }
                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return min value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() { return null; }
                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return max value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() { return null; }
                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() { return null; }
                },
                new org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() { return "method"; }
                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public org.webharvest.plugin.PluginConfigurationSchema.AttributeType getType() { return org.webharvest.plugin.PluginConfigurationSchema.AttributeType.ENUM; }
                    /**
                     * Reports whether the attribute must be present on the element.
                     *
                     * @return {@code true} when required
                     */
                    @Override
                    public boolean isRequired() { return false; }
                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() { return "GET"; }
                    /**
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() { return "HTTP method (GET, POST, PUT, PATCH, DELETE, HEAD, OPTIONS, TRACE)"; }
                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() { return SUPPORTED_METHODS.toArray(new String[0]); }
                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return min value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() { return null; }
                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return max value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() { return null; }
                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() { return null; }
                },
                new org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() { return "body"; }
                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public org.webharvest.plugin.PluginConfigurationSchema.AttributeType getType() { return org.webharvest.plugin.PluginConfigurationSchema.AttributeType.STRING; }
                    /**
                     * Reports whether the attribute must be present on the element.
                     *
                     * @return {@code true} when required
                     */
                    @Override
                    public boolean isRequired() { return false; }
                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() { return null; }
                    /**
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() { return "Request body for POST requests"; }
                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() { return null; }
                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return min value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() { return null; }
                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return max value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() { return null; }
                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() { return null; }
                },
                attributeDefinition(
                        "timeout",
                        org.webharvest.plugin.PluginConfigurationSchema.AttributeType.LONG,
                        false,
                        "30000",
                        "Positive HTTP request timeout in milliseconds",
                        null,
                        1L,
                        null,
                        null),
                attributeDefinition(
                        "response-var",
                        org.webharvest.plugin.PluginConfigurationSchema.AttributeType.STRING,
                        false,
                        null,
                        "Optional workflow variable receiving immutable response status and headers",
                        null,
                        null,
                        null,
                        null)
            };
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{"url"};
        }
        
        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"method", "body", "timeout", "response-var"};
        }
        
        /**
         * Performs schema-level validation before execution.
         *
         * @param configuration configuration to validate
         * @throws org.webharvest.plugin.exceptions.PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws org.webharvest.plugin.exceptions.PluginValidationException {
            String url = configuration.getProperty("url");
            if (url == null || url.trim().isEmpty()) {
                throw new org.webharvest.plugin.exceptions.PluginValidationException("URL is required");
            }
            
            String method = configuration.getProperty("method", "GET");
            String normalizedMethod = method == null ? "GET" : method.trim().toUpperCase(Locale.ROOT);
            if (!SUPPORTED_METHODS.contains(normalizedMethod)) {
                throw new org.webharvest.plugin.exceptions.PluginValidationException(
                    "Unsupported HTTP method: " + method);
            }

            String timeout = configuration.getProperty("timeout", "30000");
            if (timeout != null && !timeout.isBlank()) {
                try {
                    if (Long.parseLong(timeout.trim()) <= 0) {
                        throw new NumberFormatException("timeout must be positive");
                    }
                } catch (NumberFormatException invalidTimeout) {
                    throw new org.webharvest.plugin.exceptions.PluginValidationException(
                        "HTTP timeout must be a positive integer in milliseconds");
                }
            }

            String responseVariableName = configuration.getProperty("response-var");
            if (responseVariableName != null && responseVariableName.trim().isEmpty()) {
                throw new org.webharvest.plugin.exceptions.PluginValidationException(
                    "HTTP response-var must be a non-blank variable name");
            }
        }
        
        /**
         * Looks up a single attribute definition by name.
         *
         * @param name attribute name
         * @return matching definition, or {@code null} when unknown
         */
        @Override
        public org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
            for (org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition attr : getAttributeDefinitions()) {
                if (attr.getName().equals(name)) {
                    return attr;
                }
            }
            return null;
        }
        
        /**
         * Returns allowed nested child element names from the configuration schema.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"http-header", "http-param"}; // Master plugin - allows these children
        }
        
        /**
         * Returns required nested element names, if any.
         *
         * @return required sub-element names (may be empty)
         */
        @Override
        public String[] getRequiredSubElements() {
            return new String[0];
        }
        
        /**
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() {
            return false;
        }
        
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.1.0-SNAPSHOT";
        }
    }
}
