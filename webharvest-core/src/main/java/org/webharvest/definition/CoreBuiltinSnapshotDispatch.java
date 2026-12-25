/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.definition;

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
import org.webharvest.plugin.spi.CoreBuiltinDescriptorCatalog;
import org.webharvest.plugin.spi.CoreBuiltinShadowXmlNameResolver;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Builds Core XML dispatch mappings from the authoritative built-in descriptor snapshot.
 *
 * <p>XML local names and aliases are read from {@link ImmutablePluginDescriptorRegistry}.
 * Implementation classes remain bound by logical plugin identity because the
 * descriptor catalog is data-only. Lookup fails closed when a snapshot name
 * cannot be bound to exactly one built-in class.</p>
 */
public final class CoreBuiltinSnapshotDispatch {

    private CoreBuiltinSnapshotDispatch() {
    }

    /**
     * Builds the Core dispatch mapping set from the published built-in snapshot.
     *
     * @return builder containing every snapshot XML name and alias
     * @throws IllegalStateException if the snapshot cannot be published or bound
     */
    public static ImmutablePluginDispatchGeneration.Builder builder() {
        ImmutablePluginDescriptorRegistry.Snapshot snapshot =
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog().snapshot();
        Map<String, Class<? extends Plugin>> classesByPluginId = builtInPluginClasses();
        ImmutablePluginDispatchGeneration.Builder builder =
                ImmutablePluginDispatchGeneration.builder();
        Set<String> registeredNames = new LinkedHashSet<>();
        Set<String> boundPluginIds = new LinkedHashSet<>();

        for (PluginDescriptorProjection.ProjectedComponent component
                : snapshot.projection().components()) {
            Class<? extends Plugin> pluginClass = classesByPluginId.get(component.pluginId());
            if (pluginClass == null) {
                throw new IllegalStateException(
                        "No built-in class binding for snapshot plugin " + component.pluginId());
            }
            boundPluginIds.add(component.pluginId());
            putName(builder, registeredNames, component.xmlName(), pluginClass);
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                putName(builder, registeredNames, alias, pluginClass);
            }
        }

        if (!boundPluginIds.equals(classesByPluginId.keySet())) {
            throw new IllegalStateException(
                    "Built-in class bindings do not match snapshot plugin identities");
        }
        if (registeredNames.size() != CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT) {
            throw new IllegalStateException(
                    "Snapshot dispatch registered " + registeredNames.size()
                            + " names; expected "
                            + CoreBuiltinDescriptorCatalog.DISPATCH_NAME_COUNT);
        }
        return builder;
    }

    private static void putName(
            ImmutablePluginDispatchGeneration.Builder builder,
            Set<String> registeredNames,
            PluginProviderDescriptor.XmlName xmlName,
            Class<? extends Plugin> pluginClass) {
        String localName = xmlName.localName();
        if (!registeredNames.add(localName)) {
            throw new IllegalStateException("Duplicate snapshot XML name " + localName);
        }
        builder.put(localName, pluginClass);
    }

    private static Map<String, Class<? extends Plugin>> builtInPluginClasses() {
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
        return Map.copyOf(classes);
    }
}
