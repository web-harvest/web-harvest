/*
 Copyright (c) 2006-2026 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */
package org.webharvest.runtime;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
import org.webharvest.plugin.PluginBodyExecutor;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Executes the root {@code <config>} element without relying on the legacy ConfigPlugin.
 * Responsible for applying runtime settings (charset, scripting language) and
 * delegating execution of child plugins using {@link PluginBodyExecutor}.
 *
 * <p>When constructed with a {@link RuntimePluginFactory}, nested children are
 * created through that same factory. The no-argument constructor remains a
 * legacy compatibility adapter.</p>
 */
class RootConfigurationExecutor {

    private static final Logger LOGGER = LoggerFactory.getLogger(RootConfigurationExecutor.class);

    private static final Set<String> ALLOWED_SCRIPT_LANGUAGES = Set.of("beanshell", "javascript", "groovy");

    private final PluginBodyExecutor bodyExecutor;

    /** Optional host construction adapter for legacy nested-plugin composition. */
    private final PluginConstructionPort pluginConstructionPort;

    /** Creates a legacy executor using the registry and reflective fallback. */
    RootConfigurationExecutor() {
        this(null, null);
    }

    /**
     * Creates an executor whose nested children use {@code pluginFactory}.
     *
     * @param pluginFactory runtime-owned factory shared with root construction
     */
    RootConfigurationExecutor(final RuntimePluginFactory pluginFactory) {
        this(new DefaultPluginBodyExecutor(pluginFactory), null);
    }

    /**
     * Creates an executor with an explicit body executor.
     *
     * @param bodyExecutor body executor used for config children
     */
    RootConfigurationExecutor(final PluginBodyExecutor providedBodyExecutor) {
        this(providedBodyExecutor, null);
    }

    /**
     * Creates an executor with explicit body execution and host plugin-construction adapters.
     *
     * @param providedBodyExecutor explicit body executor, or {@code null} for context-based fallback
     * @param pluginConstructionPort host-owned plugin construction adapter, or {@code null} for legacy fallback
     */
    RootConfigurationExecutor(final PluginBodyExecutor providedBodyExecutor,
                              final PluginConstructionPort pluginConstructionPort) {
        this.bodyExecutor = providedBodyExecutor;
        this.pluginConstructionPort = pluginConstructionPort;
    }

    void execute(final PluginConfigurationTree rootTree, final DynamicScopeContext context) throws InterruptedException {
        if (rootTree == null) {
            LOGGER.warn("Root configuration tree is null; nothing to execute");
            return;
        }

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Root tree has {} direct children", rootTree.getChildCount());
            for (final PluginConfigurationTree child : rootTree.getChildren()) {
                LOGGER.debug("Root child element: {}", child.getPluginElementName());
            }
        }

        final PluginConfiguration configuration = rootTree.getConfiguration();
        if (configuration == null) {
            LOGGER.warn("Root configuration is null; nothing to execute");
            return;
        }

        applyRuntimeSettings(configuration, context);
        ensureChildConfigurationConsistency(rootTree, configuration);
        LOGGER.debug("Root config children after sync: {}", configuration.getChildren().size());

        final PluginBodyExecutor executor;
        if (bodyExecutor != null) {
            executor = bodyExecutor;
        } else {
            executor = DefaultPluginBodyExecutor.forContext(context, pluginConstructionPort);
        }
        final Variable result = executor.executeBody(configuration, context);
        context.setLocalVar("configResult", result != null ? result : EmptyVariable.INSTANCE);
    }

    private void applyRuntimeSettings(final PluginConfiguration configuration, final DynamicScopeContext context) {
        String charsetName = configuration.getProperty("charset", "UTF-8");
        charsetName = charsetName.trim();

        if (!charsetName.isEmpty()) {
            charsetName = validateCharset(charsetName);
        } else {
            charsetName = "UTF-8";
        }

        context.setCharset(charsetName);
        LOGGER.debug("Root configuration charset set to {}", charsetName);

        String scriptLang = configuration.getProperty("scriptlang", "beanshell");
        scriptLang = scriptLang.trim().toLowerCase(Locale.ROOT);

        if (!ALLOWED_SCRIPT_LANGUAGES.contains(scriptLang)) {
            LOGGER.warn("Invalid scriptlang '{}' provided. Falling back to 'beanshell'", scriptLang);
            scriptLang = "beanshell";
        }

        ScriptingLanguage scriptingLanguage = ScriptingLanguage.recognize(scriptLang);
        if (scriptingLanguage == null) {
            scriptingLanguage = ScriptingLanguage.BEANSHELL;
        }

        context.setScriptingLanguage(scriptingLanguage);
        LOGGER.debug("Root configuration script language set to {}", scriptingLanguage);
    }

    private String validateCharset(final String charsetName) {
        try {
            Charset.forName(charsetName);
            return charsetName;
        } catch (IllegalArgumentException ex) {
            LOGGER.warn("Unsupported charset '{}' provided. Falling back to UTF-8", charsetName);
            return "UTF-8";
        }
    }

    private void ensureChildConfigurationConsistency(final PluginConfigurationTree rootTree,
                                                     final PluginConfiguration configuration) {
        if (!rootTree.hasChildren()) {
            LOGGER.debug("Root tree reports no children");
            return;
        }

        final List<PluginConfiguration> childConfigs = configuration.getChildren();
        if (childConfigs != null && !childConfigs.isEmpty()) {
            LOGGER.debug("Configuration already has {} children", childConfigs.size());
            return;
        }

        if (configuration instanceof org.webharvest.plugin.DefaultPluginConfiguration) {
            final List<PluginConfiguration> syncedChildren = new ArrayList<>();
            for (final PluginConfigurationTree childTree : rootTree.getChildren()) {
                syncedChildren.add(childTree.getConfiguration());
            }
            ((org.webharvest.plugin.DefaultPluginConfiguration) configuration).setChildren(syncedChildren);
            LOGGER.debug("Synchronized {} children into configuration", syncedChildren.size());
        }
    }
}
