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
 * POSSIBILITY OF SUCH SUCH DAMAGE.
 */

package org.webharvest.plugin.core;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.plugin.services.HttpResponse;
import org.webharvest.plugin.services.HttpResponseMetadata;
import org.webharvest.plugin.services.ExecutionAwareHttpService;
import org.webharvest.plugin.services.HttpService;
import org.webharvest.plugin.services.HttpServiceException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.ScriptingVariable;
import org.webharvest.runtime.variables.Variable;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

/**
 * Comprehensive unit tests for {@link HttpPlugin}.
 * 
 * Tests all identified scenarios and edge cases.
 * 
 * @author Robert Bala
 * @since 2.2.0
 */
public class HttpPluginTest {
    
    @Mock
    private DynamicScopeContext context;
    
    @Mock
    private ExecutionAwareHttpService httpService;

    @Mock
    private ExecutionResourceAccess resourceAccess;
    
    @Mock
    private PluginConfiguration configuration;
    
    @Mock
    private HttpResponse httpResponse;
    
    @BeforeMethod
    public void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        
        // Common test data
        when(httpResponse.getBody()).thenReturn("HTTP Response Body");
        when(httpResponse.getStatusCode()).thenReturn(200);
        when(httpResponse.getContentType()).thenReturn("application/json");
        when(httpResponse.getCharset()).thenReturn("UTF-8");
        
        Map<String, String> responseHeaders = new HashMap<>();
        responseHeaders.put("Content-Type", "application/json");
        when(httpResponse.getHeaders()).thenReturn(responseHeaders);
        
        // Default HttpService mock configuration
        when(httpService.get(anyString(), anyMap())).thenReturn(httpResponse);
        when(httpService.post(anyString(), anyString(), anyMap())).thenReturn(httpResponse);

