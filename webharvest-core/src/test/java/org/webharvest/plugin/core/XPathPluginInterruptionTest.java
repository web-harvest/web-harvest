package org.webharvest.plugin.core;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.fail;
import static org.mockito.Mockito.when;

/** Regression tests for preserving cancellation through XPath and CSS evaluation. */
public class XPathPluginInterruptionTest {

    private static final String XML = "<root><item>one</item><item>two</item></root>";

    @Test
    public void xpathResultCollectionPropagatesInterruption() throws Exception {
        assertInterrupted("xpath", "//item");
    }

    @Test
    public void cssEvaluationPropagatesInterruption() throws Exception {
        assertInterrupted("css", "item");
    }

    private void assertInterrupted(String type, String expression) throws Exception {
        PluginConfiguration configuration = Mockito.mock(PluginConfiguration.class);
        DynamicScopeContext context = Mockito.mock(DynamicScopeContext.class);
        when(configuration.getProperty("expression")).thenReturn(expression);
        when(configuration.getProperty("type")).thenReturn(type);

        XPathPlugin plugin = new XmlBackedXPathPlugin();
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("Expected interruption to escape XPathPlugin without being wrapped");
        } catch (InterruptedException expected) {
            // Expected: cancellation remains distinguishable from an XPath/CSS failure.
        } finally {
            // Do not leak the interrupt flag into the TestNG worker thread.
            Thread.interrupted();
        }
    }

    private static final class XmlBackedXPathPlugin extends XPathPlugin {
        @Override
        protected Variable getXmlContent(DynamicScopeContext context) {
            Thread.currentThread().interrupt();
            return new NodeVariable(XML);
        }
    }
}
