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
import org.webharvest.runtime.variables.Variable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Function call parameter processor for passing and reading named arguments.
 *
 * <p>
 * The {@code &lt;call-param&gt;} element serves two roles. As a child of {@code &lt;call&gt;}, it
 * evaluates body content and supplies a parameter value to {@link CallPlugin}. Inside a
 * {@code &lt;function&gt;} body (typically nested in {@code &lt;def&gt;}), it retrieves the value
 * {@link CallPlugin} bound in the function scope under {@code callParam} plus a capitalized
 * parameter name (for example {@code callParamUserId} for {@code userId}).
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Simple parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="greet"&gt;
 *   &lt;def var="name"&gt;&lt;call-param name="userName"/&gt;&lt;/def&gt;
 *   &lt;def var="greeting"&gt;Hello, ${name}!&lt;/def&gt;
 *   &lt;return&gt;${greeting}&lt;/return&gt;
 * &lt;/function&gt;
 *
 * &lt;def var="message"&gt;
 *   &lt;call name="greet"&gt;
 *     &lt;call-param name="userName"&gt;John&lt;/call-param&gt;
 *   &lt;/call&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Complex parameter values</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="fetchProduct"&gt;
 *   &lt;def var="id"&gt;&lt;call-param name="productId"/&gt;&lt;/def&gt;
 *   &lt;def var="apiUrl"&gt;https://api.example.com/products/${id}&lt;/def&gt;
 *   &lt;def var="response"&gt;
 *     &lt;http url="${apiUrl}"/&gt;
 *   &lt;/def&gt;
 *   &lt;return&gt;${response}&lt;/return&gt;
 * &lt;/function&gt;
 *
 * &lt;call name="fetchProduct"&gt;
 *   &lt;call-param name="productId"&gt;
 *     &lt;xpath expression="//product/@id"&gt;
 *       &lt;html-to-xml&gt;${catalog}&lt;/html-to-xml&gt;
 *     &lt;/xpath&gt;
 *   &lt;/call-param&gt;
 * &lt;/call&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 3: Multiple parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="formatPrice"&gt;
 *   &lt;def var="amount"&gt;&lt;call-param name="price"/&gt;&lt;/def&gt;
 *   &lt;def var="curr"&gt;&lt;call-param name="currency"/&gt;&lt;/def&gt;
 *   &lt;return&gt;${curr} ${amount}&lt;/return&gt;
 * &lt;/function&gt;
 *
 * &lt;call name="formatPrice"&gt;
 *   &lt;call-param name="price"&gt;19.99&lt;/call-param&gt;
 *   &lt;call-param name="currency"&gt;USD&lt;/call-param&gt;
 * &lt;/call&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Required {@code name}</strong>: Logical parameter name; drives scope variable lookup inside functions</li>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Body</strong>: Value expression when defining arguments under {@code &lt;call&gt;}</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Under {@code &lt;call&gt;}, returns evaluated body content via {@link AbstractPlugin#getBodyTextContent}.
 * Inside a function, returns the bound parameter when present in scope; otherwise evaluates the body.
 * Missing or blank {@code name} yields {@link EmptyVariable}; empty body content yields {@link EmptyVariable}.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Binding:</strong> {@link CallPlugin} stores each argument as {@code callParam} plus a capitalized {@code name} before the function body runs</li>
 *   <li><strong>Collection:</strong> {@link CallPlugin} executes child {@code call-param} elements to build the argument map before invocation</li>
 *   <li><strong>Parents:</strong> Required under {@code &lt;call&gt;} when passing values; allowed under {@code &lt;def&gt;} when reading values inside functions</li>
 *   <li><strong>Validation:</strong> {@code name} must be non-empty at initialize and schema validation time</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;call&gt;} - Function invocation ({@link CallPlugin})</li>
 *   <li>{@code &lt;function&gt;} - Function definition ({@link FunctionPlugin})</li>
 *   <li>{@code &lt;return&gt;} - Explicit function return ({@link ReturnPlugin})</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see CallPlugin
 * @see FunctionPlugin
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "call-param",
    description = "CallParam plugin that provides function call parameter functionality",
    version = "2.1.0"
)
public class CallParamPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(CallParamPlugin.class);

    /**
     * Metadata for CallParamPlugin.
     *
     * <p>Detail plugin - requires {@code call} as parent when passing arguments. Defines function call parameters.</p>
     */
    public static class CallParamPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "call-param";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Call Parameter";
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
            return "Defines parameters passed to functions when calling them. Must be used within call element. Parameters can be simple values, expressions, or complex data structures. The parameter value is evaluated from the body content and passed to the function.";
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
            CorePlugin annotation = CallParamPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "call-param", "parameter", "function", "call", "detail"};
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
            return CallParamPlugin.class.getName();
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
            return "call-param";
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
            return new CallParamPluginConfigurationSchema();
        }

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
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("name", "Parameter name (from name attribute)", PortType.STRING, true),
                new InputPort("value", "Parameter value (from body content)", PortType.MIXED, false)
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
                new OutputPort("output", "Parameter definition passed to parent call", PortType.MIXED)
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
            return "Defines parameters passed to functions when calling them. Must be used within call element. Parameters can be simple values, expressions, or complex data structures.";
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
                "Call Parameter Plugin",
                "Defines parameters passed to functions when calling them. Must be used within call element.",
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
         * @return parent relationship requiring {@code call}
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return new ParentChildRelationship("call", true, "Call Function"); // Required parent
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
     * Configuration schema for CallParamPlugin.
     */
    public static class CallParamPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the call-param element";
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
                        return "Name of the parameter";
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
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
        }

        /**
         * Returns acceptable parent element names for structural validation.
         * {@code call} when supplying arguments; {@code def} when reading parameters inside a function.
         *
         * @return parent element names
         */
        @Override
        public String[] getRequiredParents() {
            // call-param can appear in two contexts:
            // 1. Directly in <call> - defining parameter value
            // 2. In <function> (inside <def>) - retrieving parameter value
            // We allow both "call" and "def" as parents, but validation will check
            // if "def" is within "function" context
            return new String[]{"call", "def"};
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
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new CallParamPluginMetadata();
    }

    /**
     * Returns the configuration schema for required {@code name}, optional {@code id}, and body content.
     *
     * @return schema from {@link CallParamPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new CallParamPluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration before execution.
     *
     * @param configuration parsed call-param element configuration
     * @throws PluginException when validation fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Ensures configuration is non-null and {@code name} is present and non-blank.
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
    }

    /**
     * Resolves a parameter value for {@link CallPlugin} or reads a bound argument inside a function.
     * When {@code callParam} plus a capitalized {@code name} exists in the execution scope, returns that
     * variable; otherwise evaluates body content for use under {@code &lt;call&gt;}.
     *
     * @param context execution scope for variable lookup and nested processors
     * @return parameter value, or {@link EmptyVariable} when {@code name} is blank or body yields nothing
     * @throws InterruptedException when nested body evaluation is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        String paramName = config.getProperty("name", "");

        if (paramName.isEmpty()) {
            LOGGER.warn("CallParamPlugin: No parameter name specified");
            return EmptyVariable.INSTANCE;
        }

        // Check if we're inside a function (retrieving parameter value)
        // Look for parameter in context with special prefix
        // Variable name must start with letter, so we use "callParam" + capitalized name
        String capitalizedName = paramName.substring(0, 1).toUpperCase() +
            (paramName.length() > 1 ? paramName.substring(1) : "");
        String paramVarName = "callParam" + capitalizedName;
        Variable paramValue = context.getVar(paramVarName);

        if (paramValue != null) {
            // We're inside a function, retrieving a parameter value
            int paramLength = paramValue.toString().length();
            LOGGER.info("CallParamPlugin: Retrieved parameter '{}' from function call ({} chars, var: '{}')",
                new Object[]{paramName, paramLength, paramVarName});
            return paramValue;
        }

        LOGGER.info("CallParamPlugin: Parameter '{}' not found in context (looking for '{}'), executing body",
            new Object[]{paramName, paramVarName});

        // We're in a <call> element, executing body to get parameter value
        // Use getBodyTextContent() to handle both text content and child plugins
        paramValue = super.getBodyTextContent(context);

        if (paramValue == null || paramValue instanceof EmptyVariable) {
            LOGGER.debug("CallParamPlugin: Parameter '{}' has empty value", paramName);
            return EmptyVariable.INSTANCE;
        }

        LOGGER.info("CallParamPlugin: Parameter '{}' = {} chars (from body)", paramName, paramValue.toString().length());
        return paramValue;
    }
}