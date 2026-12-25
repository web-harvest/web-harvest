/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.definition;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import org.webharvest.plugin.spi.CoreBuiltinShadowDispatchAdapter;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Manually registers core plugins as one immutable dispatch generation.
 *
 * <p>v2.2.x ULTRA-LEAN architecture: replaces CorePluginsPostProcessor. Bootstrap
 * builds the complete 49-entry mapping set, then publishes it atomically so
 * concurrent readers never observe a partially registered core set.</p>
 *
 * @author Robert Bala
 * @since 2.2.0
 */
public class CorePluginsRegistrar {

    private static final Logger LOG = LoggerFactory.getLogger(CorePluginsRegistrar.class);
    private static boolean initialized = false;

    private CorePluginsRegistrar() {
    }

    /**
     * Builds the approved 49-entry core XML dispatch mapping set without publishing it.
     *
     * <p>Callers that own a runtime instance should finish the builder with
     * {@link ImmutablePluginDispatchGeneration.Builder#buildForRuntime(String)} so the
     * generation identity is scoped to that runtime. The legacy process-global
     * bootstrap path continues to use {@link #registerCorePlugins()}.</p>
     *
     * @return builder containing the canonical core element → plugin class mappings
     */
    public static ImmutablePluginDispatchGeneration.Builder coreDispatchBuilder() {
        return ImmutablePluginDispatchGeneration.builder()
            .put("call", CallPlugin.class)
            .put("call-param", CallParamPlugin.class)
            .put("case", CasePlugin.class)
            .put("catch", CatchPlugin.class)
            // Historical XML structural wrappers execute their nested body unchanged.
            .put("body", BodyProcessorPlugin.class)
            .put("then", BodyProcessorPlugin.class)
            .put("constant", ConstantPlugin.class)
            .put("def", DefPlugin.class)
            // Historical XML variable spellings retain their distinct operations.
            .put("var-def", DefPlugin.class)
            .put("var", GetVarPlugin.class)
            .put("set", SetVarPlugin.class)
            .put("else", ElsePlugin.class)
            .put("empty", EmptyPlugin.class)
            .put("exit", ExitPlugin.class)
            .put("file", FilePlugin.class)
            .put("function", FunctionPlugin.class)
            .put("get", GetVarPlugin.class)
            .put("html-to-xml", HtmlToXmlPlugin.class)
            .put("http", HttpPlugin.class)
            .put("http-header", HttpHeaderPlugin.class)
            .put("http-param", HttpParamPlugin.class)
            .put("if", IfPlugin.class)
            .put("include", IncludePlugin.class)
            .put("json-to-xml", JsonToXmlPlugin.class)
            .put("loop", LoopPlugin.class)
            .put("regexp", RegexpPlugin.class)
            .put("regexp-pattern", RegexpPatternPlugin.class)
            .put("regexp-result", RegexpResultPlugin.class)
            .put("regexp-source", RegexpSourcePlugin.class)
            .put("return", ReturnPlugin.class)
            .put("script", ScriptPlugin.class)
            .put("list", ListPlugin.class)
            .put("log", LogPlugin.class)
            .put("value-of", ValueOfPlugin.class)
            .put("xml", XMLPlugin.class)
            // Legacy XML compatibility: keep <set-var> available alongside <def>
            .put("set-var", SetVarPlugin.class)
            .put("sleep", SleepPlugin.class)
            .put("stylesheet", StylesheetPlugin.class)
            .put("template", TemplatePlugin.class)
            .put("text", TextPlugin.class)
            .put("tokenize", TokenizePlugin.class)
            .put("try", TryPlugin.class)
            .put("while", WhilePlugin.class)
            .put("xml-to-json", XmlToJsonPlugin.class)
            .put("xpath", XPathPlugin.class)
            .put("xquery", XQueryPlugin.class)
            .put("xq-expression", XQExpressionPlugin.class)
            .put("xq-param", XQParamPlugin.class)
            .put("xslt", XsltPlugin.class);
    }

    /**
     * Registers all core plugins as one published immutable generation.
     */
    public static synchronized void registerCorePlugins() {
        if (initialized) {
            LOG.debug("Core plugins already registered");
            return;
        }

        LOG.info("Registering core plugins...");

        ImmutablePluginDispatchGeneration generation = coreDispatchBuilder().build();
        CoreBuiltinShadowDispatchAdapter.fromBuiltInCatalog().verifyOrThrow(generation);

        CorePluginRegistry.getInstance().publish(generation);

        LOG.info("Registered 49 core plugins (including historical variable aliases, body wrappers, and legacy "
                + "set-var compatibility alias) as generation {}", generation.getGenerationId());
        initialized = true;
    }

    /**
     * Resets the initialized flag and clears the published generation (for testing).
     */
    public static synchronized void reset() {
        initialized = false;
        CorePluginRegistry.getInstance().clear();
        LOG.info("Core plugins registry reset");
    }
}
