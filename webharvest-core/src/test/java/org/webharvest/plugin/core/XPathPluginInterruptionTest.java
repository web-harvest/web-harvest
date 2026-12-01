package org.webharvest.plugin.core;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.mockito.Mockito.when;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Regression tests for preserving cancellation through XPath and CSS evaluation. */
public class XPathPluginInterruptionTest {

    private static final String XML = "<root><item>one</item><item>two</item></root>";

    @Test
    public void xpathEvaluationPropagatesPreexistingInterruption() throws Exception {
        PluginConfiguration configuration = Mockito.mock(PluginConfiguration.class);
        DynamicScopeContext context = Mockito.mock(DynamicScopeContext.class);
        when(configuration.getProperty("expression")).thenReturn("//item");
        when(configuration.getProperty("type")).thenReturn("xpath");

        XPathPlugin plugin = new PreInterruptedXPathPlugin();
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("Expected interruption to escape XPathPlugin without being wrapped");
        } catch (InterruptedException expected) {
            // Expected: cancellation remains distinguishable from an XPath failure.
            assertTrue(Thread.currentThread().isInterrupted(),
                    "AbstractPlugin must restore the interrupt flag after cleanup");
        } finally {
            // Do not leak the interrupt flag into the TestNG worker thread.
            Thread.interrupted();
        }
    }

    @Test
    public void cssEvaluationPropagatesInterruption() throws Exception {
        PluginConfiguration configuration = Mockito.mock(PluginConfiguration.class);
        DynamicScopeContext context = Mockito.mock(DynamicScopeContext.class);
        when(configuration.getProperty("expression")).thenReturn("item");
        when(configuration.getProperty("type")).thenReturn("css");

        XPathPlugin plugin = new CssInterruptingXPathPlugin();
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("Expected CSS evaluation to propagate interruption");
        } catch (InterruptedException expected) {
            // Expected: CSS cancellation must reach the plugin execution boundary.
            assertTrue(Thread.currentThread().isInterrupted(),
                    "AbstractPlugin must restore the interrupt flag after cleanup");
        } finally {
            Thread.interrupted();
        }
    }

    private static final class CssInterruptingXPathPlugin extends XPathPlugin {
        @Override
        protected Variable getXmlContent(DynamicScopeContext context) {
            return new NodeVariable(XML);
        }

        @Override
        protected Variable evaluateCssSelector(String htmlContent, String cssSelector) {
            Thread.currentThread().interrupt();
            return super.evaluateCssSelector(htmlContent, cssSelector);
        }
    }

    private static final class PreInterruptedXPathPlugin extends XPathPlugin {
        @Override
        protected Variable getXmlContent(DynamicScopeContext context) {
            Thread.currentThread().interrupt();
            return new NodeVariable(XML);
        }
    }
}
