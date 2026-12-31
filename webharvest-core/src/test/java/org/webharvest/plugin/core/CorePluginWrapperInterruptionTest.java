package org.webharvest.plugin.core;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.ioc.GuicePluginConstructionPort;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.registry.PluginGenerationDispatchResolver;
import org.webharvest.runtime.service.WebHarvestService;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.testng.Assert.*;

/**
 * TDD contract tests for core plugins that wrap child/body execution.
 */
public class CorePluginWrapperInterruptionTest {

    private static final String NAMESPACE = "http://org.webharvest/schema/2.1/core";
    private static final String INTERRUPTING_PLUGIN = "interrupting-wrapper-test-issue111";

    private Injector injector;
    private DynamicScopeContext context;
    private RuntimePluginFactory pluginFactory;
    private GuicePluginConstructionPort constructionPort;

    @BeforeMethod
    public void setUp() {
        injector = Guice.createInjector(new ScraperModule("target"));
        context = injector.getInstance(ScraperContext.class);
        constructionPort = new GuicePluginConstructionPort(injector);
        WebHarvestService webHarvestService = injector.getInstance(WebHarvestService.class);
        pluginFactory = webHarvestService.createScraper().getPluginFactory();
        InterruptingTestPlugin.cleanupCalled.set(false);
        InterruptingTestPlugin.cleanupObservedInterrupt.set(true);
    }

    @AfterMethod(alwaysRun = true)
    public void clearInterruptFlagAfterTest() {
        Thread.interrupted();
    }

    @Test
    public void testTryPluginPropagatesChildInterruptionInsteadOfHandlingItAsAnOrdinaryFailure()
            throws Exception {
        assertInterruptionPropagates(new TryPlugin(), parent("try", Collections.<String, String>emptyMap()));
    }

    @Test
    public void testListPluginPropagatesChildInterruption() throws Exception {
        assertInterruptionPropagates(new ListPlugin(), parent("list", Collections.<String, String>emptyMap()));
    }

    @Test
    public void testXPathPluginPropagatesBodyInterruption() throws Exception {
        final Map<String, String> properties = new HashMap<>();
        properties.put("expression", "//entry");
        assertInterruptionPropagates(new XPathPlugin(), parent("xpath", properties));
    }

    @Test
    public void testDefPluginPropagatesChildInterruptionWithoutWrappingIt() throws Exception {
        final Map<String, String> properties = new HashMap<>();
        properties.put("var", "definedValue");
        assertInterruptionPropagates(new DefPlugin(), parent("def", properties));
    }

    @Test
    public void testXQueryPropagatesWrappedChildInterruptionFromParameterBody() throws Exception {
        final String wrappedPluginId = "wrapped-interrupting-wrapper-test-issue111";
        extendDispatch(INTERRUPTING_PLUGIN, InterruptingTestPlugin.class);
        extendDispatch(wrappedPluginId, WrappedInterruptingTestPlugin.class);

        DefaultPluginConfiguration expression = new DefaultPluginConfiguration(
            "xq-expression", NAMESPACE, "xq-expression");
        expression.setProperty("_textContent", "<ok/>");

        DefaultPluginConfiguration parameter = new DefaultPluginConfiguration(
            "xq-param", NAMESPACE, "xq-param");
        parameter.setProperty("name", "input");
        parameter.setProperty("type", "string");
        PluginConfiguration child = new DefaultPluginConfiguration(
            "wrapped-interrupting-child", NAMESPACE, wrappedPluginId);
        parameter.setChildren(Collections.singletonList(child));

        DefaultPluginConfiguration configuration = parent("xquery", Collections.<String, String>emptyMap());
        configuration.setChildren(java.util.Arrays.<PluginConfiguration>asList(expression, parameter));

        XQueryPlugin plugin = new XQueryPlugin();
        plugin.initialize(configuration);
        try {
            plugin.execute(context);
            fail("A wrapped child interruption must not be converted to an empty XQuery parameter");
        } catch (InterruptedException expected) {
            assertEquals(expected.getMessage(), "wrapped child cancellation");
            assertTrue(Thread.currentThread().isInterrupted(),
                "The XQuery wrapper must restore the interrupt flag after cleanup");
        } finally {
            Thread.interrupted();
        }
    }

