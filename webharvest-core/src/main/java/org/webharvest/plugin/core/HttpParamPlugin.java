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
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;

/**
 * HTTP query-parameter detail element — must be nested under {@code &lt;http&gt;}.
 *
 * <p>
 * At request time {@link HttpPlugin} reads each {@code http-param} child from configuration (name attribute and
 * {@code _textContent} body text), URL-encodes values, and appends them to the parent URL query string.
 * This detail processor's {@link #doExecute(DynamicScopeContext)} returns {@link EmptyVariable}; it does not
 * add parameters during its own execution (legacy body wiring is not yet implemented).
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Search query on GET</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;http url="https://example.com/search"&gt;
 *   &lt;http-param name="q"&gt;web harvest&lt;/http-param&gt;
 * &lt;/http&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Repeated parameter names</h3>
 * <pre>{@code
 * &lt;http url="https://example.com/filter"&gt;
 *   &lt;http-param name="tag"&gt;a&lt;/http-param&gt;
 *   &lt;http-param name="tag"&gt;b&lt;/http-param&gt;
 * &lt;/http&gt;
 * }</pre>
 *
 * <h3>Attributes</h3>
 * <ul>
 *   <li><strong>{@code name}</strong> (required): Parameter name; must match {@code ^[a-zA-Z0-9\\-_]+$}</li>
 *   <li><strong>{@code isfile}</strong>, <strong>{@code filename}</strong>, <strong>{@code contenttype}</strong>: Declared in schema;
 *       not consumed by {@link HttpPlugin#doExecute} today</li>
 *   <li><strong>Element body</strong>: Parameter value (stored as {@code _textContent} for the parent collector)</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>{@link EmptyVariable}; the parent {@code http} element owns the outbound value.</p>
 *
 * <h3>Validation and failures</h3>
 * <ul>
 *   <li>Missing or invalid {@code name} → {@link PluginValidationException} at validate/initialize time</li>
 *   <li>Invalid {@code contenttype} pattern → {@link PluginValidationException}</li>
 *   <li>Empty {@code name} at execute time → warning and {@link EmptyVariable}</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see HttpPlugin
 */
