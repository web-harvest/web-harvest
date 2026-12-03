package org.webharvest.plugin.core;

import org.testng.annotations.Test;
import org.webharvest.exception.ScraperExecutionExitException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.assertNull;

/**
 * Metadata contract for XQueryPlugin.
 *
 * <p>Execution scenarios are covered by the XML runtime integration suite.
 * Parameter, arithmetic and empty-result edge cases remain tracked in Issue #98
 * and are deliberately not represented by placeholder unit tests.</p>
 */
public class XQueryPluginTest {

    @Test
    public void interruptionArbitrationRestoresAndPreservesThreadCancellation() {
        InterruptedException original = new InterruptedException("wrapped cancellation");
        RuntimeException wrapper = new RuntimeException("provider wrapper",
            new IllegalStateException("nested wrapper", original));

        try {
            assertSame(XQueryPlugin.interruptionFrom(wrapper, "fallback"), original);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        Thread.currentThread().interrupt();
        try {
            InterruptedException synthesized = XQueryPlugin.interruptionFrom(
                new IllegalStateException("provider observed interrupt"), "flag-only cancellation");
            assertNotNull(synthesized);
            assertEquals(synthesized.getMessage(), "flag-only cancellation");
            assertNotNull(synthesized.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        assertNull(XQueryPlugin.interruptionFrom(
            new IllegalStateException("ordinary failure"), "unused fallback"));
    }

    @Test
    public void wrappedInterruptionIsRecoveredFromNestedFailure() {
        InterruptedException interruption = new InterruptedException("cancelled");
        RuntimeException failure = new RuntimeException(
            "templating failed", new IllegalStateException("provider failed", interruption));

        assertSame(XQueryPlugin.findInterruptedException(failure), interruption);
    }

    @Test
    public void wrappedExecutionExitIsRecoveredFromNestedFailure() {
        ScraperExecutionExitException exit = new ScraperExecutionExitException("requested exit");
        RuntimeException failure = new RuntimeException("provider wrapper", exit);

        assertSame(XQueryPlugin.findExecutionExitException(failure), exit);
        assertNull(XQueryPlugin.findExecutionExitException(new IllegalStateException("ordinary failure")));
        XQueryPlugin.rethrowExecutionExitIfPresent(new IllegalStateException("ordinary failure"));
        try {
            XQueryPlugin.rethrowExecutionExitIfPresent(failure);
            org.testng.Assert.fail("Expected execution exit to propagate");
        } catch (ScraperExecutionExitException actual) {
            assertSame(actual, exit);
        }
    }

    @Test(description = "Test XQuery plugin metadata")
    public void testXQueryPluginMetadata() {
        XQueryPlugin plugin = new XQueryPlugin();
        assertNotNull(plugin.getMetadata(), "Plugin should have metadata");
        assertEquals(plugin.getMetadata().getName(), "XQuery",
                "Plugin name should be 'XQuery Plugin'");
    }
}
