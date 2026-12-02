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

/**

 * Else branch processor - fallback execution when {@code &lt;if&gt;} condition is false.
 * 
 * <p>
 * The {@code &lt;else&gt;} processor executes when the preceding {@code &lt;if&gt;} condition
 * evaluates to false. Used with {@code &lt;if&gt;} for conditional branching logic.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Simple if-else logic</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;if condition="${stock &gt; 0}"&gt;
 *   &lt;def var="status" value="In Stock"/&gt;
 * &lt;/if&gt;
 * &lt;else&gt;
 *   &lt;def var="status" value="Out of Stock"/&gt;
 * &lt;/else&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Handle empty results</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="title"&gt;
 *   &lt;xpath expression="//h1/text()"&gt;
 *     &lt;html-to-xml&gt;${response}&lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;if condition="${!empty(title)}"&gt;
 *   &lt;file path="title.txt" action="write"&gt;${title}&lt;/file&gt;
 * &lt;/if&gt;
 * &lt;else&gt;
 *   &lt;file path="errors.log" action="append"&gt;
 *     Title not found on page ${url}
 *   &lt;/file&gt;
 * &lt;/else&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Error handling with HTTP</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="response"&gt;
 *   &lt;try&gt;
 *     &lt;http url="https://api.example.com/data"/&gt;
 *   &lt;/try&gt;
 *   &lt;catch&gt;
 *     &lt;empty/&gt;
 *   &lt;/catch&gt;
 * &lt;/def&gt;
 * 
 * &lt;if condition="${!empty(response)}"&gt;
 *   &lt;!-- Process successful response --&gt;
 *   &lt;def var="data"&gt;
 *     &lt;json-to-xml&gt;${response}&lt;/json-to-xml&gt;
 *   &lt;/def&gt;
 * &lt;/if&gt;
 * &lt;else&gt;
 *   &lt;!-- Fallback to cached data --&gt;
 *   &lt;def var="data"&gt;
 *     &lt;file path="cache/last-response.xml" action="read"/&gt;
 *   &lt;/def&gt;
 * &lt;/else&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>No parameters</strong>: Else block executes when condition is false</li>
 *   <li><strong>Content</strong>: Contains processors to execute in else case</li>
 * </ul>
 * 
 * <h3>Return Value</h3>
 * <p>Returns the result of executing the else block body, or EmptyVariable if no body.</p>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Parent Element</strong>: Must be used immediately after {@code &lt;if&gt;} or {@code &lt;case&gt;} block</li>
 *   <li><strong>Conditional Logic</strong>: Executes only when preceding condition is false</li>
 *   <li><strong>Fallback Processing</strong>: Provides alternative execution path</li>
 *   <li><strong>Variable Scope</strong>: Variables defined in else block are available after execution</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;if&gt;} - Conditional execution with condition</li>
 *   <li>{@code &lt;case&gt;} - Case-based conditional execution</li>
 *   <li>{@code &lt;try&gt;} / {@code &lt;catch&gt;} - Exception handling</li>
 *   <li>{@code &lt;def&gt;} - Variable definition</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see IfPlugin
 * @see CasePlugin
 
 */
@CorePlugin(
    elementName = "else",
    description = "Else plugin that provides the else branch for conditional execution",
    version = "2.1.0",
    category = "Control"
)
public class ElsePlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.ElsePlugin");

    /**
     * Metadata for ElsePlugin.
     * 
     * <p>Detail plugin - requires if as parent. Executes when if condition is false.</p>
     */
    public static class ElsePluginMetadata implements VisualPluginMetadata {
        /**
                 * Returns the catalog identifier for this processor.
                 *
                 * @return stable plugin id
                 */
        @Override
        public String getId() {
            return "else";
        }

        /**
                 * Returns the display name shown in tooling.
                 *
                 * @return human-readable plugin name
                 */
        @Override
        public String getName() {
            return "Else";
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
            return "Executes body content when the preceding if condition is false. Provides fallback execution for conditional logic. Must be used within if element.";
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
            CorePlugin annotation = ElsePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
                 * Returns search tags associated with this processor.
                 *
                 * @return tag array (never {@code null})
                 */
        @Override
        public String[] getTags() {
            return new String[]{"core", "else", "conditional", "fallback", "detail"};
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
            return ElsePlugin.class.getName();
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
            return "else";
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
            return new ElsePluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                 * Returns the Font Awesome icon class for visual tooling.
                 *
                 * @return icon css classes
                 */
        @Override
        public String getIcon() {
            return "fas fa-arrow-right";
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
            return "Control Flow";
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
            return new InputPort[0]; // No input ports - executes when if condition is false
        }
        
        /**
                 * Describes output ports exposed by this processor in tooling.
                 *
                 * @return configured output ports
                 */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Result from body execution (when if condition is false)", PortType.MIXED)
            };
        }
        
        /**
                 * Returns the primary port type for this processor node.
                 *
                 * @return port type constant
                 */
        @Override
        public PortType getPortType() {
            return PortType.MIXED;
        }
        
        /**
                 * Returns hover text for design surfaces.
                 *
                 * @return tooltip summary
                 */
        @Override
        public String getTooltip() {
            return "Executes body content when the preceding if condition is false. Provides fallback execution for conditional logic. Must be used within if element.";
        }
        
        /**
                 * Returns editor shortcuts associated with this processor.
                 *
                 * @return shortcut definitions (may be empty)
                 */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0]; // Detail plugin - no shortcuts
        }
        
        /**
                 * Returns accessibility hints for assistive tooling.
                 *
                 * @return accessibility metadata
                 */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Else Plugin",
                "Executes body content when the preceding if condition is false. Provides fallback execution for conditional logic.",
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
            return new ParentChildRelationship("if", true, "If"); // Required parent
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
     * Configuration schema for ElsePlugin.
     */
    public static class ElsePluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the else element";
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
            return new String[]{"id"};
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
            // Additional validation can be added here if needed
        }
    }

/**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new ElsePluginMetadata();
    }
    
/**
     * Returns the configuration schema for optional {@code id} and executable else body content.
     *
     * @return schema from {@link ElsePluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new ElsePluginMetadata().getConfigurationSchema();
    }

    /**
         * Accepts configuration; this processor requires no extra initialization state.
         *
         * @param configuration parsed else element configuration
         * @throws PluginException if initialization fails
         */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    /**
         * Ensures configuration is non-null before execution.
         *
         * @param configuration configuration to validate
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
         * Executes the else branch body. Parent {@link IfPlugin} / {@link CasePlugin} logic
         * decides whether this branch runs; this method only evaluates nested processors.
         *
         * @param context execution scope for nested processors
         * @return aggregated body result, or empty when the body yields nothing
         * @throws InterruptedException when a nested processor is interrupted
         */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // The parent If / Case executor decides whether this branch is selected.
        // Else itself is only responsible for executing its body.
        return executeBody(context);
    }
}





