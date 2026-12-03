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
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.VisualPluginMetadata;
import org.webharvest.plugin.InputPort;
import org.webharvest.plugin.OutputPort;
import org.webharvest.plugin.PortType;
import org.webharvest.plugin.KeyboardShortcut;
import org.webharvest.plugin.AccessibilityMetadata;
import org.webharvest.plugin.LinkedServiceMetadata;
import org.webharvest.plugin.ParentChildRelationship;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Expression evaluation processor - evaluates ${} expressions explicitly.
 * 
 * <p>
 * The {@code &lt;value-of&gt;} processor explicitly evaluates template expressions and returns their values.
 * It delegates to {@link BaseTemplater#evaluateToVariable(String, org.webharvest.runtime.scripting.ScriptingLanguage, DynamicScopeContext)}.
 * It does not evaluate XPath against an XML/HTML document; use {@link XPathPlugin} for document selection.
 * Evaluation failures propagate as {@link RuntimeException}; the processor does not convert them to
 * {@link org.webharvest.runtime.variables.EmptyVariable}. In most cases, direct ${} syntax is simpler and preferred.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Explicit expression evaluation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="productName"&gt;WebHarvest Pro&lt;/def&gt;
 * &lt;def var="price"&gt;99.99&lt;/def&gt;
 * 
 * &lt;!-- Explicit evaluation --&gt;
 * &lt;def var="description"&gt;
 *   &lt;value-of expr="${productName} - $${price}"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Simpler alternative --&gt;
 * &lt;def var="description2"&gt;${productName} - $${price}&lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Use XPathPlugin for XML/HTML extraction</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="xmlData"&gt;
 *   &lt;html-to-xml&gt;
 *     &lt;http url="https://example.com/product"/&gt;
 *   &lt;/html-to-xml&gt;
 * &lt;/def&gt;
 * &lt;def var="productTitle"&gt;
 *   &lt;xpath expression="//h1[@class='product-title']/text()"&gt;
 *     ${xmlData}
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Complex expression evaluation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="baseUrl"&gt;https://api.example.com&lt;/def&gt;
 * &lt;def var="endpoint"&gt;/v1/products&lt;/def&gt;
 * &lt;def var="apiKey"&gt;abc123&lt;/def&gt;
 * 
 * &lt;def var="fullUrl"&gt;
 *   &lt;value-of expr="${baseUrl}${endpoint}?key=${apiKey}"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Alternative syntax --&gt;
 * &lt;def var="fullUrl2"&gt;${baseUrl}${endpoint}?key=${apiKey}&lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: When explicit evaluation is useful</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- When you need to ensure expression is evaluated in specific context --&gt;
 * &lt;def var="dynamicContent"&gt;
 *   &lt;value-of expr="${userInput}"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- For debugging - explicit evaluation shows what's being processed --&gt;
 * &lt;log message="Processing: ${dynamicContent}"/&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>expr</strong> (required): The expression to evaluate</li>
 * </ul>
 * 
 * <h3>Return Value</h3>
 * <p>
 * Returns the {@link org.webharvest.runtime.variables.Variable} produced by
 * {@link BaseTemplater#evaluateToVariable(String, org.webharvest.runtime.scripting.ScriptingLanguage, DynamicScopeContext)}
 * with a {@code null} scripting language (template evaluation for the {@code expr} string).
 * Evaluation failures surface as {@link RuntimeException}.
 * </p>
 * 
 * <h3>When to Use</h3>
 * <ul>
 *   <li><strong>Explicit evaluation:</strong> When you need to ensure expression is evaluated</li>
 *   <li><strong>Debugging:</strong> To see exactly what expression is being processed</li>
 *   <li><strong>Complex expressions:</strong> For multi-part expressions that need explicit handling</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Expression Required:</strong> The expr attribute is mandatory</li>
 *   <li><strong>Template Syntax:</strong> Uses ${} template syntax</li>
 *   <li><strong>Variable Access:</strong> Can access all variables in current scope</li>
 *   <li><strong>Document selection:</strong> Use {@link XPathPlugin} for XPath expressions against XML/HTML data; {@code value-of} evaluates templates only</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li><strong>Direct ${} syntax</strong> - Preferred for simple expressions</li>
 *   <li>{@code &lt;xpath&gt;} - XPath extraction from XML/HTML</li>
 *   <li>{@code &lt;def&gt;} - Variable definition</li>
 * </ul>
 * 
 * <h3>Note</h3>
 * <p><strong>Rarely needed in modern configurations.</strong> Direct ${} syntax is simpler and preferred
 * for most use cases. Use {@code &lt;value-of&gt;} only when you need explicit expression evaluation
 * when explicit template evaluation is useful.</p>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "value-of",
    description = "ValueOf plugin that evaluates expressions and returns their values",
    version = "2.1.0"
)
public class ValueOfPlugin extends AbstractPlugin {
    
    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.ValueOfPlugin");
    private static final String ATTR_EXPRESSION = "expr";

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed value-of element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // No initialization needed
    }

    /**
     * Ensures configuration is non-null and {@code expr} is present and non-blank.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration or {@code expr} is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String expression = configuration.getProperty(ATTR_EXPRESSION);
        if (expression == null || expression.trim().isEmpty()) {
            throw new PluginValidationException("Expression attribute is required for value-of plugin");
        }
    }

    /**
     * Evaluates the required {@code expr} attribute through {@link BaseTemplater}.
     *
     * @param context execution scope for template and XPath resolution
     * @return evaluated expression value
     * @throws InterruptedException when evaluation is interrupted
     * @throws RuntimeException when {@code expr} is missing at runtime or evaluation fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        final String expression = getConfiguration().getProperty(ATTR_EXPRESSION);
        
        if (expression == null) {
            throw new RuntimeException("Expression attribute is required for value-of plugin");
        }
        
        try {
            // Log debug information instead of setting properties
            LOGGER.debug("ValueOfPlugin: expression = {}", expression);
            return BaseTemplater.evaluateToVariable(expression, null, context);
        } catch (Exception e) {
            throw new RuntimeException("Error evaluating expression: " + e.getMessage(), e);
        }
    }

    /**
     * Returns the configuration schema for required {@code expr} (body not allowed).
     *
     * @return inline schema mirror used by some registries
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new PluginConfigurationSchema() {
            /**
             * Returns attribute definitions supported by this element.
             *
             * @return attribute definition array
             */
            @Override
            public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
                return new PluginConfigurationSchema.AttributeDefinition[]{
                    new PluginConfigurationSchema.AttributeDefinition() {
                        /**
                         * Returns the XML attribute name.
                         *
                         * @return XML attribute name
                         */
                        @Override
                        public String getName() {
                            return ATTR_EXPRESSION;
                        }

                        /**
                         * Returns the attribute value type.
                         *
                         * @return attribute type
                         */
                        @Override
                        public PluginConfigurationSchema.AttributeType getType() {
                            return PluginConfigurationSchema.AttributeType.STRING;
                        }

                        /**
                         * Reports whether the attribute must be present on the element.
                         *
                         * @return {@code true} when required
                         */
                        @Override
                        public boolean isRequired() {
                            return true;
                        }

                        /**
                         * Returns the default attribute value when omitted.
                         *
                         * @return default value or {@code null} when none
                         */
                        @Override
                        public String getDefaultValue() {
                            return null;
                        }

                        /**
                         * Returns a description of this XML attribute's purpose.
                         *
                         * @return human-readable attribute description
                         */
                        @Override
                        public String getDescription() {
                            return "Expression to evaluate";
                        }

                        /**
                         * Returns enumerated allowed values when the attribute is restricted.
                         *
                         * @return allowed values or {@code null} when unrestricted
                         */
                        @Override
                        public String[] getAllowedValues() {
                            return null;
                        }

                        /**
                         * Returns the minimum numeric constraint, if applicable.
                         *
                         * @return min value or {@code null} when not constrained
                         */
                        @Override
                        public Number getMinValue() {
                            return null;
                        }

                        /**
                         * Returns the maximum numeric constraint, if applicable.
                         *
                         * @return max value or {@code null} when not constrained
                         */
                        @Override
                        public Number getMaxValue() {
                            return null;
                        }

                        /**
                         * Returns a validation pattern for string attributes, if any.
                         *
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
             *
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
             *
             * @return metadata version
             */
            @Override
            public String getVersion() {
                return "2.1.0";
            }

            /**
             * Reports whether this element may contain nested body processors or text.
             *
             * @return {@code true} when a body is allowed
             */
            @Override
            public boolean allowsBody() {
                return false;
            }

            /**
             * Returns required nested element names, if any.
             *
             * @return required sub-element names (may be empty)
             */
            @Override
            public String[] getRequiredSubElements() {
                return new String[0];
            }

            /**
             * Returns allowed nested element names from the configuration schema.
             * An empty array means any core child processor may appear in the XML body.
             *
             * @return allowed sub-element names
             */
            @Override
            public String[] getAllowedSubElements() {
                return new String[0];
            }

            /**
             * Returns optional XML attribute names.
             *
             * @return optional attribute names
             */
            @Override
            public String[] getOptionalAttributes() {
                return new String[0];
            }

            /**
             * Returns required XML attribute names.
             *
             * @return required attribute names
             */
            @Override
            public String[] getRequiredAttributes() {
                return new String[]{ATTR_EXPRESSION};
            }

            /**
             * Performs schema-level validation before execution.
             *
             * @param configuration configuration to validate
             * @throws PluginValidationException when configuration is invalid
             */
            @Override
            public void validate(PluginConfiguration configuration) throws PluginValidationException {
                if (configuration == null) {
                    throw new PluginValidationException("Configuration cannot be null");
                }
                
                String expression = configuration.getProperty(ATTR_EXPRESSION);
                if (expression == null || expression.trim().isEmpty()) {
                    throw new PluginValidationException("Expression attribute is required for value-of plugin");
                }
            }
        };
    }

    /**
     * Metadata for ValueOfPlugin.
     * 
     * <p>Standalone plugin - explicitly evaluates ${} expressions and returns their values.</p>
     */
    public static class ValueOfPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "value-of";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Value Of";
        }

        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }

        /**
         * Returns a summary of what this processor does at runtime.
         *
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Explicitly evaluates template expressions and returns their values. Mostly used for XPath-style value extraction and when you need explicit expression evaluation. In most cases, direct ${} syntax is simpler and preferred.";
        }

        /**
         * Returns the documented author of this processor.
         *
         * @return author name
         */
        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = ValueOfPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "value", "expression", "evaluation", "template", "xpath"};
        }

        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return ValueOfPlugin.class.getName();
        }

        /**
         * Reports whether this processor belongs to the core schema.
         *
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() {
            return true;
        }

        /**
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() {
            return "value-of";
        }

        /**
         * Returns the XML namespace URI for this core element.
         *
         * @return core schema namespace
         */
        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }

        /**
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new ValueOfPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-code";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#F59E0B"; // Amber for text processing
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Text Processing";
        }
        
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 200;
        }
        
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 100;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("expr", "Expression to evaluate (from expr attribute)", PortType.STRING, true)
            };
        }
        
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Evaluated expression result", PortType.STRING)
            };
        }
        
        /**
         * Returns the primary port type for this processor node.
         *
         * @return port type constant
         */
        @Override
        public PortType getPortType() {
            return PortType.STRING;
        }
        
        /**
         * Returns hover text for design surfaces.
         *
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Explicitly evaluates template expressions and returns their values. Mostly used for XPath-style value extraction and when you need explicit expression evaluation. Supports ${} template syntax and XPath expressions.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0]; // Rarely used directly
        }
        
        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Value Of Plugin",
                "Explicitly evaluates template expressions and returns their values. Mostly used for XPath-style value extraction.",
                new String[]{"Tab", "Enter"}
            );
        }
        
        /**
         * Returns external service links for integration metadata.
         *
         * @return linked service entries (empty when none)
         */
        @Override
        public LinkedServiceMetadata[] getLinkedServices() {
            return new LinkedServiceMetadata[0];
        }
        
        /**
         * Returns parent element requirements for detail plugins.
         *
         * @return parent relationship, or {@code null} when standalone
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }
        
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         * This implementation returns an empty array; nested body processors are
         * governed by {@link PluginConfigurationSchema#getAllowedSubElements()}.
         *
         * @return allowed child plugin ids (empty array here)
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // No children
        }
    }
    
    /**
     * Configuration schema for ValueOfPlugin.
     */
    public static class ValueOfPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[]{
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the XML attribute name.
                     *
                     * @return XML attribute name
                     */
                    @Override
                    public String getName() {
                        return ATTR_EXPRESSION;
                    }

                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.STRING;
                    }

                    /**
                     * Reports whether the attribute must be present on the element.
                     *
                     * @return {@code true} when required
                     */
                    @Override
                    public boolean isRequired() {
                        return true;
                    }

                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() {
                        return null;
                    }

                    /**
                     * Returns a description of this XML attribute's purpose.
                     *
                     * @return human-readable attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Expression to evaluate";
                    }

                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() {
                        return null;
                    }

                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return min value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return max value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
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
         *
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
         *
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }

        /**
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() {
            return false;
        }

        /**
         * Returns required nested element names, if any.
         *
         * @return required sub-element names (may be empty)
         */
        @Override
        public String[] getRequiredSubElements() {
            return new String[0];
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[0];
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{ATTR_EXPRESSION};
        }

        /**
         * Performs schema-level validation before execution.
         *
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            if (configuration == null) {
                throw new PluginValidationException("Configuration cannot be null");
            }
            
            String expression = configuration.getProperty(ATTR_EXPRESSION);
            if (expression == null || expression.trim().isEmpty()) {
                throw new PluginValidationException("Expression attribute is required for value-of plugin");
            }
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new ValueOfPluginMetadata();
    }
}