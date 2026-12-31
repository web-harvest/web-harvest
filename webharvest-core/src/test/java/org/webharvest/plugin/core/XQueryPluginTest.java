package org.webharvest.plugin.core;

import org.testng.annotations.Test;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.composition.ReflectivePluginConstructionPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.variables.Variable;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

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

    @Test(description = "A nested xq-param child interruption escapes the real XQuery child-execution wrapper")
    public void nestedXqParamChildInterruptionPropagatesThroughXQueryExecution() throws Exception {
        CorePluginsRegistrar.registerCorePlugins();

        CountDownLatch childEntered = new CountDownLatch(1);
        CountDownLatch releaseChild = new CountDownLatch(1);
        AtomicReference<InterruptedException> childInterruption = new AtomicReference<>();
        AtomicReference<Throwable> executionFailure = new AtomicReference<>();
        AtomicReference<Variable> executionResult = new AtomicReference<>();
        AtomicReference<Boolean> interruptRestored = new AtomicReference<>(false);

        RuntimePluginFactory pluginFactory = RuntimePluginFactory.forRegistryGeneration(
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("xquery-nested-interrupt"),
                new ReflectivePluginConstructionPort());
        ScraperContext controlledContext = new ScraperContext() {
            @Override
            public Variable getVar(String name) {
                if ("blockedChild".equals(name)) {
                    childEntered.countDown();
                    try {
                        releaseChild.await();
                    } catch (InterruptedException interrupted) {
                        childInterruption.set(interrupted);
                        throw new IllegalStateException("controlled nested get interruption", interrupted);
                    }
                }
                return super.getVar(name);
            }
        };
        controlledContext.setPluginFactory(pluginFactory);

        DefaultPluginConfiguration expression = new DefaultPluginConfiguration(
            "xq-expression", "http://org.webharvest/schema/2.1/core", "xq-expression");
        expression.setProperty("_textContent",
            "declare variable $value as xs:string external; <unexpected>{$value}</unexpected>");

        DefaultPluginConfiguration nestedGet = new DefaultPluginConfiguration(
            "get", "http://org.webharvest/schema/2.1/core", "get");
        nestedGet.setProperty("var", "blockedChild");

        DefaultPluginConfiguration parameter = new DefaultPluginConfiguration(
            "xq-param", "http://org.webharvest/schema/2.1/core", "xq-param");
        parameter.setProperty("name", "value");
        parameter.setProperty("type", "string");
        parameter.setChildren(Arrays.asList(nestedGet));

        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
            "xquery", "http://org.webharvest/schema/2.1/core", "xquery");
        configuration.setChildren(Arrays.asList(expression, parameter));

        XQueryPlugin plugin = new XQueryPlugin();
        plugin.initialize(configuration);

        Thread worker = new Thread(() -> {
            try {
                executionResult.set(plugin.execute(controlledContext));
            } catch (Throwable failure) {
                executionFailure.set(failure);
            } finally {
                interruptRestored.set(Thread.currentThread().isInterrupted());
            }
        }, "xquery-nested-child-interruption-test");

        try {
            worker.start();
            assertTrue(childEntered.await(5, TimeUnit.SECONDS),
                "The actual nested <get> child must enter its controlled context lookup");
            worker.interrupt();
            worker.join(5000);
        } finally {
            releaseChild.countDown();
            if (worker.isAlive()) {
                worker.interrupt();
            }
            try {
                worker.join(5000);
            } catch (InterruptedException cleanupInterruption) {
                // Cleanup must not replace the assertion outcome; the worker is already interrupted.
            }
            Thread.interrupted();
        }

        assertFalse(worker.isAlive(), "The controlled child worker must terminate during cleanup");
        assertNotNull(childInterruption.get(), "The nested child must observe the original interruption");
        assertSame(executionFailure.get(), childInterruption.get(),
            "The original InterruptedException must escape the XQuery child wrapper unchanged");
        assertNull(executionResult.get(),
            "No EmptyVariable, empty fallback, or successful result may be returned");
        assertTrue(interruptRestored.get(),
            "The plugin execution lifecycle must restore the worker thread interrupt status");
    }

    @Test(description = "Test XQuery plugin metadata")
    public void testXQueryPluginMetadata() {
        XQueryPlugin plugin = new XQueryPlugin();
        assertNotNull(plugin.getMetadata(), "Plugin should have metadata");
        assertEquals(plugin.getMetadata().getName(), "XQuery",
                "Plugin name should be 'XQuery Plugin'");
    }
}
