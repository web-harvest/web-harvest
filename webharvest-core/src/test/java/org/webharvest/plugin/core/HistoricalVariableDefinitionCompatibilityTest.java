package org.webharvest.plugin.core;

import java.util.Collections;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.exception.ScriptException;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.composition.ReflectivePluginConstructionPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.scripting.jsr.JSRScriptEngineFactory;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.mockito.Mockito.mock;

/**
 * Compatibility tests for historical variable definition and fallback semantics.
 */
public class HistoricalVariableDefinitionCompatibilityTest {

    private ScriptEngineFactory previousScriptEngineFactory;

    @BeforeMethod
    public void setUp() {
        previousScriptEngineFactory = BaseTemplater.scriptEngineFactory;
        BaseTemplater.scriptEngineFactory = new JSRScriptEngineFactory();
    }

    @AfterMethod
    public void tearDown() {
        BaseTemplater.scriptEngineFactory = previousScriptEngineFactory;
    }

    /**
     * A missing exact variable reference may use the configured default.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void usesDefaultForMissingExactVariableReference() throws Exception {
        ScraperContext context = context();
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("value", "${notExistingVar}");
        configuration.setProperty("default", "fallback");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "fallback");
        assertEquals(context.getVar("x").toString(), "fallback");
    }

    /**
     * Defaults must not hide arbitrary failures inside compound expressions.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test(expectedExceptions = ScriptException.class)
    public void doesNotUseDefaultForUnresolvedCompoundExpression() throws Exception {
        ScraperContext context = context();
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("value", "prefix ${notExistingVar} suffix");
        configuration.setProperty("default", "fallback");

        execute(configuration, context);
    }

    /**
     * Defaults do not mask unresolved compound expressions.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test(expectedExceptions = ScriptException.class)
    public void doesNotUseDefaultForUnresolvedArithmeticExpression() throws Exception {
        ScraperContext context = context();
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("value", "${notExistingVar + 1}");
        configuration.setProperty("default", "fallback");

        execute(configuration, context);
    }

    /**
     * An empty resolved variable value falls back to the configured default.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void emptyResolvedValueUsesDefault() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("empty", EmptyVariable.INSTANCE);
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("value", "${empty}");
        configuration.setProperty("default", "${fallback}");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "fallback-value");
        assertEquals(context.getVar("x").toString(), "fallback-value");
    }

    /**
     * Default-only syntax preserves a previously defined non-empty variable.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void defaultOnlySyntaxPreservesExistingValue() throws Exception {
        ScraperContext context = context();
        NodeVariable existing = new NodeVariable("existing");
        context.setLocalVar("x", existing);
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("default", "${fallback}");

        Variable result = execute(configuration, context);

        assertSame(result, existing);
        assertSame(context.getVar("x"), existing);
    }

    /**
     * Default-only syntax uses the fallback when the existing binding is empty.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void defaultOnlySyntaxUsesFallbackWhenExistingValueIsEmpty() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("x", EmptyVariable.INSTANCE);
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("default", "${fallback}");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "fallback-value");
        assertEquals(context.getVar("x").toString(), "fallback-value");
    }

    /**
     * Default-only syntax evaluates the fallback when the variable is absent.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void defaultOnlySyntaxDefinesMissingValue() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("default", "${fallback}");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "fallback-value");
        assertEquals(context.getVar("x").toString(), "fallback-value");
    }

    /**
     * An explicitly empty value attribute uses the default rather than preserving an existing binding.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void explicitEmptyValueUsesDefaultEvenWhenVariableExists() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("x", new NodeVariable("existing"));
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("value", "");
        configuration.setProperty("default", "${fallback}");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "fallback-value");
        assertEquals(context.getVar("x").toString(), "fallback-value");
    }
    /**
     * A non-empty body value takes precedence over the default expression.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void bodyValueTakesPrecedenceOverDefault() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("default", "${fallback}");
        configuration.setProperty("_textContent", "body-value");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "body-value");
        assertEquals(context.getVar("x").toString(), "body-value");
    }

    /**
     * An empty child processor result uses the default instead of an existing value.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void emptyBodyChildUsesDefaultInsteadOfExistingValue() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("x", new NodeVariable("existing"));
        context.setLocalVar("fallback", new NodeVariable("fallback-value"));
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("default-body-test");
        context.setPluginFactory(new RuntimePluginFactory(
            generation, new ReflectivePluginConstructionPort()));
        DefaultPluginConfiguration configuration = configuration("x");
        configuration.setProperty("default", "${fallback}");
        configuration.setChildren(Collections.singletonList(new DefaultPluginConfiguration(
            "empty", "http://org.webharvest/schema/2.1/core", "empty")));

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "fallback-value");
        assertEquals(context.getVar("x").toString(), "fallback-value");
    }

    /**
     * An explicit false overwrite flag preserves the existing binding for var-def.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void varDefFalseOverwritePreservesExistingValue() throws Exception {
        ScraperContext context = context();
        NodeVariable existing = new NodeVariable("existing");
        context.setLocalVar("x", existing);
        DefaultPluginConfiguration configuration = configuration("x", "var-def");
        configuration.setProperty("overwrite", "false");
        configuration.setProperty("_textContent", "replacement");

        Variable result = execute(configuration, context);

        assertSame(result, existing);
        assertSame(context.getVar("x"), existing);
    }

    /**
     * A false overwrite flag still defines a variable when no prior binding exists.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void varDefFalseOverwriteDefinesMissingValue() throws Exception {
        ScraperContext context = context();
        DefaultPluginConfiguration configuration = configuration("x", "var-def");
        configuration.setProperty("overwrite", "false");
        configuration.setProperty("_textContent", "new-value");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "new-value");
        assertEquals(context.getVar("x").toString(), "new-value");
    }

    /**
     * An omitted overwrite flag retains the historical default of true for var-def.
     *
     * @throws Exception when plugin initialization or execution fails
     */
    @Test
    public void varDefDefaultsToOverwrite() throws Exception {
        ScraperContext context = context();
        context.setLocalVar("x", new NodeVariable("existing"));
        DefaultPluginConfiguration configuration = configuration("x", "var-def");
        configuration.setProperty("_textContent", "replacement");

        Variable result = execute(configuration, context);

        assertEquals(result.toString(), "replacement");
        assertEquals(context.getVar("x").toString(), "replacement");
    }

