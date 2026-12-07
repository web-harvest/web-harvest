/*
 * Copyright (c) 2006-2026 the original author or authors.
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

package org.webharvest.runtime.composition;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNotSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.testng.annotations.Test;
import org.webharvest.definition.BufferConfigSource;
import org.webharvest.definition.Config;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.HttpPlugin;
import org.webharvest.plugin.services.HttpResponseMetadata;
import org.webharvest.plugin.services.HttpService;
import org.webharvest.plugin.services.HttpServiceException;
import org.webharvest.plugin.services.HttpServiceImpl;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.resource.RuntimeResourceManager;

/**
 * End-to-end tests for the plain-Java HTTP service composition owned by {@link CoreRuntime}.
 */
public class PlainJavaHttpPluginCompositionTest {

    /**
     * Executes a root and nested HTTP plugin through one runtime and proves that
     * independent runtimes retire their HTTP clients without cross-runtime effects.
     *
     * @throws Exception if XML parsing, loopback HTTP execution or runtime retirement fails
     */
    @Test
    public void executesRootAndNestedHttpPluginsWithIndependentRuntimeServices() throws Exception {
        HttpServer server = startLoopbackServer();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        AtomicInteger httpPluginConstructions = new AtomicInteger();
        PluginConstructionPort hostPort = pluginClass -> {
            Plugin plugin = new ReflectivePluginConstructionPort().create(pluginClass);
            if (plugin instanceof HttpPlugin) {
                httpPluginConstructions.incrementAndGet();
            }
            return plugin;
        };

        CoreRuntime first = CoreRuntime.builder()
            .runtimeId("http-runtime-first")
            .constructionPort(hostPort)
            .build();
        CoreRuntime second = CoreRuntime.builder()
            .runtimeId("http-runtime-second")
            .build();

        try {
            assertEquals(first.getResourceManager().getRegisteredCount(), 0,
                "The HTTP service is created only when an HTTP plugin is constructed");

            ScraperContext rootContext = executeXml(first,
                "<http xmlns=\"http://org.webharvest/schema/2.1/core\""
                    + " url=\"" + baseUrl + "/root\" response-var=\"rootResponse\"/>");
            assertNotNull(rootContext.getVar("rootResponse"));
            HttpResponseMetadata rootMetadata = (HttpResponseMetadata)
                rootContext.getVar("rootResponse").getWrappedObject();
            assertEquals(rootMetadata.getStatusCode(), 200);
            assertEquals(first.getResourceManager().getRegisteredCount(), 1,
                "Root plugin construction must register exactly one runtime HTTP service");

            ScraperContext nestedContext = executeXml(first,
                "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                    + "<def var=\"nestedBody\"><http url=\"" + baseUrl + "/nested\"/></def>"
                    + "</config>");
            assertEquals(nestedContext.getVar("nestedBody").toString(), "loopback:/nested");
            assertEquals(httpPluginConstructions.get(), 2,
                "Root and nested plugins must use the same decorated construction path");
            assertEquals(first.getResourceManager().getRegisteredCount(), 1,
                "Nested construction must reuse the runtime's single HTTP service");

            HttpService firstService = first.getBuiltInServices().getHttpService();
            HttpService secondService = second.getBuiltInServices().getHttpService();
            assertNotSame(firstService, secondService,
                "Each CoreRuntime must own an independent default HTTP service");
            assertEquals(second.getResourceManager().getRegisteredCount(), 1);

            first.close();
            first.close();
            assertEquals(first.getResourceManager().getRegisteredCount(), 0,
                "Runtime retirement must remove its HTTP resource exactly once");
            assertHttpServiceClosed(firstService, baseUrl + "/closed");

            assertEquals(secondService.get(baseUrl + "/still-open", Collections.emptyMap()).getBody(),
                "loopback:/still-open",
                "Closing one runtime must not close another runtime's HTTP client");
            assertTrue(second.isOpen());
        } finally {
            first.close();
            second.close();
            server.stop(0);
        }
    }

