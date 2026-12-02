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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.templaters.BaseTemplater;

/**
 * Constant value processor - returns a static text value, with optional template interpolation.
 *
 * <p>
 * The {@code &lt;constant&gt;} element yields a {@link NodeVariable} (or an interpolated
 * {@link Variable} when the resolved text contains {@code ${...}} and a script engine factory
 * is available). The {@code value} attribute is the primary source; when it is absent or empty,
 * {@link AbstractPlugin#getBodyTextContent(org.webharvest.runtime.DynamicScopeContext)} supplies
 * literal body text. Execution also stores the result in the local variable {@code constantResult}.
 * </p>
 *
 * <p>
 * In user configurations, {@code &lt;def&gt;} with a {@code value} attribute or nested processors
 * is usually clearer. The framework uses {@code constant} internally for literal text nodes.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Basic constant value</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="apiKey"&gt;
 *   &lt;constant value="sk_live_abc123xyz"/&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Standalone constant (unusual in user configs)</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;constant value="https://api.example.com/v1"/&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 3: Preferred alternative with {@code def}</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="baseUrl" value="https://api.example.com/v1"/&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Attributes</h3>
 * <ul>
 *   <li><strong>value</strong> (required by schema): Static text; {@code ${...}} segments are evaluated when a script engine is configured</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>Returns a variable containing the constant text (interpolated when applicable).</p>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;def&gt;} - Define variables (preferred for most cases)</li>
 *   <li>{@code &lt;text&gt;} - Text content wrapper</li>
 *   <li>{@code &lt;var&gt;} - Variable reference</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "constant",
    description = "Constant plugin that provides static text content",
    version = "2.2.0",
    category = "Variables"
)
public class ConstantPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.ConstantPlugin");

    /**
     * Metadata for ConstantPlugin.
     *
     * <p>Standalone plugin - exposes catalog and visual designer metadata for {@code constant}.</p>
     */
    public static class ConstantPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "constant";
        }

        /**
         * Returns the display name shown in tooling.
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Constant";
        }

        /**
         * Returns the metadata schema version string.
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }

        /**
         * Returns a summary of what this processor does at runtime.
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Creates a static, immutable text value. Primarily used internally by the framework for static configuration values and literal text content. In user configurations, def or direct text content is typically preferred.";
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
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = ConstantPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Variables";
        }

        /**
         * Returns search tags associated with this processor.
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "constant", "text", "static", "variable", "immutable"};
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
            return ConstantPlugin.class.getName();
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
            return "constant";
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
    /**
     * Returns the configuration schema for the required {@code value} attribute.
     *
     * @return schema from {@link ConstantPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
            return new ConstantPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-lock";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#EC4899"; // Pink for variables
        }
        
        /**
         * Returns the palette group label for this processor.
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Variables";
        }
        
        /**
         * Returns the default diagram width for this processor.
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 180;
        }
        
        /**
         * Returns the default diagram height for this processor.
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 100;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("value", "Static text value (from value attribute)", PortType.STRING, true)
            };
        }
        
        /**
         * Describes output ports exposed by this processor in tooling.
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Constant text value", PortType.STRING)
            };
        }
        
        /**
         * Returns the primary port type for this processor node.
         * @return port type constant
         */
        @Override
        public PortType getPortType() {
            return PortType.STRING;
        }
        
        /**
         * Returns hover text for design surfaces.
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Creates a static, immutable text value. Primarily used internally by the framework for static configuration values and literal text content. In user configurations, def or direct text content is typically preferred.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0]; // Rarely used directly
        }
        
        /**
         * Returns accessibility hints for assistive tooling.
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Constant Plugin",
                "Creates a static, immutable text value. Primarily used internally by the framework.",
                new String[]{"Tab", "Enter"}
            );
        }
        
        /**
         * Returns external service links for integration metadata.
         * @return linked service entries (empty when none)
         */
        @Override
        public LinkedServiceMetadata[] getLinkedServices() {
            return new LinkedServiceMetadata[0];
        }
        
        /**
         * Returns parent element requirements for detail plugins.
         * @return parent relationship, or {@code null} when standalone
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }
        
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema)..
         * @return allowed child plugin ids (empty array here)
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // No children
        }
    }
    
    /**
     * Configuration schema for ConstantPlugin.
     *
     * <p>Declares the required {@code value} attribute; runtime may still read body text when value is empty.</p>
     */
    public static class ConstantPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "value";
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
                        return true;
                    }

                    /**
                     * Returns the default attribute value when omitted.
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() {
                        return null;
                    }

                    /**
                     * Returns a short description of this attribute.
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "The constant text value";
                    }

                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() {
                        return null;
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
         * Returns required XML attribute names.
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{"value"};
        }

        /**
         * Returns optional XML attribute names.
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[0];
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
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
         * Reports whether this element may contain nested body processors or text.
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() {
            return false;
        }

        /**
         * Returns the metadata schema version string.
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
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
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new ConstantPluginMetadata();
    }

    /**
     * Returns the configuration schema for the required {@code value} attribute.
     *
     * @return schema from {@link ConstantPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new ConstantPluginMetadata().getConfigurationSchema();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    /**
     * Rejects a {@code null} configuration; further attribute rules are enforced by callers and schema consumers.
     *
     * @param configuration plugin configuration to validate
     * @throws PluginValidationException when configuration is {@code null}
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        // Additional validation can be added here if needed
    }

    /**
     * Resolves the constant text from the {@code value} attribute or body text, optionally interpolates
     * {@code ${...}} expressions, stores {@code constantResult} in the context, and returns the value.
     *
     * @param context execution scope
     * @return constant value as a variable
     * @throws InterruptedException when body text resolution is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.info("ConstantPlugin.doExecute: START");
        
        // Get constant value from configuration or raw text
        String value = super.getConfiguration().getProperty("value");
        LOGGER.info("ConstantPlugin.doExecute: Value from config: '{}'", value);
        
        // If no value attribute, try raw text content
        if (value == null || value.isEmpty()) {
            LOGGER.info("ConstantPlugin.doExecute: No value attribute, trying body text content");
            try {
                // Use AbstractPlugin.getBodyTextContent() - new architecture (v2.2.x)
                Variable bodyContent = super.getBodyTextContent(context);
                LOGGER.info("ConstantPlugin.doExecute: Body content result: {}", bodyContent);
                if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                    value = bodyContent.toString();
                    LOGGER.info("ConstantPlugin.doExecute: Using body content: '{}'", value);
                }
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                LOGGER.warn("ConstantPlugin.doExecute: Error executing body content: {}", e.getMessage());
            }
        }
        
        // Default to empty string if still no value
        if (value == null) {
            LOGGER.warn("ConstantPlugin.doExecute: No value found, using empty string");
            value = "";
        }
        
        // v2.2.x FIX: Apply template interpolation to constant value
        Variable result;
        if (BaseTemplater.scriptEngineFactory != null && value.contains("${")) {
            LOGGER.debug("ConstantPlugin.doExecute: Applying template interpolation to value");
            result = BaseTemplater.evaluateToVariable(value, context.getScriptingLanguage(), context);
            LOGGER.debug("ConstantPlugin.doExecute: Interpolated result: {}", result);
        } else {
            result = new NodeVariable(value);
        }
        LOGGER.info("ConstantPlugin.doExecute: Created result: {}", result);
        
        // Set the result as a variable in the context
        context.setLocalVar("constantResult", result);
        LOGGER.info("ConstantPlugin.doExecute: Set variable 'constantResult' in context");
        
        LOGGER.info("ConstantPlugin.doExecute: Returning result: {}", result);
        return result;
    }
    // getBodyTextContent() removed - using AbstractPlugin.getBodyTextContent() (v2.2.x new architecture)
}





