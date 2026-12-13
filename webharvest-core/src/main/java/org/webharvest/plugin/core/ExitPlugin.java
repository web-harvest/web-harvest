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

import org.webharvest.Harvester;
import org.webharvest.events.ScraperExecutionExitEvent;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.runtime.composition.RuntimeEventPort;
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
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;

/**
 * Conditional scraper exit processor - terminates execution when a boolean condition is true.
 *
 * <p>
 * The {@code &lt;exit&gt;} processor evaluates the optional {@code condition} attribute (default
 * {@code true}), and when the result is boolean-true publishes a {@link org.webharvest.events.ScraperExecutionExitEvent}
 * through the execution context {@link RuntimeEventPort} and throws {@link ScraperExecutionExitException}. When
 * an execution owner is supplied by the host adapter, the exit event is addressed to that
 * {@link Harvester}; otherwise a scope-neutral event is published for legacy instances.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Exit on empty response</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 *   &lt;if condition="${empty(response)}"&gt;
 *     &lt;exit message="API returned empty response - terminating"/&gt;
 *   &lt;/if&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Exit when quota reached</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 *   &lt;if condition="${requestCount >= 100}"&gt;
 *     &lt;exit message="Request quota reached (100 requests)"/&gt;
 *   &lt;/if&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code condition}</strong>: Evaluated with {@link BaseTemplater}; empty or null defaults to {@code true}</li>
 *   <li><strong>Optional {@code message}</strong>: Evaluated when exit triggers; included in the event and exception (defaults to empty)</li>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns {@link EmptyVariable} when the condition is not boolean-true; otherwise throws
 * {@link ScraperExecutionExitException} and never returns normally.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Condition evaluation</strong>: Uses {@link BaseTemplater#evaluateToString(String, org.webharvest.runtime.scripting.ScriptingLanguage, DynamicScopeContext)} with a {@code null} scripting language parameter</li>
 *   <li><strong>Boolean parsing</strong>: {@link org.webharvest.utils.CommonUtil#isBooleanTrue(String)} decides whether exit triggers</li>
 *   <li><strong>Message evaluation</strong>: The message attribute is templated when exit triggers; null becomes empty</li>
 *   <li><strong>Event publication</strong>: Posts {@link org.webharvest.events.ScraperExecutionExitEvent} before throwing</li>
 *   <li><strong>Execution ownership</strong>: When the host supplies an owning {@link Harvester}, the event is addressed to that execution; concurrent harvesters do not observe foreign exit events</li>
 *   <li><strong>Legacy instances</strong>: When no execution owner is supplied, posts an unscoped exit event (for manually created plugin instances)</li>
 *   <li><strong>No continuation</strong>: Successful exit prevents subsequent siblings from running in the same execution path</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;if&gt;} - Conditional exit logic</li>
 *   <li>{@code &lt;return&gt;} - Exit from a function body only</li>
 *   <li>{@code &lt;try&gt;} - Ordinary failure handling (does not intercept {@link ScraperExecutionExitException})</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see ScraperExecutionExitException
 */
@CorePlugin(
    elementName = "exit",
    description = "Exit plugin that provides conditional exit functionality",
    version = "2.1.0",
    category = "Utilities"
)
public class ExitPlugin extends AbstractPlugin {

    /** Optional owner supplied by the host adapter; Core does not depend on host scope types. */
    private Harvester executionOwner;

    /**
     * Supplies the Harvester that owns this plugin's execution when available.
     *
     * @param owner execution owner supplied by the host adapter
     */
    public void setExecutionOwnerIfAbsent(Harvester owner) {
        if (executionOwner == null) {
            executionOwner = java.util.Objects.requireNonNull(owner, "Execution owner cannot be null");
        }
    }

