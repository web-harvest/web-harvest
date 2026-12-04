/*
 * Copyright (c) 2006-2026 the original author or authors.
 * Distributed under the BSD-style license included with this project.
 */
package org.webharvest.plugin.integration;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.testng.annotations.Test;
import org.webharvest.plugin.services.HttpResponse;
import org.webharvest.plugin.services.HttpService;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * End-to-end, network-free proof that an RSS document can flow through the
 * HTTP, XML and XPath Core processors in one XML workflow.
 */
public class FeedHttpXmlXPathIntegrationTest extends XmlBasedIntegrationTestBase {

    private static final String RSS_FEED =
            "<rss version=\"2.0\"><channel><title>Example RSS</title>"
            + "<item><title>Integration headline</title>"
            + "<link>https://example.test/story</link>"
            + "<description>Integration summary</description></item></channel></rss>";

    @Override
    protected HttpService createHttpService() {
        return new FixtureHttpService();
    }

    @Test(groups = {"integration", "http-plugins"})
    public void extractsRssFieldsThroughHttpXmlAndXPathProcessors() throws Exception {
        String workflow =
                "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<def var=\"feedTitles\">"
                + "<xpath expression=\"//*[local-name()='item']/*[local-name()='title']/text()\">"
                + "<xml><http url=\"https://feed.test/rss\"/></xml>"
                + "</xpath>"
                + "</def>"
                + "</config>";

        DynamicScopeContext result = executeXmlString(workflow);
        Variable titles = result.getVar("feedTitles");

        assertNotNull(titles, "The workflow should bind the extracted feed title");
        assertTrue(titles.toString().contains("Integration headline"), titles.toString());
    }

    private static final class FixtureHttpService implements HttpService {
        private final HttpResponse response = new HttpResponse() {
            @Override
            public int getStatusCode() {
                return 200;
            }

            @Override
            public String getBody() {
                return RSS_FEED;
            }

            @Override
            public byte[] getBodyAsBinary() {
                return RSS_FEED.getBytes(StandardCharsets.UTF_8);
            }

            @Override
            public Map<String, String> getHeaders() {
                return Map.of("Content-Type", "application/rss+xml; charset=UTF-8");
            }

            @Override
            public String getHeader(String name) {
                return "Content-Type".equalsIgnoreCase(name)
                        ? "application/rss+xml; charset=UTF-8" : null;
            }

            @Override
            public String getContentType() {
                return "application/rss+xml; charset=UTF-8";
            }

            @Override
            public String getCharset() {
                return "UTF-8";
            }
        };

        @Override
        public HttpResponse get(String url, Map<String, String> headers) {
            return response;
        }

        @Override
        public HttpResponse post(String url, String body, Map<String, String> headers) {
            return response;
        }

        @Override
        public HttpResponse request(String method, String url, String body, Map<String, String> headers) {
            return response;
        }
    }
}
