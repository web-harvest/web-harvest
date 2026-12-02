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
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;

/**
 * Function return processor - publishes an explicit value for the enclosing {@linkplain CallPlugin call}.
 *
 * <p>
 * The {@code &lt;return&gt;} element runs inside a function body while {@link CallPlugin} executes that
 * body in a nested scope. It evaluates child content, stores the result in the local variable
 * {@code functionResult}, and sets return flags ({@code returnPluginCalled} and any
 * {@code __returnCalled_*} scope keys) so {@link CallPlugin} can distinguish an explicit return
 * (including an intentionally empty value) from the fallback last-expression result.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Early return from function</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="findProduct"&gt;
 *   &lt;def var="query"&gt;&lt;call-param name="query"/&gt;&lt;/def&gt;
 *   &lt;loop item="product" maxloops="100"&gt;
 *     &lt;def var="name"&gt;&lt;xpath expression=".//name/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *     &lt;if condition="${name == query}"&gt;
 *       &lt;return&gt;${product}&lt;/return&gt;
 *     &lt;/if&gt;
 *   &lt;/loop&gt;
 *   &lt;return&gt;NOT_FOUND&lt;/return&gt;
 * &lt;/function&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Conditional return</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="validateEmail"&gt;
 *   &lt;def var="email"&gt;&lt;call-param name="email"/&gt;&lt;/def&gt;
 *   &lt;if condition="${empty(email)}"&gt;
 *     &lt;return&gt;false&lt;/return&gt;
 *   &lt;/if&gt;
 *   &lt;return&gt;true&lt;/return&gt;
 * &lt;/function&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Body</strong>: Value expression propagated to {@code functionResult}</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * This processor always returns {@link EmptyVariable} to its parent body executor because the
 * meaningful value is published through {@code functionResult} for {@link CallPlugin}. When no
 * {@code &lt;return&gt;} runs, {@link CallPlugin} uses the last body expression instead.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Function scope only</strong> — meaningful when a function body is running under {@link CallPlugin}</li>
 *   <li><strong>Flag contract</strong> — sets {@code returnPluginCalled} to {@code true} and mirrors function-specific flags when present</li>
 *   <li><strong>Empty returns</strong> — explicit {@linkplain EmptyVariable} values still count as returns when flags are set</li>
 *   <li><strong>Nested calls</strong> — each invocation clears and repopulates {@code functionResult} in its own nested scope</li>
 *   <li><strong>Not {@code exit}</strong> — returns from the function invocation only; does not stop the whole scraper</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;function&gt;} - Function definition ({@link FunctionPlugin})</li>
 *   <li>{@code &lt;call&gt;} - Consumes {@code functionResult} ({@link CallPlugin})</li>
 *   <li>{@code &lt;exit&gt;} - Aborts the entire scraper run</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see FunctionPlugin
 * @see CallPlugin
 */
@CorePlugin(
    elementName = "return",
    description = "Return plugin that sets the return value for function calls",
    version = "2.2.0",
    category = "Utilities"
)
public class ReturnPlugin extends AbstractPlugin {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(ReturnPlugin.class);

