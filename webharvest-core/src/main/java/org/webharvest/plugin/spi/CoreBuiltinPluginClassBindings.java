package org.webharvest.plugin.spi;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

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
import org.webharvest.plugin.core.ValueOfPlugin;
import org.webharvest.plugin.core.WhilePlugin;
import org.webharvest.plugin.core.XMLPlugin;
import org.webharvest.plugin.core.XQExpressionPlugin;
import org.webharvest.plugin.core.XQParamPlugin;
import org.webharvest.plugin.core.XPathPlugin;
import org.webharvest.plugin.core.XQueryPlugin;
import org.webharvest.plugin.core.XmlToJsonPlugin;
import org.webharvest.plugin.core.XsltPlugin;

/**
 * Authoritative built-in plugin identity to implementation class bindings for Core dispatch.
 *
 * <p>XML names and aliases are declared by {@link CoreBuiltinDescriptorCatalog}. This class is
 * the sole authoritative source for mapping logical plugin identity to implementation
 * classes. It does not load classes beyond resolving their {@code Class} tokens.</p>
 */
public final class CoreBuiltinPluginClassBindings {

    private static final Map<String, Class<? extends Plugin>> CLASSES_BY_PLUGIN_ID =
            Map.copyOf(bindings());

    private CoreBuiltinPluginClassBindings() {
    }

    /**
     * Returns the immutable built-in plugin identity to implementation class map.
     *
     * @return map keyed by logical plugin identity in catalog declaration order
     */
    public static Map<String, Class<? extends Plugin>> classesByPluginId() {
        return CLASSES_BY_PLUGIN_ID;
    }

    /**
     * Verifies that bindings cover exactly the plugin identities declared by the built-in catalog.
     *
     * @throws IllegalStateException when bindings and catalog identities diverge
     */
    public static void verifyMatchesCatalog() {
        Set<String> catalogIds = new LinkedHashSet<>();
        for (PluginProviderDescriptor.Component component
                : CoreBuiltinDescriptorCatalog.descriptor().components()) {
            catalogIds.add(component.pluginId());
        }
        if (!catalogIds.equals(CLASSES_BY_PLUGIN_ID.keySet())) {
            throw new IllegalStateException(
                    "Built-in class bindings do not match catalog plugin identities");
        }
    }

    private static Map<String, Class<? extends Plugin>> bindings() {
        Map<String, Class<? extends Plugin>> classes = new LinkedHashMap<>();
        classes.put("core.body", BodyProcessorPlugin.class);
        classes.put("core.call", CallPlugin.class);
        classes.put("core.call-param", CallParamPlugin.class);
        classes.put("core.case", CasePlugin.class);
        classes.put("core.catch", CatchPlugin.class);
        classes.put("core.constant", ConstantPlugin.class);
        classes.put("core.def", DefPlugin.class);
        classes.put("core.get", GetVarPlugin.class);
        classes.put("core.else", ElsePlugin.class);
        classes.put("core.empty", EmptyPlugin.class);
        classes.put("core.exit", ExitPlugin.class);
        classes.put("core.file", FilePlugin.class);
        classes.put("core.function", FunctionPlugin.class);
        classes.put("core.html-to-xml", HtmlToXmlPlugin.class);
        classes.put("core.http", HttpPlugin.class);
        classes.put("core.http-header", HttpHeaderPlugin.class);
        classes.put("core.http-param", HttpParamPlugin.class);
        classes.put("core.if", IfPlugin.class);
        classes.put("core.include", IncludePlugin.class);
        classes.put("core.json-to-xml", JsonToXmlPlugin.class);
        classes.put("core.loop", LoopPlugin.class);
        classes.put("core.regexp", RegexpPlugin.class);
        classes.put("core.regexp-pattern", RegexpPatternPlugin.class);
        classes.put("core.regexp-result", RegexpResultPlugin.class);
        classes.put("core.regexp-source", RegexpSourcePlugin.class);
        classes.put("core.return", ReturnPlugin.class);
        classes.put("core.script", ScriptPlugin.class);
        classes.put("core.list", ListPlugin.class);
        classes.put("core.log", LogPlugin.class);
        classes.put("core.value-of", ValueOfPlugin.class);
        classes.put("core.xml", XMLPlugin.class);
        classes.put("core.set-var", SetVarPlugin.class);
        classes.put("core.sleep", SleepPlugin.class);
        classes.put("core.stylesheet", StylesheetPlugin.class);
        classes.put("core.template", TemplatePlugin.class);
        classes.put("core.text", TextPlugin.class);
        classes.put("core.tokenize", TokenizePlugin.class);
        classes.put("core.try", TryPlugin.class);
        classes.put("core.while", WhilePlugin.class);
        classes.put("core.xml-to-json", XmlToJsonPlugin.class);
        classes.put("core.xpath", XPathPlugin.class);
        classes.put("core.xquery", XQueryPlugin.class);
        classes.put("core.xq-expression", XQExpressionPlugin.class);
        classes.put("core.xq-param", XQParamPlugin.class);
        classes.put("core.xslt", XsltPlugin.class);
        verifyCatalogCoverage(classes.keySet());
        return classes;
    }

    private static void verifyCatalogCoverage(Set<String> bindingIds) {
        Set<String> catalogIds = new LinkedHashSet<>();
        for (PluginProviderDescriptor.Component component
                : CoreBuiltinDescriptorCatalog.descriptor().components()) {
            catalogIds.add(component.pluginId());
        }
        if (!catalogIds.equals(bindingIds)) {
            throw new IllegalStateException(
                    "Built-in class bindings do not match catalog plugin identities at load time");
        }
    }
}