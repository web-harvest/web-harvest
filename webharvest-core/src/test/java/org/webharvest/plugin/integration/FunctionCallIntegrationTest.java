package org.webharvest.plugin.integration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.core.CallPlugin;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.*;

/**
 * Integration tests for Function and Call plugins.
 * 
 * Tests the complete function definition and execution flow:
 * 1. Function definition with FunctionPlugin
 * 2. Function execution with CallPlugin
 * 3. Return value handling with ReturnPlugin
 * 4. Parameter passing with CallParamPlugin
 * 
 * @since 2.3.1
 */
public class FunctionCallIntegrationTest extends XmlBasedIntegrationTestBase {

    private static final Logger LOG = LoggerFactory.getLogger(FunctionCallIntegrationTest.class);

    /**
     * Test: Simple function definition and call with return value.
     * 
     * XML:
     * <function name="myFunction">
     *   <return>
     *     <template>Hello World</template>
     *   </return>
     * </function>
     * <def var="result">
     *   <call name="myFunction"/>
     * </def>
     * 
     * Expected:
     * - myFunction variable should exist (function definition)
     * - result variable should contain "Hello World"
     */
    @Test(groups = {"integration", "function", "call"})
    public void testSimpleFunctionWithReturn() throws Exception {
        LOG.info("Testing simple function with return value");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"myFunction\">\n" +
            "    <return>\n" +
            "      <template>Hello World</template>\n" +
            "    </return>\n" +
            "  </function>\n" +
            "  <def var=\"result\">\n" +
            "    <call name=\"myFunction\"/>\n" +
            "  </def>\n" +
            "</config>";
        
        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertNotNull(ctx, "Context should not be null");
        
        // Check that function definition exists
        Variable functionDef = ctx.getVar("myFunction");
        assertNotNull(functionDef, "Function definition should exist");
        
        // Check that result variable contains the return value
        Variable result = ctx.getVar("result");
        assertNotNull(result, "Result variable should exist");
        assertFalse(result instanceof EmptyVariable, "Result should not be empty");
        assertEquals(result.toString(), "Hello World", "Result should contain 'Hello World'");
        
        LOG.info("✓ Simple function with return executed successfully");
    }

    /**
     * Test: Function without return - should return last expression.
     * 
     * XML:
     * <function name="myFunction">
     *   <template>Hello World</template>
     * </function>
     * <def var="result">
     *   <call name="myFunction"/>
     * </def>
     * 
     * Expected:
     * - result variable should contain "Hello World" (last expression)
     */
    @Test(groups = {"integration", "function", "call"})
    public void testFunctionWithoutReturn() throws Exception {
        LOG.info("Testing function without return (last expression)");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"myFunction\">\n" +
            "    <template>Hello World</template>\n" +
            "  </function>\n" +
            "  <def var=\"result\">\n" +
            "    <call name=\"myFunction\"/>\n" +
            "  </def>\n" +
            "</config>";
        
        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertNotNull(ctx, "Context should not be null");
        
        // Check that result variable contains the last expression
        Variable result = ctx.getVar("result");
        assertNotNull(result, "Result variable should exist");
        assertFalse(result instanceof EmptyVariable, "Result should not be empty");
        assertEquals(result.toString(), "Hello World", "Result should contain 'Hello World'");
        
        LOG.info("✓ Function without return executed successfully");
    }

    /**
     * Test: Function with parameters.
     * 
     * XML:
     * <function name="greet">
     *   <def var="name"><call-param name="name"/></def>
     *   <template>Hello ${name}</template>
     * </function>
     * <def var="result">
     *   <call name="greet\">
     *     <call-param name="name">World</call-param>
     *   </call>
     * </def>
     * 
     * Expected:
     * - result variable should contain "Hello World"
     */
    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testFunctionWithParameters() throws Exception {
        LOG.info("Testing function with parameters");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"greet\">\n" +
            "    <def var=\"name\"><call-param name=\"name\"/></def>\n" +
            "    <template>Hello ${name}</template>\n" +
            "  </function>\n" +
            "  <def var=\"result\">\n" +
            "    <call name=\"greet\">\n" +
            "      <call-param name=\"name\">World</call-param>\n" +
            "    </call>\n" +
            "  </def>\n" +
            "</config>";
        
        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertNotNull(ctx, "Context should not be null");
        
        // Check that result variable contains the parameterized result
        Variable result = ctx.getVar("result");
        assertNotNull(result, "Result variable should exist");
        assertFalse(result instanceof EmptyVariable, "Result should not be empty");
        assertEquals(result.toString(), "Hello World", "Result should contain 'Hello World'");
        
        LOG.info("✓ Function with parameters executed successfully");
    }

