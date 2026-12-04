/*
 * Copyright (c) 2006-2026 the original author or authors.
 * Distributed under the BSD-style license included with this project.
 */
package org.webharvest.plugin.core;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.mockito.Mockito.when;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Compatibility tests proving that the existing XML/XPath processors can extract
 * representative RSS 2.0 and Atom feed elements without a feed-specific dependency.
 */
public class FeedXmlXPathCompatibilityTest {

    private static final String RSS_FEED =
            "<rss version=\"2.0\">"
            + "<channel><title>Example RSS</title><link>https://example.test/</link>"
            + "<item><title>RSS headline</title>"
            + "<link>https://example.test/rss-story</link>"
            + "<pubDate>Fri, 04 Dec 2026 08:00:00 GMT</pubDate>"
            + "<description>RSS summary</description></item></channel></rss>";

    private static final String ATOM_FEED =
            "<feed xmlns=\"http://www.w3.org/2005/Atom\">"
            + "<title>Example Atom</title><link href=\"https://example.test/atom\"/>"
            + "<entry><title>Atom headline</title>"
            + "<link href=\"https://example.test/atom-story\"/>"
            + "<updated>2026-12-04T08:00:00Z</updated>"
            + "<summary>Atom summary</summary></entry></feed>";

    @Test
    public void extractsRssItemFieldsWithExistingXPathPlugin() throws Exception {
        Variable result = executeXPath(
                RSS_FEED,
                "//*[local-name()='title' or local-name()='link' or local-name()='pubDate' "
                        + "or local-name()='description']");

        assertNotNull(result);
        assertTrue(result.toString().contains("Example RSS"), result.toString());
        assertTrue(result.toString().contains("https://example.test/"), result.toString());
        assertTrue(result.toString().contains("RSS headline"), result.toString());
        assertTrue(result.toString().contains("https://example.test/rss-story"), result.toString());
        assertTrue(result.toString().contains("Fri, 04 Dec 2026 08:00:00 GMT"), result.toString());
        assertTrue(result.toString().contains("RSS summary"), result.toString());
    }

    @Test
    public void extractsAtomEntryFieldsUsingItsDefaultNamespace() throws Exception {
        Variable result = executeXPath(
                ATOM_FEED,
                "//*[namespace-uri()='http://www.w3.org/2005/Atom' and (local-name()='title' "
                        + "or local-name()='link' or local-name()='updated' or local-name()='summary')]");

        assertNotNull(result);
        assertTrue(result.toString().contains("Example Atom"), result.toString());
        assertTrue(result.toString().contains("https://example.test/atom\""), result.toString());
        assertTrue(result.toString().contains("Atom headline"), result.toString());
        assertTrue(result.toString().contains("https://example.test/atom-story\""), result.toString());
        assertTrue(result.toString().contains("2026-12-04T08:00:00Z"), result.toString());
        assertTrue(result.toString().contains("Atom summary"), result.toString());
    }

    private Variable executeXPath(String xml, String expression) throws Exception {
        DynamicScopeContext context = Mockito.mock(DynamicScopeContext.class);

        PluginConfiguration xmlConfiguration = Mockito.mock(PluginConfiguration.class);
        when(xmlConfiguration.getProperty("id")).thenReturn(null);
        when(xmlConfiguration.getProperty("_textContent", "")).thenReturn(xml);
        XMLPlugin xmlPlugin = new XMLPlugin();
        xmlPlugin.initialize(xmlConfiguration);
        Variable xmlSource = xmlPlugin.execute(context);
        assertNotNull(xmlSource);

        PluginConfiguration xpathConfiguration = Mockito.mock(PluginConfiguration.class);
        when(xpathConfiguration.getProperty("id")).thenReturn(null);
        when(xpathConfiguration.getProperty("expression")).thenReturn(expression);
        when(xpathConfiguration.getProperty("type")).thenReturn(null);

        FixtureXPathPlugin xpathPlugin = new FixtureXPathPlugin(xmlSource.toString());
        xpathPlugin.initialize(xpathConfiguration);
        return xpathPlugin.execute(context);
    }

    private static final class FixtureXPathPlugin extends XPathPlugin {
        private final String xml;

        private FixtureXPathPlugin(String xml) {
            this.xml = xml;
        }

        @Override
        protected Variable executeBody(DynamicScopeContext context) {
            return new NodeVariable(xml);
        }
    }
}
