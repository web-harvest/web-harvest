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
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;

/**


 * Empty-result processor - runs nested body for side effects and returns an empty variable.
 * 
 * <p>
 * The {@code &lt;empty&gt;} element executes its XML body like a container processor,
 * then discards the aggregated result and returns {@link EmptyVariable#INSTANCE}.
 * Emptiness checks in conditions use expression helpers such as {@code empty(...)}, not
 * this element.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Check if variable is empty</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;if condition="${empty(apiKey)}"&gt;
 *   &lt;file path="error.log" action="append"&gt;API key not configured!&lt;/file&gt;
 *   &lt;exit/&gt;
 * &lt;/if&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Execute for side effects only</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;empty&gt;
 *   &lt;!-- Log activity without storing result --&gt;
 *   &lt;file path="debug.log" action="append"&gt;
 *     Processing started at ${_date}
 *   &lt;/file&gt;
 * &lt;/empty&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;if&gt;} - Conditional execution</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 
 
 */
@CorePlugin(
    elementName = "empty",
    description = "Empty plugin that executes its body and returns an empty variable",
    version = "2.1.0",
    category = "Utilities"
)
public class EmptyPlugin extends AbstractPlugin {

    /**
     * Metadata for EmptyPlugin.
     * 
     * <p>Standalone plugin - executes body processors and always returns an empty variable.</p>
     */
    public static class EmptyPluginMetadata implements VisualPluginMetadata {
        /**
                 * Returns the catalog identifier for this processor.
                 *
                 * @return stable plugin id
                 */
        @Override
        public String getId() {
            return "empty";
        }

        /**
                 * Returns the display name shown in tooling.
                 *
                 * @return human-readable plugin name
                 */
        @Override
        public String getName() {
            return "Empty";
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
            return "Executes nested processors for side effects, discards the body result, and always returns an empty variable. Use expression empty(...) in conditions to test values.";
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
            CorePlugin annotation = EmptyPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        /**
                 * Returns search tags associated with this processor.
                 *
                 * @return tag array (never {@code null})
                 */
        @Override
        public String[] getTags() {
            return new String[]{"core", "empty", "grouping", "utility", "side-effects"};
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
            return EmptyPlugin.class.getName();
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
            return "empty";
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
            return new EmptyPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                 * Returns the Font Awesome icon class for visual tooling.
                 *
                 * @return icon css classes
                 */
        @Override
        public String getIcon() {
            return "fas fa-square";
        }
        
        /**
                 * Returns the accent color used when rendering this node.
                 *
                 * @return hex color value
                 */
        @Override
        public String getColor() {
            return "#6B7280"; // Gray for utilities
        }
        
        /**
                 * Returns the palette group label for this processor.
                 *
                 * @return UI group name
                 */
        @Override
        public String getGroup() {
            return "Utility";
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
            return 140;
        }
        
        /**
                 * Describes optional input ports for visual metadata consumers.
                 *
                 * @return configured input ports (may be empty)
                 */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("content", "Body processors executed for side effects", PortType.MIXED, false)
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
                new OutputPort("output", "Empty variable (always)", PortType.STRING)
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
            return "Executes nested processors for side effects and always returns an empty variable.";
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
                "Empty Plugin",
                "Executes nested processors for side effects and always returns an empty variable.",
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
            return new String[0]; // Can contain any child plugins
        }
    }
    
    /**
     * Configuration schema for EmptyPlugin.
     */
    public static class EmptyPluginConfigurationSchema implements PluginConfigurationSchema {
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
                             * Returns a summary of what this processor does at runtime.
                             *
                             * @return plugin description for catalogs
                             */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the empty element";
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
            return new String[0]; // Can contain any child plugins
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
                 * Defers element rules to plugin lifecycle hooks where noted in code.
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
        return new EmptyPluginMetadata();
    }

/**
     * Returns the configuration schema for optional {@code id} and executable empty body content.
     *
     * @return schema from {@link EmptyPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new EmptyPluginMetadata().getConfigurationSchema();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Empty plugin doesn't need initialization
    }

    /**
         * Runs nested processors for side effects and always returns {@link EmptyVariable#INSTANCE}.
         *
         * @param context execution scope for nested processors
         * @return always {@link EmptyVariable#INSTANCE}
         * @throws InterruptedException when a nested processor is interrupted
         */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Execute nested plugins for their side effects, but intentionally
        // discard the aggregated body result: <empty> always returns empty.
        executeBody(context);
        return EmptyVariable.INSTANCE;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        // Empty plugin doesn't have complex configuration validation
        // The schema validation is handled by the framework
    }
}
