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
 * Function definition processor - registers a named function body for {@linkplain CallPlugin invocation}.
 *
 * <p>
 * The {@code &lt;function&gt;} element declares a reusable body that {@link CallPlugin} resolves by
 * matching the {@code name} attribute anywhere in the configuration tree. Execution of this
 * processor does <strong>not</strong> run the nested function body; it only records that the function
 * name was visited (as a placeholder local variable) so configuration-order tests and diagnostics
 * can observe registration. The actual body runs when {@code &lt;call&gt;} executes the stored
 * {@link PluginConfiguration} inside a fresh scope.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Simple function</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="getCurrentDate"&gt;
 *   ${_date}
 * &lt;/function&gt;
 * &lt;def var="timestamp"&gt;
 *   &lt;call name="getCurrentDate"/&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Function with parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="fetchProduct"&gt;
 *   &lt;def var="productId"&gt;&lt;call-param name="productId"/&gt;&lt;/def&gt;
 *   &lt;http url="https://api.example.com/product/${productId}"/&gt;
 * &lt;/function&gt;
 * &lt;def var="product1"&gt;&lt;call name="fetchProduct"&gt;&lt;call-param name="productId"&gt;123&lt;/call-param&gt;&lt;/call&gt;&lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 3: Explicit return</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="greet"&gt;
 *   &lt;def var="who"&gt;&lt;call-param name="userName"/&gt;&lt;/def&gt;
 *   &lt;return&gt;Hello, ${who}!&lt;/return&gt;
 * &lt;/function&gt;
 * &lt;def var="msg"&gt;&lt;call name="greet"&gt;&lt;call-param name="userName"&gt;Ada&lt;/call-param&gt;&lt;/call&gt;&lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Required {@code name}</strong>: Function identifier; used for tree lookup and scope registration</li>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Body children</strong>: Executable logic when invoked; may include {@code call-param} markers and {@linkplain ReturnPlugin return}</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns {@link EmptyVariable} after registering the function name in the current scope. Invocation
 * results are produced by {@link CallPlugin}, not by this definition step.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Declaration vs execution</strong> — this plugin registers; {@link CallPlugin} executes the body later</li>
 *   <li><strong>Discovery</strong> — {@link CallPlugin} locates {@code &lt;function&gt;} nodes by {@code name} in {@link org.webharvest.definition.PluginConfigurationTree}</li>
 *   <li><strong>Registration marker</strong> — sets a local variable named after the function to {@link EmptyVariable} as a visited placeholder</li>
 *   <li><strong>Parameters</strong> — {@link CallParamPlugin} reads arguments bound by {@link CallPlugin} as {@code callParam} plus a capitalized name</li>
 *   <li><strong>Returns</strong> — implicit last expression or explicit {@link ReturnPlugin}; see {@link CallPlugin} for propagation rules</li>
 *   <li><strong>Validation</strong> — schema validation rejects empty {@code name} and non-identifier patterns; initialize validation also permits hyphen in {@code name}</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;call&gt;} - Function invocation ({@link CallPlugin})</li>
 *   <li>{@code &lt;call-param&gt;} - Parameters ({@link CallParamPlugin})</li>
 *   <li>{@code &lt;return&gt;} - Explicit function return ({@link ReturnPlugin})</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see CallPlugin
 * @see CallParamPlugin
 * @see ReturnPlugin
 */
@CorePlugin(
    elementName = "function",
    description = "Function plugin that defines user-defined functions",
    version = "2.1.0"
)
public class FunctionPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.FunctionPlugin");

    /**
     * Metadata for FunctionPlugin.
     * 
     * <p>Master plugin - allows call-param and return as children. Defines reusable functions with parameters.</p>
     */
    public static class FunctionPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "function";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Function";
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
            return "Defines reusable functions with parameters that can be called from other parts of the configuration. Functions encapsulate logic, accept parameters via call-param, and can return values using return. Essential for code reuse and modular scraper design.";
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
            CorePlugin annotation = FunctionPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "function", "definition", "custom", "reusable", "master"};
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
            return FunctionPlugin.class.getName();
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
            return "function";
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
            return new FunctionPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-cube";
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
            return 240;
        }

        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 200;
        }

        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("name", "Function name (from name attribute)", PortType.STRING, true)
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
                new OutputPort("output", "Function return value", PortType.MIXED)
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
            return "Defines reusable functions with parameters that can be called from other parts of the configuration. Functions encapsulate logic, accept parameters via call-param, and can return values using return. Essential for code reuse and modular scraper design.";
        }

        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+F", "Add Function", false)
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
                "Function Plugin",
                "Defines reusable functions with parameters that can be called from other parts of the configuration.",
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
         * @return {@code null} because function definitions are standalone master elements
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }

        /**
         * Returns the visual-metadata child allow-list (not the full XML body schema).
         * This implementation lists declared structural children; nested body processors are
         * governed by {@link PluginConfigurationSchema#getAllowedSubElements()}.
         *
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"call-param", "return"}; // Master plugin - allows call-param and return
        }
    }
    
    /**
     * Configuration schema for FunctionPlugin.
     */
    public static class FunctionPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the function element";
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
                        return "Name of the function to define";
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
                        return "^[a-zA-Z_][a-zA-Z0-9_]*$";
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
         *
         * Permits {@code call-param} for parameter declarations and {@code return} for explicit exits.
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"call-param", "return"}; // Master plugin - allows call-param and return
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
            return new String[]{"name"};
        }

        /**
         * Performs schema-level validation before execution.
         *
         * Requires a non-empty {@code name} matching the identifier pattern.
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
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
            
            if (!name.matches("^[a-zA-Z_][a-zA-Z0-9_]*$")) {
                throw new PluginValidationException("Name must be a valid identifier");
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
        return new FunctionPluginMetadata();
    }

    /**
     * Returns the configuration schema for required {@code name}, optional {@code id}, and function body content.
     *
     * @return schema from {@link FunctionPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new FunctionPluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration before the definition element is considered initialized.
     *
     * @param configuration parsed function element configuration
     * @throws PluginException when validation fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Ensures configuration is non-null and {@code name} is present and matches the initialize-time pattern.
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
        
        if (!name.matches("^[a-zA-Z_][a-zA-Z0-9_-]*$")) {
            throw new PluginValidationException("Name must be a valid identifier");
        }
    }

    /**
     * Registers the function name in the current scope without executing the function body.
     * {@link CallPlugin} resolves the executable {@link PluginConfiguration} from the configuration tree.
     *
     * @param context execution scope receiving the placeholder registration variable
     * @return {@link EmptyVariable}; invocation results come from {@link CallPlugin}
     * @throws InterruptedException when nested work is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        // Get function name - using the same logic as original FunctionProcessor
        String functionName = config.getProperty("name", "");
        if (functionName.isEmpty()) {
            LOGGER.warn("No function name specified for function plugin");
            return EmptyVariable.INSTANCE;
        }
        
        // Log debug information instead of setting properties
        LOGGER.debug("Defining function: {}", functionName);
        
        try {
            // Store function configuration reference for CallPlugin
            // We mark that the function exists by storing a placeholder variable
            // CallPlugin will look up the function configuration from the configuration tree
            context.setLocalVar(functionName, EmptyVariable.INSTANCE);
            
            LOGGER.debug("Function definition completed: {}", functionName);
            LOGGER.debug("Function '{}' is now available for calling", functionName);
            
            return EmptyVariable.INSTANCE;
            
        } catch (Exception e) {
            LOGGER.error("Error during function definition", e);
            return EmptyVariable.INSTANCE;
        }
    }
}
