package org.webharvest.definition;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.BodyProcessorPlugin;
import org.webharvest.plugin.core.CallParamPlugin;
import org.webharvest.plugin.core.CallPlugin;
import org.webharvest.plugin.core.CasePlugin;
import org.webharvest.plugin.core.CatchPlugin;
import org.webharvest.plugin.core.ConstantPlugin;
import org.webharvest.plugin.core.DefPlugin;
import org.webharvest.plugin.core.ElsePlugin;
import org.webharvest.plugin.core.EmptyPlugin;
import org.webharvest.plugin.core.ExitPlugin;
import org.webharvest.plugin.core.FilePlugin;
import org.webharvest.plugin.core.FunctionPlugin;
import org.webharvest.plugin.core.GetVarPlugin;
import org.webharvest.plugin.core.HtmlToXmlPlugin;
import org.webharvest.plugin.core.HttpHeaderPlugin;
import org.webharvest.plugin.core.HttpParamPlugin;
import org.webharvest.plugin.core.HttpPlugin;
import org.webharvest.plugin.core.IfPlugin;
import org.webharvest.plugin.core.IncludePlugin;
import org.webharvest.plugin.core.JsonToXmlPlugin;
import org.webharvest.plugin.core.ListPlugin;
import org.webharvest.plugin.core.LogPlugin;
import org.webharvest.plugin.core.LoopPlugin;
import org.webharvest.plugin.core.RegexpPatternPlugin;
import org.webharvest.plugin.core.RegexpPlugin;
import org.webharvest.plugin.core.RegexpResultPlugin;
import org.webharvest.plugin.core.RegexpSourcePlugin;
import org.webharvest.plugin.core.ReturnPlugin;
import org.webharvest.plugin.core.ScriptPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.core.SleepPlugin;
import org.webharvest.plugin.core.StylesheetPlugin;
import org.webharvest.plugin.core.TemplatePlugin;
import org.webharvest.plugin.core.TextPlugin;
import org.webharvest.plugin.core.TokenizePlugin;
import org.webharvest.plugin.core.TryPlugin;
import org.webharvest.plugin.core.WhilePlugin;
import org.webharvest.plugin.core.XMLPlugin;
import org.webharvest.plugin.core.XQExpressionPlugin;
import org.webharvest.plugin.core.XQParamPlugin;
import org.webharvest.plugin.core.XQueryPlugin;
import org.webharvest.plugin.core.XmlToJsonPlugin;
import org.webharvest.plugin.core.XPathPlugin;
import org.webharvest.plugin.core.XsltPlugin;
import org.webharvest.plugin.core.ValueOfPlugin;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/**
 * Exhaustive contract for the XML element names registered by the default Core runtime.
 *
 * <p>This intentionally verifies the executable registrar, not the separate metadata
 * scanner/catalog. The expected set includes historical variable aliases, the legacy {@code set-var} alias,
 * and historical {@code body}/{@code then} wrappers.</p>
 */
public class CorePluginsRegistrarContractTest {

    @BeforeMethod
    public void setUp() {
        CorePluginsRegistrar.reset();
        CorePluginsRegistrar.registerCorePlugins();
    }

    @AfterMethod
    public void tearDown() {
        CorePluginsRegistrar.reset();
    }

    @Test
    public void registersExactlyTheExpectedCoreXmlMappings() {
        Map<String, Class<? extends Plugin>> expected = expectedMappings();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();

        assertEquals(expected.size(), 49, "The reviewed Core XML mapping baseline contains 49 entries");
        Set<String> registeredNames = registry.getRegisteredElementNames();
        assertTrue(registeredNames.equals(expected.keySet()),
                "The default registrar must register exactly the reviewed XML element names");

        for (Map.Entry<String, Class<? extends Plugin>> mapping : expected.entrySet()) {
            assertEquals(registry.getPluginClass(mapping.getKey()), mapping.getValue(),
                    "Unexpected implementation registered for XML element <" + mapping.getKey() + ">");
        }
    }

    private Map<String, Class<? extends Plugin>> expectedMappings() {
        Map<String, Class<? extends Plugin>> mappings = new LinkedHashMap<>();
        mappings.put("body", BodyProcessorPlugin.class);
        mappings.put("call", CallPlugin.class);
        mappings.put("call-param", CallParamPlugin.class);
        mappings.put("case", CasePlugin.class);
        mappings.put("catch", CatchPlugin.class);
        mappings.put("constant", ConstantPlugin.class);
        mappings.put("def", DefPlugin.class);
        mappings.put("var-def", DefPlugin.class);
        mappings.put("var", GetVarPlugin.class);
        mappings.put("set", SetVarPlugin.class);
        mappings.put("else", ElsePlugin.class);
        mappings.put("empty", EmptyPlugin.class);
        mappings.put("exit", ExitPlugin.class);
        mappings.put("file", FilePlugin.class);
        mappings.put("function", FunctionPlugin.class);
        mappings.put("get", GetVarPlugin.class);
        mappings.put("html-to-xml", HtmlToXmlPlugin.class);
        mappings.put("http", HttpPlugin.class);
        mappings.put("http-header", HttpHeaderPlugin.class);
        mappings.put("http-param", HttpParamPlugin.class);
        mappings.put("if", IfPlugin.class);
        mappings.put("include", IncludePlugin.class);
        mappings.put("json-to-xml", JsonToXmlPlugin.class);
        mappings.put("loop", LoopPlugin.class);
        mappings.put("regexp", RegexpPlugin.class);
        mappings.put("regexp-pattern", RegexpPatternPlugin.class);
        mappings.put("regexp-result", RegexpResultPlugin.class);
        mappings.put("regexp-source", RegexpSourcePlugin.class);
        mappings.put("return", ReturnPlugin.class);
        mappings.put("script", ScriptPlugin.class);
        mappings.put("list", ListPlugin.class);
        mappings.put("log", LogPlugin.class);
        mappings.put("value-of", ValueOfPlugin.class);
        mappings.put("xml", XMLPlugin.class);
        mappings.put("set-var", SetVarPlugin.class);
        mappings.put("sleep", SleepPlugin.class);
        mappings.put("stylesheet", StylesheetPlugin.class);
        mappings.put("template", TemplatePlugin.class);
        mappings.put("text", TextPlugin.class);
        mappings.put("then", BodyProcessorPlugin.class);
        mappings.put("tokenize", TokenizePlugin.class);
        mappings.put("try", TryPlugin.class);
        mappings.put("while", WhilePlugin.class);
        mappings.put("xml-to-json", XmlToJsonPlugin.class);
        mappings.put("xpath", XPathPlugin.class);
        mappings.put("xquery", XQueryPlugin.class);
        mappings.put("xq-expression", XQExpressionPlugin.class);
        mappings.put("xq-param", XQParamPlugin.class);
        mappings.put("xslt", XsltPlugin.class);
        return Collections.unmodifiableMap(mappings);
    }

    @Test
    public void preservesHistoricalVariableAndBodyWrapperMappings() {
        CorePluginRegistry registry = CorePluginRegistry.getInstance();

        assertEquals(registry.getPluginClass("var-def"), DefPlugin.class);
        assertEquals(registry.getPluginClass("var"), GetVarPlugin.class);
        assertEquals(registry.getPluginClass("set-var"), SetVarPlugin.class);
        assertEquals(registry.getPluginClass("set"), SetVarPlugin.class);
        assertEquals(registry.getPluginClass("body"), BodyProcessorPlugin.class);
        assertEquals(registry.getPluginClass("then"), BodyProcessorPlugin.class);
    }
}