    /**
     * Proves that a host-supplied resource manager remains the lifecycle owner
     * of the HTTP service registered by a runtime using that manager.
     *
     * @throws Exception if loopback HTTP execution or cleanup fails
     */
    @Test
    public void hostSuppliedResourceManagerRetainsHttpServiceOwnership() throws Exception {
        HttpServer server = startLoopbackServer();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/host-owned";
        RuntimeResourceManager hostResources = new RuntimeResourceManager();
        CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId("http-runtime-borrowed-resources")
            .resourceManager(hostResources)
            .build();

        try {
            HttpService service = runtime.getBuiltInServices().getHttpService();
            assertEquals(hostResources.getRegisteredCount(), 1);

            runtime.close();

            assertFalse(hostResources.isClosed(),
                "CoreRuntime must not close a host-supplied resource manager");
            assertEquals(hostResources.getRegisteredCount(), 1,
                "The borrowed manager retains responsibility for the registered HTTP service");
            assertEquals(service.get(url, Collections.emptyMap()).getBody(), "loopback:/host-owned");

            hostResources.close();
            assertTrue(hostResources.isClosed());
            assertHttpServiceClosed(service, url);
        } finally {
            runtime.close();
            hostResources.close();
            server.stop(0);
        }
    }

    /**
     * Proves that a host construction adapter's already-bound HTTP service is
     * preserved and the runtime does not create an unused default client.
     *
     * @throws Exception if loopback HTTP execution or cleanup fails
     */
    @Test
    public void preservesHostServiceSuppliedByCustomConstructionPort() throws Exception {
        HttpServer server = startLoopbackServer();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/host-service";
        RuntimeResourceManager hostResources = new RuntimeResourceManager();
        HttpService hostService = new HttpServiceImpl(hostResources);
        PluginConstructionPort hostPort = pluginClass -> {
            Plugin plugin = new ReflectivePluginConstructionPort().create(pluginClass);
            if (plugin instanceof HttpPlugin) {
                ((HttpPlugin) plugin).setHttpServiceIfAbsent(() -> hostService);
            }
            return plugin;
        };
        CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId("http-runtime-host-service")
            .constructionPort(hostPort)
            .build();

        try {
            ScraperContext context = executeXml(runtime,
                "<http xmlns=\"http://org.webharvest/schema/2.1/core\""
                    + " url=\"" + url + "\" response-var=\"hostResponse\"/>");
            HttpResponseMetadata metadata = (HttpResponseMetadata)
                context.getVar("hostResponse").getWrappedObject();
            assertEquals(metadata.getStatusCode(), 200);
            assertEquals(runtime.getResourceManager().getRegisteredCount(), 0,
                "A host-provided service must prevent creation of an unused runtime default");
            assertEquals(hostResources.getRegisteredCount(), 1);

            runtime.close();
            assertFalse(hostResources.isClosed(),
                "The runtime must not close a host-owned HTTP service");
            assertEquals(hostService.get(url, Collections.emptyMap()).getBody(), "loopback:/host-service");

            hostResources.close();
            assertHttpServiceClosed(hostService, url);
        } finally {
            runtime.close();
            hostResources.close();
            server.stop(0);
        }
    }

    private ScraperContext executeXml(CoreRuntime runtime, String xml) throws Exception {
        Config config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());
        config.reload();

        ScraperContext context = new ScraperContext();
        context.initContext();
        context.setConfig(config);
        context.setEventPort(runtime.getEventPort());
        new Scraper(runtime).execute(context);
        return context;
    }

    private HttpServer startLoopbackServer() throws IOException {
        HttpServer server = HttpServer.create(
            new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = ("loopback:" + exchange.getRequestURI().getPath())
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        return server;
    }

    private void assertHttpServiceClosed(HttpService service, String url) {
        try {
            service.get(url, Collections.emptyMap());
            fail("A retired runtime HTTP service must reject new requests");
        } catch (HttpServiceException expected) {
            assertTrue(expected.getMessage().contains("closing or closed"));
        }
    }
}