    /**
     * Test: Function with multiple parameters.
     * 
     * XML:
     * <function name="concat">
     *   <def var="a"><call-param name="a"/></def>
     *   <def var="b"><call-param name="b"/></def>
     *   <template>${a}${b}</template>
     * </function>
     * <def var="result">
     *   <call name="concat\">
     *     <call-param name="a">Hello </call-param>
     *     <call-param name="b">World</call-param>
     *   </call>
     * </def>
     * 
     * Expected:
     * - result variable should contain "Hello World"
     */
    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testFunctionWithMultipleParameters() throws Exception {
        LOG.info("Testing function with multiple parameters");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"concat\">\n" +
            "    <def var=\"a\"><call-param name=\"a\"/></def>\n" +
            "    <def var=\"b\"><call-param name=\"b\"/></def>\n" +
            "    <template>${a}${b}</template>\n" +
            "  </function>\n" +
            "  <def var=\"result\">\n" +
            "    <call name=\"concat\">\n" +
            "      <call-param name=\"a\">Hello </call-param>\n" +
            "      <call-param name=\"b\">World</call-param>\n" +
            "    </call>\n" +
            "  </def>\n" +
            "</config>";
        
        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertNotNull(ctx, "Context should not be null");
        
        // Check that result variable contains the concatenated result
        Variable result = ctx.getVar("result");
        assertNotNull(result, "Result variable should exist");
        assertFalse(result instanceof EmptyVariable, "Result should not be empty");
        assertEquals(result.toString(), "Hello World", "Result should contain 'Hello World'");
        
        LOG.info("✓ Function with multiple parameters executed successfully");
    }

    /**
     * Test: Function called multiple times.
     * 
     * XML:
     * <function name="greet">
     *   <def var="name"><call-param name="name"/></def>
     *   <template>Hello ${name}</template>
     * </function>
     * <def var="result1">
     *   <call name="greet\">
     *     <call-param name="name">Alice</call-param>
     *   </call>
     * </def>
     * <def var="result2">
     *   <call name="greet\">
     *     <call-param name="name">Bob</call-param>
     *   </call>
     * </def>
     * 
     * Expected:
     * - result1 should contain "Hello Alice"
     * - result2 should contain "Hello Bob"
     */
    @Test(groups = {"integration", "function", "call", "multiple-calls"})
    public void testFunctionCalledMultipleTimes() throws Exception {
        LOG.info("Testing function called multiple times");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"greet\">\n" +
            "    <def var=\"name\"><call-param name=\"name\"/></def>\n" +
            "    <template>Hello ${name}</template>\n" +
            "  </function>\n" +
            "  <def var=\"result1\">\n" +
            "    <call name=\"greet\">\n" +
            "      <call-param name=\"name\">Alice</call-param>\n" +
            "    </call>\n" +
            "  </def>\n" +
            "  <def var=\"result2\">\n" +
            "    <call name=\"greet\">\n" +
            "      <call-param name=\"name\">Bob</call-param>\n" +
            "    </call>\n" +
            "  </def>\n" +
            "</config>";
        
        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertNotNull(ctx, "Context should not be null");
        
        // Check first call
        Variable result1 = ctx.getVar("result1");
        assertNotNull(result1, "Result1 variable should exist");
        assertEquals(result1.toString(), "Hello Alice", "Result1 should contain 'Hello Alice'");
        
        // Check second call
        Variable result2 = ctx.getVar("result2");
        assertNotNull(result2, "Result2 variable should exist");
        assertEquals(result2.toString(), "Hello Bob", "Result2 should contain 'Hello Bob'");
        
        LOG.info("✓ Function called multiple times executed successfully");
    }

    /**
     * Test: Function that doesn't exist should fail gracefully.
     * 
     * XML:
     * <def var="result">
     *   <call name="nonExistentFunction"/>
     * </def>
     * 
     * Expected:
     * - Should throw exception or return EmptyVariable
     */
    @Test(groups = {"integration", "function", "call", "validation"})
    public void testBlankFunctionNameIsRejectedDuringInitialization() throws Exception {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                "call", "http://org.webharvest/schema/2.1/core", "call");
        configuration.setProperty("name", " ");

