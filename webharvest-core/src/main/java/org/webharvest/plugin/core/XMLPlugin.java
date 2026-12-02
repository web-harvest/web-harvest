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
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * XML content wrapper - returns XML text as a {@link NodeVariable}.
 *
 * <p>Literal XML must be supplied as text (normally CDATA). Raw nested element
 * tags are parsed as child plugin configurations by the streaming XML parser;
 * they are not treated as literal markup by this plugin. For variable
 * interpolation, use a {@code <template>} child whose content is CDATA.</p>
 *
 * <h2>Example: literal XML</h2>
 * <pre>{@code
 * &lt;def var="xmlData"&gt;
 *   &lt;xml&gt;&lt;![CDATA[
 *     &lt;products&gt;
 *       &lt;product id="1"&gt;&lt;name&gt;Laptop&lt;/name&gt;&lt;/product&gt;
 *       &lt;product id="2"&gt;&lt;name&gt;Mouse&lt;/name&gt;&lt;/product&gt;
 *     &lt;/products&gt;
 *   ]]&gt;&lt;/xml&gt;
 * &lt;/def&gt;
 * }</pre>
 *
 * <h3>Example: generated XML with variables</h3>
 * <pre>{@code
 * &lt;def var="productName"&gt;WebHarvest Pro&lt;/def&gt;
 * &lt;def var="productXml"&gt;
 *   &lt;xml&gt;
 *     &lt;template&gt;&lt;![CDATA[
 *       &lt;product&gt;&lt;name&gt;${productName}&lt;/name&gt;&lt;/product&gt;
 *     ]]&gt;&lt;/template&gt;
 *   &lt;/xml&gt;
 * &lt;/def&gt;
 * }</pre>
 *
 * <h3>Return value and limitations</h3>
 * <p>Returns a {@code NodeVariable} containing the supplied or generated XML
 * text. This wrapper does not parse, schema-validate or otherwise validate the
 * XML. Use an XML transformation/query plugin when actual XML parsing or
 * validation is required.</p>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "xml",
    description = "XML plugin that provides XML processing functionality",
    version = "2.1.0"
)
public class XMLPlugin extends AbstractPlugin {
    
    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.XMLPlugin");

    /**
     * Metadata for XMLPlugin.
     * 
     * <p>Standalone plugin - wraps XML content for explicit declaration and processing.</p>
     */
    public static class XMLPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "xml";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "XML";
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
            return "Wraps XML content for explicit declaration and processing. Rarely needed in modern configurations - most XML is processed directly without this wrapper. Useful when you need to ensure XML content is properly parsed and validated.";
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
            CorePlugin annotation = XMLPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "xml", "processing", "container", "markup", "xml-json", "data-transformation"};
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
            return XMLPlugin.class.getName();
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
            return "xml";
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
            return new XMLPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-file-code";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#F59E0B"; // Amber for XML/JSON transformation
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "XML & JSON";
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
            return 120;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("content", "XML content to wrap (from body content)", PortType.XML, true)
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
                new OutputPort("output", "Wrapped XML content", PortType.XML)
            };
        }
        
        /**
         * Returns the primary port type for this processor node.
         *
         * @return port type constant
         */
        @Override
        public PortType getPortType() {
            return PortType.XML;
        }
        
        /**
         * Returns hover text for design surfaces.
         *
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Wraps XML content for explicit declaration and processing. Rarely needed in modern configurations - most XML is processed directly without this wrapper. Useful when you need to ensure XML content is properly parsed and validated.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+X", "Add XML", false)
            };
        }
        
        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "XML Plugin",
                "Wraps XML content for explicit declaration and processing. Useful when you need to ensure XML content is properly parsed and validated.",
                new String[]{"Tab", "Enter", "Escape"}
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
            return new String[0]; // Can contain any child plugins for XML content generation
        }
    }
    
    /**
     * Configuration schema for XMLPlugin.
     */
    public static class XMLPluginConfigurationSchema implements PluginConfigurationSchema {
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
         * Returns the attribute name.
         *
         * @return attribute local name
         */
                    @Override
                    public String getName() {
                        return "id";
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
                        return false;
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
         * Returns human-readable documentation for this attribute.
         *
         * @return attribute description
         */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the xml element";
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
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[0];
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id"};
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins for XML content generation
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
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() {
            return true;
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
        return new XMLPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor.
     *
     * @return schema from plugin metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new XMLPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; no plugin-specific initialization state is required.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Validates configuration using the schema and plugin rules.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
    }

    /**
     * Returns body-generated XML, or literal {@code _textContent} from the configuration
     * when the body is empty.
     *
     * @param context active execution scope
     * @return {@link NodeVariable} with XML text, or {@link EmptyVariable} when content is blank
     * @throws InterruptedException when a nested processor is interrupted
     * @throws RuntimeException when body execution fails unexpectedly
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("XMLPlugin.doExecute: START");
        try {
            // Preserve the execution-context/charset validation contract.
            context.getCharset();
            PluginConfiguration config = getConfiguration();

            // A child plugin (for example <template>) may generate XML text.
            Variable bodyContent = executeBody(context);
            String xmlContent;
            if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                xmlContent = bodyContent.toString();
            } else {
                // For literal markup, the streaming parser stores CDATA/text in
                // _textContent; raw nested tags are parsed as child configurations.
                xmlContent = config.getProperty("_textContent", "");
            }

            if (xmlContent == null || xmlContent.trim().isEmpty()) {
                LOGGER.warn("No XML content provided for XML plugin");
                return EmptyVariable.INSTANCE;
            }

            LOGGER.debug("Returning XML content with length: {}", xmlContent.length());
            return new NodeVariable(xmlContent);
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.error("Error executing XML plugin", e);
            throw new RuntimeException("Failed to execute XML plugin", e);
        }
    }
}