    public static class WrappedInterruptingTestPlugin extends AbstractPlugin {
        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            // No initialization required by this test plugin.
        }

        @Override
        protected Variable doExecute(DynamicScopeContext executionContext) {
            // Simulate a provider that wraps cancellation and clears the interrupt flag.
            Thread.interrupted();
            throw new IllegalStateException("provider wrapper",
                new InterruptedException("wrapped child cancellation"));
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // No configuration constraints.
        }

        @Override
        public PluginMetadata getMetadata() {
            return null;
        }
    }

    private void assertInterruptionPropagates(final Plugin plugin,
                                              final DefaultPluginConfiguration configuration)
            throws Exception {
        extendDispatch(INTERRUPTING_PLUGIN, InterruptingTestPlugin.class);
        final PluginConfiguration child = new DefaultPluginConfiguration(
            "interrupting-child", NAMESPACE, INTERRUPTING_PLUGIN);
        configuration.setChildren(Collections.singletonList(child));
        plugin.initialize(configuration);

        try {
            plugin.execute(context);
            fail("The original InterruptedException must propagate through " + plugin.getClass().getSimpleName());
        } catch (InterruptedException expected) {
            assertEquals(expected.getMessage(), "wrapper cancellation");
            assertTrue(InterruptingTestPlugin.cleanupCalled.get(),
                "The interrupted child must still execute lifecycle cleanup");
            assertFalse(InterruptingTestPlugin.cleanupObservedInterrupt.get(),
                "Child cleanup must run before the interrupt flag is restored");
            assertTrue(Thread.currentThread().isInterrupted(),
                "The enclosing plugin lifecycle must restore the interrupt flag after cleanup");
        } finally {
            Thread.interrupted();
        }
    }

    private DefaultPluginConfiguration parent(final String elementName,
                                               final Map<String, String> properties) {
        return new DefaultPluginConfiguration("parent-" + elementName, NAMESPACE,
            elementName, properties);
    }

    private void extendDispatch(String elementName, Class<? extends Plugin> pluginClass) {
        ImmutablePluginDispatchGeneration extended =
                ImmutablePluginDispatchGeneration.builderFrom(pluginFactory.getGeneration())
                    .put(elementName, pluginClass)
                    .buildForRuntimeWithLifetime(
                            pluginFactory.getGeneration().getGenerationId().getRuntimeId(),
                            java.util.UUID.randomUUID().toString());
        pluginFactory = new RuntimePluginFactory(
                extended,
                constructionPort,
                PluginGenerationDispatchResolver.forPinnedLocalDispatch(extended));
        context = injector.getInstance(ScraperContext.class);
        context.setPluginFactory(pluginFactory);
    }

    public static class InterruptingTestPlugin extends AbstractPlugin {
        private static final AtomicBoolean cleanupCalled = new AtomicBoolean();
        private static final AtomicBoolean cleanupObservedInterrupt = new AtomicBoolean();

        @Override
        protected void doInitialize(final PluginConfiguration configuration) {
            // No initialization required by this test plugin.
        }

        @Override
        protected Variable doExecute(final DynamicScopeContext executionContext)
                throws InterruptedException {
            throw new InterruptedException("wrapper cancellation");
        }

        @Override
        protected void doValidateConfiguration(final PluginConfiguration configuration)
                throws PluginValidationException {
            // No configuration constraints.
        }

        @Override
        protected void doCleanup() {
            cleanupObservedInterrupt.set(Thread.currentThread().isInterrupted());
            cleanupCalled.set(true);
        }

        @Override
        public PluginMetadata getMetadata() {
            return null;
        }
    }
}