    /**
     * Metadata for ReturnPlugin.
     * 
     * <p>Detail plugin - used inside function definitions to explicitly return a value and exit the function.</p>
     */
    public static class ReturnPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "return";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Return";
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
            return "Explicitly sets function return value and immediately exits the function. Used inside function definitions to return computed results. If no return is used, the function returns the result of its last expression.";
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
            CorePlugin annotation = ReturnPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "return", "function", "control-flow", "detail"};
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
            return ReturnPlugin.class.getName();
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
            return "return";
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
            return new ReturnPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-arrow-left";
        }

        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#8B5CF6"; // Purple for functions
        }

        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Functions & Scripting";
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
                new InputPort("value", "Return value (from body content)", PortType.MIXED, false)
            };
        }

        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports (empty because values flow via scope variables)
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0]; // No output - terminates function execution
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
            return "Explicitly sets function return value and immediately exits the function. Used inside function definitions to return computed results. Must be used within function element.";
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
                "Return Plugin",
                "Explicitly sets function return value and immediately exits the function. Used inside function definitions.",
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
         * @return parent relationship requiring {@code function}
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return new ParentChildRelationship("function", true, "Function"); // Required parent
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
     * Configuration schema for ReturnPlugin.
     */
    public static class ReturnPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the return element";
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

                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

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
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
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
         * Return has no required attributes beyond optional {@code id}.
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            // Return plugin doesn't have complex validation
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new ReturnPluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id} and return body content.
     *
     * @return schema from {@link ReturnPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new ReturnPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed return element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Return plugin doesn't need complex initialization
    }

    /**
     * Evaluates return body content and publishes {@code functionResult} for {@link CallPlugin}.
     *
     * @param context function invocation scope created by {@link CallPlugin}
     * @return {@link EmptyVariable}; callers read {@code functionResult} instead
     * @throws InterruptedException when nested body evaluation is interrupted
     */
    @Override
    protected Variable executeBody(DynamicScopeContext context) throws InterruptedException {
        // ReturnPlugin should return the child element value directly, not use BodyProcessor
        return doExecute(context);
    }

    /**
     * Evaluates child content, stores {@code functionResult}, and sets return flags consumed by {@link CallPlugin}.
     *
     * @param context function invocation scope created by {@link CallPlugin}
     * @return {@link EmptyVariable} after publishing the explicit return value
     * @throws InterruptedException when nested body evaluation is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Execute child elements to get return value
        Variable returnValue = executeChildElementsDirectly(context);
        
        LOGGER.info("ReturnPlugin.doExecute: returnValue type: {}, value: '{}'", 
            returnValue != null ? returnValue.getClass().getSimpleName() : "null",
            returnValue != null ? returnValue.toString() : "null");
        
        // Set the return value in context for CallPlugin to pick up
        context.setLocalVar("functionResult", returnValue);
        
        // Set flag to indicate that ReturnPlugin was called
        // This allows CallPlugin to distinguish between "no return" and "return with empty value"
        // Variable name must start with letter (VariableName validation)
        context.setLocalVar("returnPluginCalled", new org.webharvest.runtime.variables.NodeVariable("true"));
        LOGGER.info("ReturnPlugin: Set generic flag 'returnPluginCalled'");
        
        // Also try to find and set function-specific flag if it exists
        // This is a best-effort approach - if we can't find it, the generic flag will work
        try {
            for (org.webharvest.utils.KeyValuePair<org.webharvest.runtime.variables.Variable> pair : context) {
                String key = pair.getKey();
                if (key != null && key.startsWith("__returnCalled_")) {
                    context.setLocalVar(key, new org.webharvest.runtime.variables.NodeVariable("true"));
                    LOGGER.info("ReturnPlugin: Set function-specific flag: {}", key);
                    break;
                }
            }
        } catch (Exception e) {
            // If iteration fails, generic flag is still set
            LOGGER.warn("ReturnPlugin: Failed to find function-specific flag: {}", e.getMessage());
        }
        
        LOGGER.info("ReturnPlugin: Set functionResult and flags");
        return EmptyVariable.INSTANCE;
    }

    /**
     * Execute child elements directly in the same context (v2.2.x ULTRA-LEAN)
     * Uses new architecture: PluginBodyExecutor
     */
    private Variable executeChildElementsDirectly(DynamicScopeContext context) throws InterruptedException {
        // v2.2.x: Use AbstractPlugin.executeBody() which uses PluginBodyExecutor
        return super.executeBody(context);
    }

    /**
     * Ensures configuration is acceptable; return elements have no required attributes beyond optional {@code id}.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        // Return plugin doesn't have complex configuration validation
    }
}