@CorePlugin(
    elementName = "http-param",
    description = "HTTP parameter plugin that defines HTTP parameters for HTTP requests",
    version = "2.1.0"
)
public class HttpParamPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.HttpParamPlugin");

    /**
     * Metadata for HttpParamPlugin.
     * 
     * <p>Detail plugin - requires http as parent. Defines HTTP request parameters for form submissions.</p>
     */
    public static class HttpParamPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "http-param";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "HTTP Parameter";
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
            return "Defines HTTP request parameters for form submissions, API calls, and data posting. Must be used within &lt;http&gt; element. Automatically handles URL encoding.";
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
            CorePlugin annotation = HttpParamPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "http", "parameter", "request", "web", "form", "detail"};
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
            return HttpParamPlugin.class.getName();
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
            return "http-param";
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
            return new HttpParamPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-list";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#818CF8"; // Light indigo for detail plugins
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "HTTP & Network";
        }
        
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 180;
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
         * Returns input port metadata for visual tooling.
         *
         * @return input port descriptors
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("name", "Parameter name (from name attribute)", PortType.STRING, true),
                new InputPort("value", "Parameter value (from body content)", PortType.STRING, false)
            };
        }
        
        /**
         * Returns output port metadata for visual tooling.
         *
         * @return output port descriptors
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Parameter definition passed to parent http", PortType.STRING)
            };
        }
        
        /**
         * Returns the primary port type for this processor.
         *
         * @return port type
         */
        @Override
        public PortType getPortType() {
            return PortType.STRING;
        }
        
        /**
         * Returns extended tooltip text for the visual editor.
         *
         * @return tooltip text
         */
        @Override
        public String getTooltip() {
            return "Defines HTTP request parameters for form submissions, API calls, and data posting. Must be used within http element. Automatically handles URL encoding and content-type headers. Supports dynamic values with ${var} syntax.";
        }
        
        /**
         * Returns keyboard shortcuts registered for this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0]; // Detail plugin - no shortcuts
        }
        
        /**
         * Returns accessibility metadata for screen readers and tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "HTTP Parameter Plugin",
                "Defines HTTP request parameters for form submissions, API calls, and data posting. Must be used within http element.",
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
            return new ParentChildRelationship("http", true, "HTTP Request"); // Required parent
        }
        
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         *
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // No children
        }
    }
    
    /**
     * Configuration schema for HttpParamPlugin.
     */
    public static class HttpParamPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the http-param element";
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
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() {
                        return "name";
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
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Name of the HTTP parameter";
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
                        return "^[a-zA-Z0-9\\-_]+$";
                    }
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() {
                        return "isfile";
                    }

                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.BOOLEAN;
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
                        return "false";
                    }

                    /**
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Whether this parameter represents a file";
                    }

                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() {
                        return new String[]{"true", "false"};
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
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() {
                        return "filename";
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
                        return "Filename for file parameters";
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
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() {
                        return "contenttype";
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
                        return "Content type for file parameters (MIME type)";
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
                        return "^[a-zA-Z0-9\\-_]+/[a-zA-Z0-9\\-_]+$";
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
            return true;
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
         * Returns allowed nested child element names from the configuration schema.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
        }

        /**
         * Returns parent element names required by the configuration schema.
         *
         * @return required parent element names
         */
        @Override
        public String[] getRequiredParents() {
            return new String[]{"http"};
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id", "isfile", "filename", "contenttype"};
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{"name"};
        }

        /**
         * Performs schema-level validation before execution.
         *
         * @param configuration configuration to validate
         * @throws org.webharvest.plugin.exceptions.PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            if (configuration == null) {
                throw new PluginValidationException("Configuration cannot be null");
            }
            
            String name = configuration.getProperty("name");
            if (name == null || name.trim().isEmpty()) {
                throw new PluginValidationException("Name attribute is required");
            }
            
            if (!name.matches("^[a-zA-Z0-9\\-_]+$")) {
                throw new PluginValidationException("Name must be a valid HTTP parameter name");
            }
            
            String contentType = configuration.getProperty("contenttype");
            if (contentType != null && !contentType.trim().isEmpty()) {
                if (!contentType.matches("^[a-zA-Z0-9\\-_]+/[a-zA-Z0-9\\-_]+$")) {
                    throw new PluginValidationException("Content type must be a valid MIME type");
                }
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
        return new HttpParamPluginMetadata();
    }
    
    /**
     * Returns the configuration schema for this processor element.
     *
     * @return schema from {@link HttpParamPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new HttpParamPluginMetadata().getConfigurationSchema();
    }
    
    // Legacy duplicate schema removed - using HttpParamPluginConfigurationSchema

    /**
     * Validates configuration then stores it for execution.
     *
     * @param configuration parsed {@code http-param} configuration
     * @throws PluginException when validation fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Ensures {@code name} is present and optional {@code contenttype} matches a MIME pattern.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String name = configuration.getProperty("name");
        if (name == null || name.trim().isEmpty()) {
            throw new PluginValidationException("Name attribute is required");
        }
        
        if (!name.matches("^[a-zA-Z0-9\\-_]+$")) {
            throw new PluginValidationException("Name must be a valid HTTP parameter name");
        }
        
        String contentType = configuration.getProperty("contenttype");
        if (contentType != null && !contentType.trim().isEmpty()) {
            if (!contentType.matches("^[a-zA-Z0-9\\-_]+/[a-zA-Z0-9\\-_]+$")) {
                throw new PluginValidationException("Content type must be a valid MIME type");
            }
        }
    }

    /**
     * Placeholder execution for the detail element; {@link HttpPlugin} collects parameter values from configuration.
     *
     * @param context execution scope
     * @return {@link EmptyVariable}
     * @throws InterruptedException when interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        // Get HTTP parameter configuration - using the same logic as original HttpParamProcessor
        String name = config.getProperty("name", "");
        String isFileStr = config.getProperty("isfile", "false");
        boolean isFile = CommonUtil.getBooleanValue(isFileStr, false);
        String fileName = config.getProperty("filename", "");
        String contentType = config.getProperty("contenttype", "");
        
        if (name.isEmpty()) {
            LOGGER.warn("No parameter name specified for HTTP parameter");
            return EmptyVariable.INSTANCE;
        }
        
        // Log debug information instead of setting properties
        LOGGER.debug("HTTP parameter - name: {}, isFile: {}", name, isFile);
        LOGGER.debug("HTTP parameter configured with fileName and contentType");
        
        try {
            // TODO: Implement proper body execution
            Variable paramValue = EmptyVariable.INSTANCE;
            
            // TODO: In the original HttpParamProcessor, this would add the parameter to the parent HttpProcessor
            // For now, we'll simulate the parameter addition
            LOGGER.debug("HTTP parameter added (simplified implementation)");
            
            return EmptyVariable.INSTANCE;
            
        } catch (Exception e) {
            LOGGER.error("Error during HTTP parameter processing", e);
            return EmptyVariable.INSTANCE;
        }
    }
}