        when(configuration.hasChildren()).thenReturn(false);
        when(configuration.getChildren()).thenReturn(Collections.emptyList());
    }
    
    private HttpPlugin createHttpPluginWithInjection() throws Exception {
        HttpPlugin plugin = new HttpPlugin();
        
        // Manually inject HttpService for testing
        Field httpServiceField = HttpPlugin.class.getDeclaredField("httpService");
        httpServiceField.setAccessible(true);
        httpServiceField.set(plugin, httpService);
        
        return plugin;
    }
    
    @Test
    public void testHttpGetRequest() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "HTTP Response Body");
        // Verify result is NodeVariable with correct content
        
        verify(httpService).get(eq("https://httpbin.org/get"), anyMap());
        verify(context, never()).setLocalVar(anyString(), any(Variable.class));
    }
    
    @Test
    public void serviceManagedExecutionUsesOwnerBoundRequestAndConfiguredTimeout() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(context.getResourceAccess()).thenReturn(resourceAccess);
        when(configuration.getProperty("url")).thenReturn("https://example.com/data");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("timeout", "30000")).thenReturn("750");
        when(httpService.request(anyString(), anyString(), anyString(), anyMap(),
            any(Duration.class), same(resourceAccess))).thenReturn(httpResponse);

        plugin.initialize(configuration);
        Variable result = plugin.execute(context);

        assertNotNull(result);
        verify(httpService).request(
            eq("GET"),
            eq("https://example.com/data"),
            eq(""),
            anyMap(),
            eq(Duration.ofMillis(750)),
            same(resourceAccess));
        verify(httpService, never()).get(anyString(), anyMap());
    }

    @Test
    public void managedExecutionCapsConfiguredTimeoutToRemainingExecutionDeadline() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(context.getResourceAccess()).thenReturn(resourceAccess);
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        when(context.getExecutionDeadline()).thenReturn(
            ExecutionDeadline.after(owner, Duration.ofSeconds(5)));
        when(configuration.getProperty("url")).thenReturn("https://example.com/data");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("timeout", "30000")).thenReturn("30000");
        when(httpService.request(anyString(), anyString(), anyString(), anyMap(),
            any(Duration.class), same(resourceAccess))).thenReturn(httpResponse);

        plugin.initialize(configuration);
        plugin.execute(context);

        ArgumentCaptor<Duration> timeout = ArgumentCaptor.forClass(Duration.class);
        verify(httpService).request(eq("GET"), eq("https://example.com/data"), eq(""),
            anyMap(), timeout.capture(), same(resourceAccess));
        assertTrue(timeout.getValue().compareTo(Duration.ofSeconds(5)) <= 0,
            "Provider timeout must not exceed the execution's remaining budget");
        assertTrue(!timeout.getValue().isZero() && !timeout.getValue().isNegative());
    }

    @Test
    public void unboundedExecutionDeadlinePreservesConfiguredHttpTimeout() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(context.getResourceAccess()).thenReturn(resourceAccess);
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        when(context.getExecutionDeadline()).thenReturn(ExecutionDeadline.unbounded(owner));
        when(configuration.getProperty("url")).thenReturn("https://example.com/data");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("timeout", "30000")).thenReturn("750");
        when(httpService.request(anyString(), anyString(), anyString(), anyMap(),
            any(Duration.class), same(resourceAccess))).thenReturn(httpResponse);

        plugin.initialize(configuration);
        plugin.execute(context);

        verify(httpService).request(eq("GET"), eq("https://example.com/data"), eq(""),
            anyMap(), eq(Duration.ofMillis(750)), same(resourceAccess));
    }

    @Test
    public void managedExecutionRejectsExpiredDeadlineBeforeHttpProviderInvocation() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(context.getResourceAccess()).thenReturn(resourceAccess);
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        when(context.getExecutionDeadline()).thenReturn(
            ExecutionDeadline.after(owner, Duration.ZERO));
        when(configuration.getProperty("url")).thenReturn("https://example.com/data");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");

        plugin.initialize(configuration);
        try {
            plugin.execute(context);
            fail("An expired execution deadline must prevent HTTP dispatch");
        } catch (RuntimeException expected) {
            Throwable failure = expected;
            boolean deadlineFailureFound = false;
            while (failure != null) {
                if (failure.getMessage() != null
                    && failure.getMessage().contains("Execution deadline expired before HTTP request")) {
                    deadlineFailureFound = true;
                    break;
                }
                failure = failure.getCause();
            }
            assertTrue(deadlineFailureFound,
                "The execution failure must retain the expired-deadline cause");
        }
        verifyNoInteractions(httpService);
    }

    @Test
    public void managedExecutionRejectsLegacyHttpProviderWithoutCancellationCapability() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        HttpService legacyProvider = mock(HttpService.class);
        Field httpServiceField = HttpPlugin.class.getDeclaredField("httpService");
        httpServiceField.setAccessible(true);
        httpServiceField.set(plugin, legacyProvider);

        when(context.getResourceAccess()).thenReturn(resourceAccess);
        when(configuration.getProperty("url")).thenReturn("https://example.com/data");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("Managed execution must reject a provider without execution-aware cancellation");
        } catch (RuntimeException expected) {
            assertTrue(expected.getCause().getMessage().contains("does not support execution-owned"));
        }
        verifyNoInteractions(legacyProvider);
    }

    @Test
    public void testHttpPluginPutRequestUsesGenericRequest() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://api.example.com/users/42");
        when(configuration.getProperty("method", "GET")).thenReturn("PUT");
        when(configuration.getProperty("body", "")).thenReturn("{\"name\":\"Alice\"}");
        when(httpService.request(anyString(), anyString(), anyString(), anyMap())).thenReturn(httpResponse);

        plugin.initialize(configuration);
        Variable result = plugin.execute(context);

        assertNotNull(result);
        verify(httpService).request(eq("PUT"), eq("https://api.example.com/users/42"), eq("{\"name\":\"Alice\"}"), anyMap());
    }

    @Test
    public void testHttpPluginAppendsQueryParametersToUrl() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();

        PluginConfiguration param = mock(PluginConfiguration.class);
        when(param.getElementName()).thenReturn("http-param");
        when(param.getProperty("name")).thenReturn("q");
        when(param.getProperty("_textContent", "")).thenReturn("web harvest");

        when(configuration.hasChildren()).thenReturn(true);
        when(configuration.getChildren()).thenReturn(List.of(param));
        when(configuration.getProperty("url")).thenReturn("https://example.com/search");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");

        plugin.initialize(configuration);
        plugin.execute(context);

        verify(httpService).get(eq("https://example.com/search?q=web+harvest"), anyMap());

        when(configuration.hasChildren()).thenReturn(false);
        when(configuration.getChildren()).thenReturn(Collections.emptyList());
    }

    @Test
    public void testHttpPluginCollectsHeadersFromChildren() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();

        PluginConfiguration header = mock(PluginConfiguration.class);
        when(header.getElementName()).thenReturn("http-header");
        when(header.getProperty("name")).thenReturn("Authorization");
        when(header.getProperty("_textContent", "")).thenReturn("Bearer token");

        when(configuration.hasChildren()).thenReturn(true);
        when(configuration.getChildren()).thenReturn(List.of(header));
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");

        plugin.initialize(configuration);
        plugin.execute(context);

        ArgumentCaptor<Map<String, String>> headerCaptor = ArgumentCaptor.forClass(Map.class);
        verify(httpService).get(eq("https://httpbin.org/get"), headerCaptor.capture());

        Map<String, String> capturedHeaders = headerCaptor.getValue();
        assertTrue(capturedHeaders.containsKey("Authorization"));
        assertEquals(capturedHeaders.get("Authorization"), "Bearer token");

        when(configuration.hasChildren()).thenReturn(false);
        when(configuration.getChildren()).thenReturn(Collections.emptyList());
    }

    @Test
    public void testHttpPostRequest() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/post");
        when(configuration.getProperty("method", "GET")).thenReturn("POST");
        when(configuration.getProperty("body", "")).thenReturn("test body");
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "HTTP Response Body");
        
        verify(httpService).post(eq("https://httpbin.org/post"), eq("test body"), anyMap());
    }
    
    @Test
    public void testHttpWithCustomHeaders() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        
        Map<String, String> customHeaders = new HashMap<>();
        customHeaders.put("User-Agent", "Web-Harvest-Plugin");
        customHeaders.put("Accept", "application/json");
        
        // Mock configuration to return headers (simulating XML attributes)
        // Note: HttpPlugin doesn't currently support custom headers from config
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "HTTP Response Body");
        
        verify(httpService).get(eq("https://httpbin.org/get"), anyMap());
    }
    
    @Test
    public void testHttpWithEmptyResponse() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(httpResponse.getBody()).thenReturn("");
        when(httpService.get(anyString(), anyMap())).thenReturn(httpResponse);
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "");
        assertTrue(result instanceof NodeVariable);
    }
    
    @Test(expectedExceptions = RuntimeException.class)
    public void testHttpPluginThrowsExceptionWhenUrlIsMissing() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn(null);
        
        plugin.initialize(configuration);
        
        // When/Then
        plugin.execute(context);
    }
    
    @Test(expectedExceptions = RuntimeException.class)
    public void testHttpPluginThrowsExceptionWhenUrlIsEmpty() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("   ");
        
        plugin.initialize(configuration);
        
        // When/Then
        plugin.execute(context);
    }
    
    @Test(expectedExceptions = RuntimeException.class)
    public void testHttpPluginHandlesHttpServiceException() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(httpService.get(anyString(), anyMap())).thenThrow(
            new HttpServiceException("Connection failed", new RuntimeException()));
        
        plugin.initialize(configuration);
        
        // When/Then
        plugin.execute(context);
    }
    
    @Test(expectedExceptions = RuntimeException.class)
    public void testHttpPluginThrowsExceptionWhenHttpServiceNotInjected() throws Exception {
        // Given
        HttpPlugin plugin = new HttpPlugin(); // No HttpService injection
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        
        plugin.initialize(configuration);
        
        // When/Then - This should throw explicit RuntimeException
        try {
            plugin.execute(context);
            fail("Expected RuntimeException when HttpService is not injected");
        } catch (RuntimeException e) {
            assertTrue(e.getMessage().contains("HttpService is not available from the runtime or host composition."));
            throw e; // Re-throw for expected exception test
        }
    }
    
    @Test
    public void testHttpPluginDefaultMethodIsGet() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET"); // Explicit GET
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "HTTP Response Body");
        
        // Verify GET method is used (no calls to post())
        verify(httpService).get(anyString(), anyMap());
        verify(httpService, never()).post(anyString(), anyString(), anyMap());
    }
    
    @Test
    public void testHttpPluginPostWithEmptyBody() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/post");
        when(configuration.getProperty("method", "GET")).thenReturn("POST");
        when(configuration.getProperty("body", "")).thenReturn(""); // Empty body
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "HTTP Response Body");
        
        verify(httpService).post("https://httpbin.org/post", "", new HashMap<>());
    }
    
    @Test
    public void testHttpPluginPostWithNullBody() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/post");
        when(configuration.getProperty("method", "GET")).thenReturn("POST");
        when(configuration.getProperty("body", "")).thenReturn(null); // Null body
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString(), "HTTP Response Body");
        
        verify(httpService).post(eq("https://httpbin.org/post"), anyString(), anyMap());
    }
    
    @Test
    public void testHttpPluginLargeResponse() throws Exception {
        // Given
        HttpPlugin plugin = createHttpPluginWithInjection();
        StringBuilder largeResponse = new StringBuilder();
        for (int i = 0; i < 1000; i++) {
            largeResponse.append("Line ").append(i).append("\n");
        }
        
        when(httpResponse.getBody()).thenReturn(largeResponse.toString());
        when(httpService.get(anyString(), anyMap())).thenReturn(httpResponse);
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        
        plugin.initialize(configuration);
        
        // When
        Variable result = plugin.execute(context);
        
        // Then
        assertNotNull(result);
        assertEquals(result.toString().length(), largeResponse.length());
        assertTrue(result.toString().startsWith("Line 0"));
        assertTrue(result.toString().contains("Line 999"));
    }
    
    @Test
    public void testHttpPluginResponseWithStatusCodes() throws Exception {
        // Test 200 OK
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(httpResponse.getStatusCode()).thenReturn(200);
        when(httpService.get(anyString(), anyMap())).thenReturn(httpResponse);
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        
        plugin.initialize(configuration);
        Variable result = plugin.execute(context);
        assertNotNull(result);
        
        // Test 404 Not Found
        reset(httpService, httpResponse);
        when(configuration.getProperty("url")).thenReturn("https://httpbin.org/get");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        HttpServiceException notFoundException = new HttpServiceException("404 Not Found", new RuntimeException());
        when(httpService.get(anyString(), anyMap())).thenThrow(notFoundException);
        
        try {
            plugin.execute(context);
            fail("Expected HttpServiceException for 404");
        } catch (RuntimeException e) {
            assertTrue(e.getMessage().contains("HTTP request failed"));
        }
    }
    @Test
    public void responseVariableReceivesImmutableMetadataAndBodyResultRemainsUnchanged() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://example.com/feed");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("response-var")).thenReturn("httpMetadata");

        Map<String, String> responseHeaders = new HashMap<>();
        responseHeaders.put("Content-Type", "application/json");
        responseHeaders.put("ETag", "etag-v1");
        when(httpResponse.getHeaders()).thenReturn(responseHeaders);
        when(httpResponse.getHeaderValues("ETag")).thenReturn(List.of("etag-v1", "etag-v2"));

        plugin.initialize(configuration);
        Variable result = plugin.execute(context);

        assertEquals(result.toString(), "HTTP Response Body");
        ArgumentCaptor<Variable> captured = ArgumentCaptor.forClass(Variable.class);
        verify(context, times(2)).setLocalVar(eq("httpMetadata"), captured.capture());
        assertSame(captured.getAllValues().get(0), EmptyVariable.INSTANCE);
        assertTrue(captured.getAllValues().get(1) instanceof ScriptingVariable);
        Object wrapped = captured.getAllValues().get(1).getWrappedObject();
        assertTrue(wrapped instanceof HttpResponseMetadata);
        HttpResponseMetadata metadata = (HttpResponseMetadata) wrapped;
        assertEquals(metadata.getStatusCode(), 200);
        assertEquals(metadata.getHeaderValues("etag"), List.of("etag-v1", "etag-v2"));
        assertEquals(metadata.getContentType(), "application/json");
        assertFalse(metadata.toString().contains("etag-v1"));
        verify(httpService).get(eq("https://example.com/feed"), anyMap());
    }

    @Test
    public void failedRequestLeavesConfiguredResponseVariableEmpty() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://example.com/feed");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("response-var")).thenReturn("httpMetadata");
        when(httpService.get(anyString(), anyMap()))
                .thenThrow(new HttpServiceException("connection failed", new RuntimeException("offline")));

        plugin.initialize(configuration);
        try {
            plugin.execute(context);
            fail("Expected the HTTP transport failure to propagate");
        } catch (RuntimeException expected) {
            assertTrue(containsCauseMessage(expected, "HTTP request failed"));
        }

        verify(context).setLocalVar("httpMetadata", EmptyVariable.INSTANCE);
        verify(context, times(1)).setLocalVar(eq("httpMetadata"), any(Variable.class));
    }

    @Test
    public void blankResponseVariableIsRejectedBeforeHttpDispatch() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("response-var")).thenReturn("   ");
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("Expected a blank response-var to be rejected");
        } catch (RuntimeException expected) {
            assertTrue(containsCauseMessage(expected, "non-blank variable name"));
        }
        verifyNoInteractions(httpService);
        verify(context, never()).setLocalVar(anyString(), any(Variable.class));
    }

    @Test
    public void httpConfigurationSchemaAdvertisesResponseVariableAndAllSupportedMethods() throws Exception {
        HttpPlugin.HttpPluginConfigurationSchema schema = new HttpPlugin.HttpPluginConfigurationSchema();
        PluginConfigurationSchema.AttributeDefinition responseVar = schema.getAttribute("response-var");
        PluginConfigurationSchema.AttributeDefinition timeout = schema.getAttribute("timeout");

        assertNotNull(responseVar);
        assertEquals(responseVar.getType(), PluginConfigurationSchema.AttributeType.STRING);
        assertFalse(responseVar.isRequired());
        assertNotNull(timeout);
        assertEquals(timeout.getType(), PluginConfigurationSchema.AttributeType.LONG);
        assertEquals(timeout.getMinValue().longValue(), 1L);
        assertTrue(List.of(schema.getOptionalAttributes()).containsAll(
                List.of("method", "body", "timeout", "response-var")));

        when(configuration.getProperty("url")).thenReturn("https://example.com/feed");
        when(configuration.getProperty("method", "GET")).thenReturn("PATCH");
        when(configuration.getProperty("timeout", "30000")).thenReturn("1200");
        when(configuration.getProperty("response-var")).thenReturn("httpMetadata");
        schema.validate(configuration);

        when(configuration.getProperty("method", "GET")).thenReturn("BREW");
        try {
            schema.validate(configuration);
            fail("Unsupported HTTP methods must be rejected by the schema");
        } catch (PluginValidationException expected) {
            assertTrue(expected.getMessage().contains("Unsupported HTTP method"));
        }
    }


    @Test
    public void notModifiedResponseExposesStatusAndValidatorWhileReturningEmptyBody() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://example.com/feed");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("response-var")).thenReturn("httpMetadata");
        when(httpResponse.getStatusCode()).thenReturn(304);
        when(httpResponse.getBody()).thenReturn("");
        when(httpResponse.getContentType()).thenReturn(null);
        when(httpResponse.getHeaders()).thenReturn(Map.of("ETag", "etag-v2"));
        when(httpResponse.getHeaderValues("ETag")).thenReturn(List.of("etag-v2"));

        plugin.initialize(configuration);
        Variable result = plugin.execute(context);

        assertTrue(result.isEmpty());
        ArgumentCaptor<Variable> captured = ArgumentCaptor.forClass(Variable.class);
        verify(context, times(2)).setLocalVar(eq("httpMetadata"), captured.capture());
        HttpResponseMetadata metadata = (HttpResponseMetadata)
                captured.getAllValues().get(1).getWrappedObject();
        assertEquals(metadata.getStatusCode(), 304);
        assertEquals(metadata.getHeaderValues("etag"), List.of("etag-v2"));
        verify(httpService, times(1)).get(anyString(), anyMap());
    }

    @Test
    public void rateLimitResponseExposesRawRetryAfterWithoutAutomaticRetry() throws Exception {
        HttpPlugin plugin = createHttpPluginWithInjection();
        when(configuration.getProperty("url")).thenReturn("https://example.com/feed");
        when(configuration.getProperty("method", "GET")).thenReturn("GET");
        when(configuration.getProperty("response-var")).thenReturn("httpMetadata");
        when(httpResponse.getStatusCode()).thenReturn(429);
        when(httpResponse.getBody()).thenReturn("rate limited");
        when(httpResponse.getHeaders()).thenReturn(Map.of("Retry-After", "30"));
        when(httpResponse.getHeaderValues("Retry-After")).thenReturn(List.of("30"));

        plugin.initialize(configuration);
        Variable result = plugin.execute(context);

        assertEquals(result.toString(), "rate limited");
        ArgumentCaptor<Variable> captured = ArgumentCaptor.forClass(Variable.class);
        verify(context, times(2)).setLocalVar(eq("httpMetadata"), captured.capture());
        HttpResponseMetadata metadata = (HttpResponseMetadata)
                captured.getAllValues().get(1).getWrappedObject();
        assertEquals(metadata.getStatusCode(), 429);
        assertEquals(metadata.getHeaderValues("retry-after"), List.of("30"));
        verify(httpService, times(1)).get(anyString(), anyMap());
    }

    private static boolean containsCauseMessage(final Throwable failure, final String fragment) {
        Throwable current = failure;
        while (current != null) {
            if (current.getMessage() != null && current.getMessage().contains(fragment)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}