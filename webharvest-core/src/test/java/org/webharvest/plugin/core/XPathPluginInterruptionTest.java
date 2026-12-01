package org.webharvest.plugin.core;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.mockito.Mockito.when;
import static org.testng.Assert.fail;

/** Regression tests for preserving cancellation through XPath and CSS evaluation. */
public class XPathPluginInterruptionTest {

    private static final String XML = "<root><item>one</item><item>two</item></root>";

    @Test
    public void xpathResultCollectionPropagatesInterruption() throws Exception {
        PluginConfiguration configuration = Mockito.mock(PluginConfiguration.class);
        DynamicScopeContext context = Mockito.mock(DynamicScopeContext.class);
        when(configuration.getProperty("expression")).thenReturn("//item");
        when(configuration.getProperty("type")).thenReturn("xpath");

        XPathPlugin plugin = new XmlBackedXPathPlugin();
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("Expected interruption to escape XPathPlugin without being wrapped");
        } catch (InterruptedException expected) {
            // Expected: cancellation remains distinguishable from an XPath failure.
        } finally {
            // Do not leak the interrupt flag into the TestNG worker thread.
            Thread.interrupted();
        }
    }

    @Test
    public void cssEvaluationPropagatesInterruption() throws Exception {
        XPathPlugin plugin = new XPathPlugin();
        Thread.currentThread().interrupt();
        try {
            plugin.evaluateCssSelector(XML, "item");
            fail("Expected CSS evaluation to propagate interruption");
        } catch (InterruptedException expected) {
            // Expected: CSS cancellation must not be wrapped as a selector failure.
        } finally {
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