        try {
            new CallPlugin().initialize(configuration);
            fail("A blank function name must be rejected during initialization");
        } catch (PluginValidationException expected) {
            assertEquals(expected.getMessage(), "Name attribute is required");
        }
    }

    @Test(groups = {"integration", "function", "call", "error-handling"})
    public void testCallWithoutConfigurationTreeReturnsExactEmptyValue() throws Exception {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                "call", "http://org.webharvest/schema/2.1/core", "call");
        configuration.setProperty("name", "missingTree");
        CallPlugin plugin = new CallPlugin();
        plugin.initialize(configuration);

        Variable result = plugin.execute(new ScraperContext());

        assertNotNull(result, "A call without a configuration tree must return a value");
        assertEquals(result.toString(), "",
                "A call without a configuration tree must return the exact empty value");
    }

    @Test(groups = {"integration", "function", "call", "error-handling"})
    public void testCallNonExistentFunction() throws Exception {
        LOG.info("Testing call to non-existent function");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <def var=\"result\">\n" +
            "    <call name=\"nonExistentFunction\"/>\n" +
            "  </def>\n" +
            "</config>";
        
        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");
        assertNotNull(result, "CallPlugin should define the result variable");
        assertEquals(result.toString(), "",
                "A non-existent function must resolve to the exact empty return value");
        
        LOG.info("✓ Call to non-existent function handled");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testFunctionWithMultipleXPathResultsReturnsLastNonEmptyItem() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"lastItem\">\n" +
            "    <xpath expression=\"//item/text()\">\n" +
            "      <template><![CDATA[<root><item>first</item><item>last</item></root>]]></template>\n" +
            "    </xpath>\n" +
            "  </function>\n" +
            "  <def var=\"result\"><call name=\"lastItem\"/></def>\n" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");

        assertNotNull(result, "The call result variable should exist");
        assertEquals(result.toString(), "last",
                "CallPlugin should normalize a multi-item ListVariable to its last non-empty item");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testFunctionWithNoXPathMatchesReturnsEmptyVariable() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"noMatch\">\n" +
            "    <xpath expression=\"//missing/text()\">\n" +
            "      <template><![CDATA[<root><item>present</item></root>]]></template>\n" +
            "    </xpath>\n" +
            "  </function>\n" +
            "  <def var=\"result\"><call name=\"noMatch\"/></def>\n" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");

        assertNotNull(result, "The call result variable should exist");
        assertEquals(result.toString(), "",
                "An empty XPath result must remain the exact empty function result");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testFunctionNormalizesBracketedTemplateReturnValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"bracketed\"><template>Hello [Alice] [Bob]</template></function>\n" +
            "  <def var=\"result\"><call name=\"bracketed\"/></def>\n" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");

        assertNotNull(result, "The call result variable should exist");
        assertEquals(result.toString(), "Hello Alice Bob",
                "Bracketed template fragments should be normalized to readable text");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testFunctionNormalizesSingleItemListWrappedInNodeVariable() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"singleItem\">\n" +
            "    <xpath expression=\"//item/text()\">\n" +
            "      <template><![CDATA[<root><item>only</item></root>]]></template>\n" +
            "    </xpath>\n" +
            "  </function>\n" +
            "  <def var=\"result\"><call name=\"singleItem\"/></def>\n" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");
        assertNotNull(result);
        assertEquals(result.toString(), "only",
                "A single-item list return must unwrap to the item value");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testFunctionNormalizesNestedBracketedListString() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"nestedBrackets\"><template>[[alpha]]</template></function>\n" +
            "  <def var=\"result\"><call name=\"nestedBrackets\"/></def>\n" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");
        assertNotNull(result);
        assertEquals(result.toString().trim(), "alpha",
                "Nested bracket wrappers in returned text must be stripped");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testExplicitEmptyReturnOverridesEarlierBodyValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">\n" +
            "  <function name=\"explicitEmpty\">\n" +
            "    <template>body value must not be returned</template>\n" +
            "    <return>\n" +
            "      <xpath expression=\"//missing/text()\"><template><![CDATA[<root/>]]></template></xpath>\n" +
            "    </return>\n" +
            "  </function>\n" +
            "  <def var=\"result\"><call name=\"explicitEmpty\"/></def>\n" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");

        assertNotNull(result, "The call result variable should exist");
        assertEquals(result.toString(), "",
                "An explicit empty return must override an earlier body expression with an exact empty value");
    }

    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testDuplicateExactCallParameterNameUsesLastXmlValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"value\"><call-param name=\"value\"/></def>" +
            "    <template>${value}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"echo\">" +
            "    <call-param name=\"value\">first</call-param>" +
            "    <call-param name=\"value\">second</call-param>" +
            "  </call></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "second",
                "Duplicate exact names are replaced by the later XML child during collection");
    }

    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testParameterNamesDifferingOnlyByInitialCaseShareCurrentBinding() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"readBoth\">" +
            "    <def var=\"lower\"><call-param name=\"foo\"/></def>" +
            "    <def var=\"upper\"><call-param name=\"Foo\"/></def>" +
            "    <template>${lower}|${upper}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"readBoth\">" +
            "    <call-param name=\"foo\">lower-value</call-param>" +
            "  </call></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        String[] values = ctx.getVar("result").toString().trim().split("\\|", -1);
        values[0] = values[0].trim();
        values[1] = values[1].trim();
        assertEquals(values.length, 2, "Both parameter reads must produce a result");
        assertEquals(values[0], values[1],
                "Names differing only by initial case currently resolve through the same callParam binding");
        assertEquals(values[0], "lower-value",
                "The lowercase parameter read must resolve to the one supplied binding");
        assertEquals(values[1], "lower-value",
                "The uppercase-initial parameter read must resolve to that same binding");
    }

    @Test(groups = {"integration", "function", "call", "multiple-calls"})
    public void testNestedCallsKeepSameNamedParametersIsolated() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"value\"><call-param name=\"value\"/></def>" +
            "    <template>${value}</template>" +
            "  </function>" +
            "  <function name=\"outer\">" +
            "    <def var=\"first\"><call name=\"echo\"><call-param name=\"value\">inner-one</call-param></call></def>" +
            "    <def var=\"second\"><call name=\"echo\"><call-param name=\"value\">inner-two</call-param></call></def>" +
            "    <template>${first}|${second}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"outer\"/></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        String[] values = ctx.getVar("result").toString().split("\\|", -1);
        assertEquals(values.length, 2, "Both nested invocations must produce a result");
        assertEquals(values[0].trim(), "inner-one",
                "The first nested invocation must retain its own parameter");
        assertEquals(values[1].trim(), "inner-two",
                "The second nested invocation must not reuse the first invocation's parameter");
    }

    @Test(groups = {"integration", "function", "call", "lookup"})
    public void testFunctionLookupFindsFunctionNestedInAnotherFunction() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"outer\">" +
            "    <function name=\"nestedEcho\">" +
            "      <def var=\"value\"><call-param name=\"value\"/></def>" +
            "      <template>${value}</template>" +
            "    </function>" +
            "    <def var=\"result\"><call name=\"nestedEcho\"><call-param name=\"value\">nested-value</call-param></call></def>" +
            "    <template>${result}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"outer\"/></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "nested-value",
                "Function lookup must recurse through nested configuration-tree children");
    }

    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testCallParamWithoutNameIsIgnoredAndFunctionReceivesEmptyValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"value\"><call-param name=\"value\"/></def>" +
            "    <template>${value}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"echo\"><call-param>ignored</call-param></call></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        Variable result = ctx.getVar("result");
        assertNotNull(result, "The call result variable should be present");
        assertEquals(result.toString(), "",
                "A call-param child without a name is ignored, leaving the requested value exactly empty");
    }


    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testCallWithoutCallParamChildrenProvidesEmptyParameterValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"value\"><call-param name=\"value\"/></def>" +
            "    <template>${value}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"echo\"/></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "",
                "A call with zero call-param children must supply an exact empty parameter value");
    }

    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testCallParamWithEmptyBodyProvidesExactEmptyValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"value\"><call-param name=\"value\"/></def>" +
            "    <template>${value}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"echo\"><call-param name=\"value\"></call-param></call></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "",
                "A named call-param with an empty body must supply an exact empty value");
    }

    @Test(groups = {"integration", "function", "call", "parameters"})
    public void testCallParamWithEmptyNameIsIgnored() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"value\"><call-param name=\"value\"/></def>" +
            "    <template>${value}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"echo\">" +
            "    <call-param name=\"\">ignored</call-param>" +
            "    <call-param name=\"value\">valid</call-param>" +
            "  </call></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "valid",
                "A call-param with an empty name must be ignored without affecting a valid parameter");
    }

    @Test(groups = {"integration", "function", "call", "validation"})
    public void testCallWithoutNameAttributeIsRejectedThroughXmlRuntime() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <def var=\"result\"><call/></def>" +
            "</config>";

        assertCallXmlValidationFails(xml);
    }

    @Test(groups = {"integration", "function", "call", "validation"})
    public void testCallWithEmptyNameAttributeIsRejectedThroughXmlRuntime() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <def var=\"result\"><call name=\"\"/></def>" +
            "</config>";

        assertCallXmlValidationFails(xml);
    }

    @Test(groups = {"integration", "function", "call", "validation"})
    public void testCallNameResolvedFromEmptyVariableReturnsExactEmptyValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <def var=\"emptyName\"><template></template></def>" +
            "  <def var=\"result\"><call name=\"${emptyName}\"/></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertNotNull(ctx.getVar("result"), "The call result variable must be present");
        assertEquals(ctx.getVar("result").toString(), "",
                "A function name that evaluates to empty must produce the exact empty result");
    }

    @Test(groups = {"integration", "function", "call", "scope"})
    public void testCallParametersAndFunctionLocalsRemainInInvocationScope() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"echo\">" +
            "    <def var=\"localValue\"><call-param name=\"value\"/></def>" +
            "    <template>${localValue}</template>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"echo\"><call-param name=\"value\">inside</call-param></call></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "inside",
                "The function must receive its invocation parameter");
        assertNull(ctx.getVar("localValue"),
                "A local variable defined inside the function must not leak into the caller scope");
        assertNull(ctx.getVar("callParamValue"),
                "The invocation parameter binding must not leak into the caller scope");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testExplicitNonEmptyReturnOverridesEarlierBodyValue() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"explicitValue\">" +
            "    <template>body value must not be returned</template>" +
            "    <return><template>explicit return value</template></return>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"explicitValue\"/></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "explicit return value",
                "An explicit non-empty return must override the earlier body expression");
    }

    @Test(groups = {"integration", "function", "call", "return-normalization"})
    public void testFunctionNormalizesNestedListReturnToLastNonEmptyItem() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\" charset=\"UTF-8\">" +
            "  <function name=\"nestedList\">" +
            "    <list>" +
            "      <list><template>first</template><template>second</template></list>" +
            "      <list/>" +
            "    </list>" +
            "  </function>" +
            "  <def var=\"result\"><call name=\"nestedList\"/></def>" +
            "</config>";

        DynamicScopeContext ctx = executeXmlStringFromTest(xml);
        assertEquals(ctx.getVar("result").toString(), "second",
                "Nested public ListPlugin results must normalize to the last non-empty item");
    }

    private void assertCallXmlValidationFails(String xml) throws Exception {
        try {
            executeXmlStringFromTest(xml);
            fail("A call without a non-empty name must fail XML/runtime validation");
        } catch (Exception expected) {
            Throwable cause = expected;
            while (cause != null && !(cause instanceof PluginValidationException)) {
                cause = cause.getCause();
            }
            assertNotNull(cause, "The XML/runtime failure must preserve PluginValidationException");
            assertEquals(cause.getMessage(), "Name attribute is required",
                    "The invalid call name must have the deterministic validation message");
        }
    }

    /**
     * Helper method to execute XML string directly.
     */
    protected DynamicScopeContext executeXmlStringFromTest(String xml) throws Exception {
        // Create a temporary file in target/ directory
        java.io.File targetDir = new java.io.File("target");
        targetDir.mkdirs();
        java.nio.file.Path tempFile = java.nio.file.Paths.get(targetDir.getAbsolutePath(), 
            "test-function-" + System.currentTimeMillis() + ".xml");
        
        try {
            java.nio.file.Files.write(tempFile, xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return executeXmlConfig(tempFile.toString());
        } finally {
            // Cleanup will be handled by tearDown if file is added to outputFilesToCleanup
            // For now, we'll delete immediately
            try {
                java.nio.file.Files.deleteIfExists(tempFile);
            } catch (Exception e) {
                // Ignore cleanup errors
            }
        }
    }
}

