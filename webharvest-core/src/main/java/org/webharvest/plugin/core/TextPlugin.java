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
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;
import org.webharvest.utils.CommonUtil;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Text processor - simple text content wrapper and charset converter.
 * 
 * <p>
 * The {@code &lt;text&gt;} processor materializes element text from {@code _textContent} on
 * {@link PluginConfiguration} (populated by the configuration loader). When the text contains
 * {@code ${...}} and {@link BaseTemplater} is available, it evaluates templates using the current
 * scope scripting language; otherwise it returns a {@link NodeVariable} with literal content.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Explicit text content</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="message"&gt;
 *   &lt;text&gt;This is plain text content&lt;/text&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Charset conversion</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="latinText"&gt;
 *   &lt;text charset="ISO-8859-1"&gt;
 *     &lt;file path="legacy-file.txt" action="read"/&gt;
 *   &lt;/text&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Optional {@code charset}</strong>: Validated with {@link java.nio.charset.Charset#forName(String)}; not applied in {@code doExecute} (v2.2.x ultra-lean path)</li>
 *   <li><strong>Optional {@code delimiter}</strong>: Declared in schema for tooling; not read at runtime in {@code doExecute}</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Interpolated {@link Variable} from {@link BaseTemplater} when {@code _textContent} contains
 * {@code ${...}} and the script engine factory is initialized; otherwise a {@link NodeVariable} with raw text (empty string when absent).
 * {@link RuntimeException} wraps unexpected evaluation failures.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Body override</strong>: {@link #executeBody(DynamicScopeContext)} delegates to {@link #doExecute(DynamicScopeContext)} instead of the default body executor</li>
 *   <li><strong>Charset example</strong>: Nested {@code &lt;file&gt;} children in documentation reflect legacy patterns; runtime text comes from {@code _textContent}, not child execution</li>
 * </ul>
 *
 * <h3>Note</h3>
 * <p>In most cases, plain text works without {@code &lt;text&gt;} wrapper. This processor
 * is rarely needed in modern configurations.</p>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "text",
    description = "Text plugin that processes text content with charset and delimiter support",
    version = "2.2.0",
    category = "Utilities"
)
public class TextPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.TextPlugin");

    /**
     * Metadata for TextPlugin.
     * 
     * <p>Standalone plugin - wraps text content and optionally converts character encoding.</p>
     */
    public static class TextPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "text";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Text";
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
            return "Wraps text content and optionally converts character encoding. Mainly used for explicit text declaration or charset conversion scenarios. In most cases, plain text works without text wrapper.";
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
            CorePlugin annotation = TextPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "text", "processing", "charset", "delimiter", "content", "text-processing"};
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
            return TextPlugin.class.getName();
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
            return "text";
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
            return new TextPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-file-alt";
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
                new InputPort("content", "Text content to process (from body content)", PortType.STRING, true)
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
                new OutputPort("output", "Processed text content", PortType.STRING)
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
            return "Wraps text content and optionally converts character encoding. Mainly used for explicit text declaration or charset conversion scenarios. Supports charset conversion and delimiter joining.";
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
                "Text Plugin",
                "Wraps text content and optionally converts character encoding. Mainly used for explicit text declaration or charset conversion scenarios.",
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
            return new String[0]; // Can contain any child plugins for text content generation
        }
    }
    
    /**
     * Configuration schema for TextPlugin.
     */
    public static class TextPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public AttributeDefinition[] getAttributeDefinitions() {
            return new AttributeDefinition[]{
                new AttributeDefinition() {
                            /**
                             * Returns the display name shown in tooling.
                             *
                             * @return human-readable plugin name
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
                            public AttributeType getType() {
                                return AttributeType.STRING;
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
                             * Returns a summary of what this processor does at runtime.
                             *
                             * @return plugin description for catalogs
                             */
                            @Override
                            public String getDescription() {
                                return "Optional identifier for the text element";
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
                        new AttributeDefinition() {
                            /**
                             * Returns the display name shown in tooling.
                             *
                             * @return human-readable plugin name
                             */
                            @Override
                            public String getName() {
                                return "charset";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public AttributeType getType() {
                                return AttributeType.STRING;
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
                                return "UTF-8";
                            }

                            /**
                             * Returns a summary of what this processor does at runtime.
                             *
                             * @return plugin description for catalogs
                             */
                            @Override
                            public String getDescription() {
                                return "Character encoding for text processing";
                            }

                            /**
                             * Returns enumerated allowed values when the attribute is restricted.
                             *
                             * @return allowed values or {@code null} when unrestricted
                             */
                            @Override
                            public String[] getAllowedValues() {
                                return new String[]{"UTF-8", "ISO-8859-1", "Windows-1252", "US-ASCII", "UTF-16", "UTF-32"};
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
                        new AttributeDefinition() {
                            /**
                             * Returns the display name shown in tooling.
                             *
                             * @return human-readable plugin name
                             */
                            @Override
                            public String getName() {
                                return "delimiter";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public AttributeType getType() {
                                return AttributeType.STRING;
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
                                return "\\n";
                            }

                            /**
                             * Returns a summary of what this processor does at runtime.
                             *
                             * @return plugin description for catalogs
                             */
                            @Override
                            public String getDescription() {
                                return "Delimiter for joining multiple text values";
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
            return new String[]{"id", "charset", "delimiter"};
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins for text content generation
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
            // Validate charset if provided
            String charset = configuration.getProperty("charset");
            if (charset != null && !charset.isEmpty()) {
                try {
                    java.nio.charset.Charset.forName(charset);
                } catch (Exception e) {
                    throw new PluginValidationException("Invalid charset: " + charset);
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
        return new TextPluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id}, {@code charset}, and {@code delimiter}.
     *
     * @return schema from {@link TextPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new TextPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; no additional initialization state is required.
     *
     * @param configuration parsed text element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        LOGGER.debug("TextPlugin.doInitialize: START");
        // Text plugin doesn't need complex initialization
        LOGGER.debug("TextPlugin.doInitialize: END");
    }

    /**
     * Bypasses default body aggregation so text is resolved from {@code _textContent} only.
     *
     * @param context execution scope for template interpolation
     * @return result of {@link #doExecute(DynamicScopeContext)}
     * @throws InterruptedException when evaluation is interrupted
     */
    @Override
    protected Variable executeBody(DynamicScopeContext context) throws InterruptedException {
        // TextPlugin should return the child element value directly, not use BodyProcessor
        return doExecute(context);
    }

    /**
     * Returns literal or template-interpolated text from {@code _textContent}.
     *
     * @param context execution scope for {@link BaseTemplater}
     * @return text variable, or interpolated result when {@code ${}} sequences are present
     * @throws InterruptedException when evaluation is interrupted
     * @throws RuntimeException when evaluation fails unexpectedly
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("TextPlugin.doExecute: START");
        
        try {
            // v2.2.x ULTRA-LEAN: Get text content from PluginConfiguration
            String textContent = getConfiguration().getProperty("_textContent", "");
            LOGGER.debug("TextPlugin: textContent = '{}'", textContent);
            
            // v2.2.x FIX: Apply template interpolation to resolve ${variable} expressions
            if (textContent != null && !textContent.isEmpty() && textContent.contains("${")) {
                if (BaseTemplater.scriptEngineFactory != null) {
                    LOGGER.debug("TextPlugin: Applying template interpolation");
                    Variable interpolated = BaseTemplater.evaluateToVariable(textContent, 
                                                                             context.getScriptingLanguage(), 
                                                                             context);
                    LOGGER.debug("TextPlugin: Interpolated result = '{}'", interpolated);
                    return interpolated;
                } else {
                    LOGGER.warn("TextPlugin: BaseTemplater not available, returning text without interpolation");
                }
            }
            
            // Return as NodeVariable (no interpolation needed or BaseTemplater not available)
            return new NodeVariable(textContent != null ? textContent : "");
            
        } catch (Exception e) {
            LOGGER.error("TextPlugin.doExecute: Exception during execution: {}", e.getMessage(), e);
            throw new RuntimeException("TextPlugin execution failed: " + e.getMessage(), e);
        }
    }

    /**
     * Validates {@code charset} when present using {@link java.nio.charset.Charset#forName(String)}.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when {@code charset} is not a recognized encoding name
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        // Validate charset if provided
        String charset = configuration.getProperty("charset");
        if (charset != null && !charset.isEmpty()) {
            try {
                java.nio.charset.Charset.forName(charset);
            } catch (Exception e) {
                throw new PluginValidationException("Invalid charset: " + charset);
            }
        }
    }

}