    /**
     * Creates a script-capable context for template fallback tests.
     *
     * @return configured execution context
     */
    private ScraperContext context() {
        ScraperContext context = new ScraperContext();
        context.setConfig(mock(Config.class));
        context.setScriptingLanguage(ScriptingLanguage.GROOVY);
        return context;
    }

    /**
     * Creates a canonical definition configuration.
     *
     * @param variableName variable to define
     * @return definition configuration
     */
    private DefaultPluginConfiguration configuration(String variableName) {
        return configuration(variableName, "def");
    }

    /**
     * Creates a definition configuration using the requested XML element name.
     *
     * @param variableName variable to define
     * @param elementName XML element name
     * @return definition configuration
     */
    private DefaultPluginConfiguration configuration(String variableName, String elementName) {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
            "variable-definition", "http://org.webharvest/schema/2.1/core", elementName);
        configuration.setProperty("var", variableName);
        return configuration;
    }

    /**
     * Initializes and executes a definition plugin.
     *
     * @param configuration plugin configuration
     * @param context execution context
     * @return execution result
     * @throws Exception when plugin initialization or execution fails
     */
    private Variable execute(DefaultPluginConfiguration configuration, ScraperContext context)
            throws Exception {
        DefPlugin plugin = new DefPlugin();
        plugin.initialize(configuration);
        return plugin.execute(context);
    }
}
