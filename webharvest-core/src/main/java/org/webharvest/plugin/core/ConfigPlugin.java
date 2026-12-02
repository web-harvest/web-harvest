/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.core;

import org.webharvest.plugin.AbstractPlugin;
// REMOVED in v2.2.x - BodyContentProvider no longer exists
// import org.webharvest.plugin.BodyContentProvider;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.ioc.ScrapingScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Root configuration processor - top-level container for WebHarvest scrapers.
 *
 * <p>
 * The {@code &lt;config&gt;} element is the root of every WebHarvest configuration. It applies
 * global {@code charset} and {@code scriptlang} settings to the {@link DynamicScopeContext},
 * runs child processors in the <strong>current</strong> scope (no nested scope for body children),
 * and returns the aggregated body result. A {@code configResult} local variable is also stored
 * after execution.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Basic configuration</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core" charset="UTF-8"&gt;
 *   &lt;def var="baseUrl"&gt;https://example.com&lt;/def&gt;
 *   &lt;def var="response"&gt;
 *     &lt;http url="${baseUrl}/api/data"/&gt;
 *   &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Custom scripting language</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"
 *         charset="UTF-8"
 *         scriptlang="groovy"&gt;
 *   &lt;def var="apiKey"&gt;sk_live_abc123&lt;/def&gt;
 *   &lt;http url="https://api.example.com/data"&gt;
 *     &lt;http-header name="Authorization"&gt;Bearer ${apiKey}&lt;/http-header&gt;
 *   &lt;/http&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Attributes</h3>
 * <ul>
 *   <li><strong>charset</strong> (optional): Default character encoding (runtime default UTF-8 when omitted)</li>
 *   <li><strong>scriptlang</strong> (optional): beanshell, javascript, or groovy (runtime default beanshell when omitted)</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>All core processors must appear as children of {@code &lt;config&gt;}</li>
 *   <li>{@code &lt;def&gt;} - variable definition</li>
 *   <li>{@code &lt;http&gt;} - HTTP requests</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "config",
    description = "Config plugin that provides configuration functionality",
    version = "2.2.0",
    systemComponent = true,
    paletteComponent = false
)
@ScrapingScope
public class ConfigPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.ConfigPlugin");

    private static final PluginMetadata METADATA = new PluginMetadata() {
        /**
         * Returns the catalog identifier for this processor.
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "config";
        }

        /**
         * Returns the display name shown in tooling.
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Config Plugin";
        }

        /**
         * Returns the metadata schema version string.
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.2.0";
        }

        /**
         * Returns a summary of what this processor does at runtime.
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Config plugin that provides configuration functionality";
        }

        /**
         * Returns the documented author of this processor.
         * @return author name
         */
        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        /**
         * Returns the palette category for this core system component.
         * @return category label
         */
        @Override
        public String getCategory() {
            return "core";
        }

        /**
         * Returns search tags associated with this processor.
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "config", "configuration", "charset", "scripting", "setup"};
        }

        /**
         * Returns plugin dependency identifiers required before use.
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        /**
         * Returns the fully qualified implementation class name.
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return ConfigPlugin.class.getName();
        }

        /**
         * Reports whether this processor belongs to the core schema.
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() {
            return true;
        }

        /**
         * Returns the local XML element name for this processor.
         * @return element name
         */
        @Override
        public String getElementName() {
            return "config";
        }

        /**
         * Returns the XML namespace URI for this core element.
         * @return core schema namespace
         */
        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }

        /**
         * Returns the configuration schema for this processor element.
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new PluginConfigurationSchema() {
                /**
                 * Returns attribute definitions supported by this element.
                 * @return attribute definition array
                 */
                @Override
                public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
                    return new PluginConfigurationSchema.AttributeDefinition[]{
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             * @return attribute name
                             */
                            @Override
                            public String getName() {
                                return "charset";
                            }

                            /**
                             * Returns the attribute value type.
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.STRING;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return false;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return "UTF-8";
                            }

                            /**
                             * Returns a short description of this attribute.
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Character encoding for the scraper (e.g., UTF-8, ISO-8859-1)";
                            }

                            /**
                             * Returns enumerated allowed values when the attribute is restricted.
                             * @return allowed values or {@code null} when unrestricted
                             */
                            @Override
                            public String[] getAllowedValues() {
                                return new String[]{"UTF-8", "ISO-8859-1", "Windows-1252", "US-ASCII"};
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return null;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return null;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        },
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             * @return attribute name
                             */
                            @Override
                            public String getName() {
                                return "scriptlang";
                            }

                            /**
                             * Returns the attribute value type.
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.STRING;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return false;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return "beanshell";
                            }

                            /**
                             * Returns a short description of this attribute.
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Scripting language for script execution";
                            }

                            /**
                             * Returns enumerated allowed values when the attribute is restricted.
                             * @return allowed values or {@code null} when unrestricted
                             */
                            @Override
                            public String[] getAllowedValues() {
                                return new String[]{"beanshell", "javascript", "groovy"};
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return null;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return null;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        }
                    };
                }
                
                /**
                 * Looks up a single attribute definition by name.
                 * @param name attribute name
                 * @return matching definition, or {@code null} when unknown
                 */
                @Override
                public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
                    for (PluginConfigurationSchema.AttributeDefinition attr : getAttributeDefinitions()) {
                        if (attr.getName().equals(name)) {
                            return attr;
                        }
                    }
                    return null;
                }

                /**
                 * Returns the metadata schema version string.
                 * @return metadata version
                 */
                @Override
                public String getVersion() {
                    return "2.2.0";
                }

                /**
                 * Reports whether this element may contain nested body processors or text.
                 * @return {@code true} when a body is allowed
                 */
                @Override
                public boolean allowsBody() {
                    return true;
                }

                /**
                 * Returns required nested element names, if any.
                 * @return required sub-element names (may be empty)
                 */
                @Override
                public String[] getRequiredSubElements() {
                    return new String[0];
                }

                /**
                 * Returns allowed nested element names; an empty array means any core child may appear in the body.
                 * @return allowed sub-element names
                 */
                @Override
                public String[] getAllowedSubElements() {
                    return new String[0];
                }

                /**
                 * Returns optional XML attribute names.
                 * @return optional attribute names
                 */
                @Override
                public String[] getOptionalAttributes() {
                    return new String[]{"charset", "scriptlang"};
                }

                /**
                 * Returns required XML attribute names.
                 * @return required attribute names
                 */
                @Override
                public String[] getRequiredAttributes() {
                    return new String[0];
                }

                /**
                 * Validates charset and scriptlang against allowed values when present.
                 * @param configuration configuration to validate
                 * @throws PluginValidationException when configuration is invalid or attributes are out of range
                 */
                @Override
                public void validate(PluginConfiguration configuration) throws PluginValidationException {
                    if (configuration == null) {
                        throw new PluginValidationException("Configuration cannot be null");
                    }
                    
                    // Validate charset
                    String charset = configuration.getProperty("charset");
                    if (charset != null) {
                        String[] allowedCharsets = {"UTF-8", "ISO-8859-1", "Windows-1252", "US-ASCII"};
                        boolean validCharset = false;
                        for (String allowed : allowedCharsets) {
                            if (allowed.equalsIgnoreCase(charset)) {
                                validCharset = true;
                                break;
                            }
                        }
                        if (!validCharset) {
                            throw new PluginValidationException("Invalid charset: " + charset + ". Allowed values: " + 
                                String.join(", ", allowedCharsets));
                        }
                    }
                    
                    // Validate scriptlang
                    String scriptlang = configuration.getProperty("scriptlang");
                    if (scriptlang != null) {
                        String[] allowedLanguages = {"beanshell", "javascript", "groovy"};
                        boolean validLanguage = false;
                        for (String allowed : allowedLanguages) {
                            if (allowed.equalsIgnoreCase(scriptlang)) {
                                validLanguage = true;
                                break;
                            }
                        }
                        if (!validLanguage) {
                            throw new PluginValidationException("Invalid scriptlang: " + scriptlang + ". Allowed values: " + 
                                String.join(", ", allowedLanguages));
                        }
                    }
                }
            };
        }
    };

    /**
     * Returns catalog metadata for the root {@code config} element.
     *
     * @return static metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return METADATA;
    }

    /**
     * Returns the configuration schema for optional {@code charset} and {@code scriptlang}.
     *
     * @return configuration schema from metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return METADATA.getConfigurationSchema();
    }

    /**
     * Validates configuration then completes plugin initialization.
     *
     * @param configuration plugin configuration
     * @throws PluginException when initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Rejects a {@code null} configuration and delegates to the configuration schema validator.
     *
     * @param configuration plugin configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        // Validate using schema
        getConfigurationSchema().validate(configuration);
    }

    /**
     * Executes child processors in the current scope without creating a nested scope.
     *
     * @param context execution scope shared with child variables
     * @return aggregated body result from child processors
     * @throws InterruptedException when a child processor is interrupted
     */
    @Override
    protected Variable executeBody(DynamicScopeContext context) throws InterruptedException {
        // IMPORTANT: ConfigPlugin executes children WITHOUT nested scope!
        // Variables created by child <def> elements should persist in the root scope,
        // not be cleaned up when the config body finishes.
        // This is critical for IDE and other tools that need to extract results.
        
        LOGGER.debug("ConfigPlugin.executeBody: Executing children in CURRENT scope (no nesting)");
        
        // v2.2.x ULTRA-LEAN: Use AbstractPlugin.executeBody() which now uses PluginBodyExecutor
        // PluginBodyExecutor executes children in current context (no nested scope) - same behavior!
        return super.executeBody(context);
    }

    /**
     * Applies {@code charset} and {@code scriptlang} to the context, runs the configuration body,
     * stores {@code configResult}, and returns the body result.
     *
     * @param context root execution scope
     * @return result of child processors
     * @throws InterruptedException when execution is interrupted
     */
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        // Set charset
        String charset = config.getProperty("charset", "UTF-8");
        context.setCharset(charset);
        LOGGER.debug("Set charset to: {}", charset);
        
        // Set scripting language
        String scriptlang = config.getProperty("scriptlang", "beanshell");
        ScriptingLanguage scriptingLanguage = ScriptingLanguage.recognize(scriptlang);
        if (scriptingLanguage == null) {
            scriptingLanguage = ScriptingLanguage.BEANSHELL; // Default fallback
        }
        context.setScriptingLanguage(scriptingLanguage);
        LOGGER.debug("Set scripting language to: {}", scriptingLanguage);
        
        // Execute body content (child elements)
        Variable result = executeBody(context);
        
        // Set the result as a variable in the context
        context.setLocalVar("configResult", result);
        LOGGER.debug("Config plugin - set variable 'configResult' in context");
        
        LOGGER.debug("Config plugin executed successfully");
        
        return result;
    }
}
