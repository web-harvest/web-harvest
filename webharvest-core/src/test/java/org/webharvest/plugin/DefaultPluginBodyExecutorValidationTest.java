package org.webharvest.plugin;

import static org.testng.Assert.assertTrue;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.fail;

import java.util.List;
import java.util.Map;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.ioc.GuicePluginConstructionPort;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;

import com.google.inject.Guice;
import com.google.inject.Injector;

/**
 * Regression coverage for validation failures that must abort body execution.
 */
public class DefaultPluginBodyExecutorValidationTest {

    private Injector injector;
    private DynamicScopeContext context;

    @BeforeMethod
    public void setUp() {
        injector = Guice.createInjector(new ScraperModule("."));
        context = injector.getInstance(ScraperContext.class);
        CorePluginsRegistrar.registerCorePlugins();
    }

    @Test
    public void executeBodyPropagatesSetVarValidationFailures() throws Exception {
        DefaultPluginConfiguration conflicting = new DefaultPluginConfiguration(
                "set-var",
                "http://org.webharvest/schema/2.1/core",
                "set-var",
                Map.of("name", "legacy", "var", "modern", "value", "x"));
        DefaultPluginConfiguration root = new DefaultPluginConfiguration(
                "config",
                "http://org.webharvest/schema/2.1/core",
                "config",
                Map.of());
        root.setChildren(List.of(conflicting));

        try {
            new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector))
                    .executeBody(root, context);
            fail("Conflicting set-var attributes must abort body execution");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getCause() instanceof PluginValidationException);
            String combined = (expected.getMessage() + " " + expected.getCause().getMessage()).toLowerCase();
            assertTrue(combined.contains("conflict"));
            assertTrue(combined.contains("name"));
            assertTrue(combined.contains("var"));
        }
    }
    @Test
    public void tryRunsCatchForOrdinaryFailureAndRestoresEnclosingErrorState() throws Exception {
        context.setLocalVar("error", new org.webharvest.runtime.variables.NodeVariable("outer error"));
        context.setLocalVar("errorType", new org.webharvest.runtime.variables.NodeVariable("OuterFailure"));

        DefaultPluginConfiguration tryConfig = configuration("try");
        DefaultPluginConfiguration missingPlugin = configuration("missing-plugin");
        DefaultPluginConfiguration catchConfig = configuration("catch");
        DefaultPluginConfiguration fallback = new DefaultPluginConfiguration(
                "fallback", "http://org.webharvest/schema/2.1/core", "set-var",
                Map.of("var", "fallback", "value", "handled"));
        catchConfig.setChildren(List.of(fallback));
        tryConfig.setChildren(List.of(missingPlugin, catchConfig));

        new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector))
                .executeBody(tryConfig, context);

        assertNotNull(context.getVar("fallback"), "Catch body must execute after an ordinary Try failure");
        assertTrue("handled".equals(context.getVar("fallback").toString()));
        assertTrue("outer error".equals(context.getVar("error").toString()),
                "A nested Try must restore its enclosing error value after Catch completes");
        assertTrue("OuterFailure".equals(context.getVar("errorType").toString()),
                "A nested Try must restore its enclosing error type after Catch completes");
    }

    @Test
    public void tryWithoutCatchKeepsFailureDetailsInTheExecutionContext() throws Exception {
        DefaultPluginConfiguration tryConfig = configuration("try");
        tryConfig.setChildren(List.of(configuration("missing-plugin")));

        new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector))
                .executeBody(tryConfig, context);

        assertNotNull(context.getVar("error"));
        assertTrue(context.getVar("error").toString().contains("missing-plugin"));
        assertTrue("IllegalArgumentException".equals(context.getVar("errorType").toString()));
    }

    @Test
    public void tryDoesNotCatchPluginValidationFailures() throws Exception {
        DefaultPluginConfiguration tryConfig = configuration("try");
        DefaultPluginConfiguration conflicting = new DefaultPluginConfiguration(
                "set-var",
                "http://org.webharvest/schema/2.1/core",
                "set-var",
                Map.of("name", "legacy", "var", "modern", "value", "x"));
        DefaultPluginConfiguration catchConfig = configuration("catch");
        catchConfig.setChildren(List.of(new DefaultPluginConfiguration(
                "fallback", "http://org.webharvest/schema/2.1/core", "set-var",
                Map.of("var", "fallback", "value", "handled"))));
        tryConfig.setChildren(List.of(conflicting, catchConfig));

        try {
            new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector))
                    .executeBody(tryConfig, context);
            fail("Plugin validation failures must bypass Catch");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getCause() instanceof PluginValidationException);
        }
        assertTrue(context.getVar("fallback") == null,
                "Catch must not run for a configuration validation failure");
    }

    @Test
    public void tryRejectsNonFinalCatchAndElseWithoutPrecedingIf() throws Exception {
        DefaultPluginConfiguration nonFinalCatch = configuration("try");
        nonFinalCatch.setChildren(List.of(
                configuration("catch"),
                configuration("empty")));

        try {
            new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector))
                    .executeBody(nonFinalCatch, context);
            fail("Catch must be the final child of Try");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("final child"));
        }

        DefaultPluginConfiguration invalidElse = configuration("try");
        invalidElse.setChildren(List.of(configuration("else")));
        try {
            new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector))
                    .executeBody(invalidElse, context);
            fail("Else must belong to a preceding sibling If");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("immediately follow"));
        }
    }

    @Test
    public void siblingCatchRunsOnlyWhenItsTryBodyRecordsAnError() throws Exception {
        DefaultPluginBodyExecutor bodyExecutor =
                new DefaultPluginBodyExecutor(null, new GuicePluginConstructionPort(injector));
        DefaultPluginConfiguration root = configuration("config");
        DefaultPluginConfiguration tryConfig = configuration("try");
        tryConfig.setChildren(List.of(configuration("missing-plugin")));
        DefaultPluginConfiguration catchConfig = configuration("catch");
        catchConfig.setChildren(List.of(new DefaultPluginConfiguration(
                "fallback", "http://org.webharvest/schema/2.1/core", "set-var",
                Map.of("var", "fallback", "value", "handled"))));
        root.setChildren(List.of(tryConfig, catchConfig));

        bodyExecutor.executeBody(root, context);

        assertNotNull(context.getVar("fallback"),
                "A sibling Catch must execute when its preceding Try records an error");
        assertTrue("handled".equals(context.getVar("fallback").toString()));
    }

    private static DefaultPluginConfiguration configuration(String elementName) {
        return new DefaultPluginConfiguration(
                elementName, "http://org.webharvest/schema/2.1/core", elementName, Map.of());
    }

}