    /**
     * Metadata for ExitPlugin.
     * 
     * <p>Standalone plugin - publishes a scoped exit event and throws {@link ScraperExecutionExitException} when the condition is true.</p>
     */
    public static class ExitPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "exit";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Exit";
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
            return "Immediately terminates scraper execution, optionally with a custom message. Supports conditional exit based on boolean expression. Useful for early termination on errors, completion conditions, or when specific data is found.";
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
            CorePlugin annotation = ExitPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "exit", "condition", "control-flow", "termination", "utility"};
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
            return ExitPlugin.class.getName();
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
            return "exit";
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
            return new ExitPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-stop-circle";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#EF4444"; // Red for termination/exit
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
                new InputPort("condition", "Boolean condition to evaluate (from condition attribute, default: true)", PortType.STRING, false),
                new InputPort("message", "Exit message (from message attribute)", PortType.STRING, false)
            };
        }
        
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0]; // No output - terminates execution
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
            return "Immediately terminates scraper execution, optionally with a custom message. Supports conditional exit based on boolean expression. Useful for early termination on errors or completion conditions.";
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
                "Exit Plugin",
                "Immediately terminates scraper execution, optionally with a custom message. Supports conditional exit based on boolean expression.",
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
         *
         * @return allowed child plugin ids (empty array here)
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // No children
        }
    }
    
    /**
     * Configuration schema for ExitPlugin.
     *
     * <p>Declares optional {@code condition} (default {@code true}), {@code message}, and {@code id}; no XML body.</p>
     */
    public static class ExitPluginConfigurationSchema implements PluginConfigurationSchema {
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
                     * Returns a description of this XML attribute's purpose.
                     *
                     * @return human-readable attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the exit element";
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
                     * Returns the XML attribute name.
                     *
                     * @return XML attribute name
                     */
                    @Override
                    public String getName() {
                        return "condition";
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
                        return "true";
                    }

                    /**
                     * Returns a description of this XML attribute's purpose.
                     *
                     * @return human-readable attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Condition to evaluate for exit. If true, exit will be triggered";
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
                     * Returns the XML attribute name.
                     *
                     * @return XML attribute name
                     */
                    @Override
                    public String getName() {
                        return "message";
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
                        return "";
                    }

                    /**
                     * Returns a description of this XML attribute's purpose.
                     *
                     * @return human-readable attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Optional message to include in the exit event";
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
            return new String[]{"id", "condition", "message"};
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
        return new ExitPluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code condition}, {@code message}, and {@code id}.
     *
     * @return schema from {@link ExitPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new ExitPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed exit element configuration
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
     * Evaluates {@code condition} and, when boolean-true, publishes
     * {@link org.webharvest.events.ScraperExecutionExitEvent} through the context
     * {@link RuntimeEventPort} and throws {@link ScraperExecutionExitException};
     * otherwise returns {@link EmptyVariable}.
     *
     * @param context execution scope for templating condition and message
     * @return {@link EmptyVariable} when the condition is not true
     * @throws InterruptedException when templating is interrupted
     * @throws IllegalStateException when the context has no {@link RuntimeEventPort}
     *         and an exit event must be published
     * @throws ScraperExecutionExitException when the condition evaluates to boolean-true
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        String condition = super.getConfiguration().getProperty("condition");
        if (condition == null || "".equals(condition)) {
            condition = "true";
        }

        // Evaluate condition using templater
        String evaluatedCondition = BaseTemplater.evaluateToString(condition, null, context);
        
        if (CommonUtil.isBooleanTrue(evaluatedCondition)) {
            String message = super.getConfiguration().getProperty("message");
            if (message == null) {
                message = "";
            }
            
            // Evaluate message using templater
            String evaluatedMessage = BaseTemplater.evaluateToString(message, null, context);
            if (evaluatedMessage == null) {
                evaluatedMessage = "";
            }
            
            RuntimeEventPort eventPort = context.getEventPort();
            if (eventPort == null) {
                throw new IllegalStateException(
                    "RuntimeEventPort is required to publish exit events");
            }
            // Legacy manually-created plugin instances may not have an execution owner.
            if (executionOwner == null) {
                eventPort.publish(new ScraperExecutionExitEvent(evaluatedMessage));
            } else {
                // Address the event to the exact Harvester that owns this scoped plugin.
                eventPort.publish(new ScraperExecutionExitEvent(
                    executionOwner, evaluatedMessage));
            }
            throw new ScraperExecutionExitException(evaluatedMessage);
        }

        return EmptyVariable.INSTANCE;
    }
}
