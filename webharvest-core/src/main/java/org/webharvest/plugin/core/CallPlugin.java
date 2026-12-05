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
import org.webharvest.exception.ScraperExecutionExitException;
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
import org.webharvest.plugin.exceptions.IncludeExecutionException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
import org.webharvest.plugin.PluginBodyExecutor;
import org.webharvest.plugin.core.CallParamPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Function invocation processor - invokes a {@code &lt;function&gt;} by name with arguments.
 *
 * <p>
 * The {@code &lt;call&gt;} processor resolves a {@link FunctionPlugin} definition in the
 * configuration tree, evaluates {@code &lt;call-param&gt;} children to build arguments, runs the
 * function body in a fresh scope, and returns the function result. Parameters are exposed to
 * {@link CallParamPlugin} inside the function via local variables named {@code callParam} plus a
 * capitalized parameter name (for example {@code callParamUserId} for {@code userId}).
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Simple function call</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="fetchUser"&gt;
 *   &lt;def var="userId"&gt;&lt;call-param name="userId"/&gt;&lt;/def&gt;
 *   &lt;http url="https://api.example.com/user/${userId}"/&gt;
 * &lt;/function&gt;
 * &lt;def var="userData"&gt;
 *   &lt;call name="fetchUser"&gt;
 *     &lt;call-param name="userId"&gt;123&lt;/call-param&gt;
 *   &lt;/call&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Function with multiple parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;function name="buildUrl"&gt;
 *   &lt;def var="base"&gt;&lt;call-param name="baseUrl"/&gt;&lt;/def&gt;
 *   &lt;def var="path"&gt;&lt;call-param name="path"/&gt;&lt;/def&gt;
 *   &lt;def var="query"&gt;&lt;call-param name="query"/&gt;&lt;/def&gt;
 *   &lt;template&gt;${base}${path}?${query}&lt;/template&gt;
 * &lt;/function&gt;
 * &lt;call name="buildUrl"&gt;
 *   &lt;call-param name="baseUrl"&gt;https://api.example.com&lt;/call-param&gt;
 *   &lt;call-param name="path"&gt;/users&lt;/call-param&gt;
 *   &lt;call-param name="query"&gt;limit=10&amp;amp;offset=0&lt;/call-param&gt;
 * &lt;/call&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Required {@code name}</strong>: Function name (template-expanded via {@link org.webharvest.runtime.templaters.BaseTemplater})</li>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>{@code call-param} children</strong>: Named arguments; each child is executed and bound before the function body runs</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns the invoked function's result, preferring an explicit {@code &lt;return&gt;} value when
 * {@link ReturnPlugin} sets the per-call return flag; otherwise the last body expression result.
 * List and bracket-heavy values are normalized to simpler {@link NodeVariable} strings. When the
 * function name is missing after templating, the configuration tree is unavailable, the function
 * is not found, or an ordinary non-interruption execution exception occurs, returns {@link EmptyVariable}.
 * {@link org.webharvest.exception.ScraperExecutionExitException}, {@link InterruptedException}, and
 * {@link IncludeExecutionException} propagate; interruption restores the thread interrupt flag.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Lookup:</strong> Functions are matched by {@code name} anywhere under the root configuration tree</li>
 *   <li><strong>Parameter failures:</strong> Ordinary parameter-evaluation failures log a warning and bind {@link EmptyVariable}; exit, include, and interruption failures propagate</li>
 *   <li><strong>Scope:</strong> The function body runs inside {@link DynamicScopeContext#executeWithinNewContext}; caller locals are not visible unless passed as parameters</li>
 *   <li><strong>Validation:</strong> {@code name} must be non-empty at initialize and schema validation time</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;function&gt;} - Define callable functions ({@link FunctionPlugin})</li>
 *   <li>{@code &lt;call-param&gt;} - Pass arguments ({@link CallParamPlugin})</li>
 *   <li>{@code &lt;return&gt;} - Explicit function return ({@link ReturnPlugin})</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see FunctionPlugin
 * @see CallParamPlugin
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "call",
    description = "Call plugin that executes function calls",
    version = "2.2.0"
)
public class CallPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.CallPlugin");

    /**
     * Metadata for CallPlugin.
     * 
     * <p>Master plugin - allows call-param as children. Executes user-defined functions with parameters.</p>
     */
    public static class CallPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "call";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Call Function";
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
            return "Executes a user-defined function by name, passing parameters via call-param children. Functions must be defined using the function element before they can be called. Returns the function's return value or the result of its last expression.";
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
            CorePlugin annotation = CallPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "call", "function", "execution", "invocation", "master"};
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
            return CallPlugin.class.getName();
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
            return "call";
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
            return new CallPluginConfigurationSchema();
        }

        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-play-circle";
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
            return 200;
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
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("name", "Function name to call (from name attribute)", PortType.STRING, true)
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
            return "Executes a user-defined function by name, passing parameters via call-param children. Functions must be defined using the function element before they can be called. Returns the function's return value.";
        }

        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+C", "Add Call Function", false)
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
                "Call Function Plugin",
                "Executes a user-defined function by name, passing parameters via call-param children.",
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
         * Returns parent element requirements; Call is standalone.
         *
         * @return {@code null} when no parent is required
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }

        /**
         * Returns the visual-metadata child allow-list for master plugins.
         *
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"call-param"}; // Master plugin - allows call-param
        }
    }
    
    /**
     * Configuration schema for CallPlugin.
     */
    public static class CallPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Name of the function to call";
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
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() {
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
                },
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
                        return "Optional identifier for the call element";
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
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() {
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
            return new String[]{"call-param"}; // Master plugin - allows call-param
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

    private Map<String, Variable> functionParams = new HashMap<String, Variable>();
    private Variable functionResult = new NodeVariable("");

    /**
     * Validates configuration and records the target function name for logging.
     *
     * @param configuration parsed call element configuration
     * @throws PluginException when validation fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);

        LOGGER.info("CallPlugin initialized with function: {}", configuration.getProperty("name"));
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
     * Normalizes a return value to handle NodeVariable wrapping List and ListVariable.
     * Converts List representations like [item1, item2] to space-separated strings.
     */
    private Variable normalizeReturnValue(Variable value) {
        if (value == null || value instanceof EmptyVariable) {
            LOGGER.debug("normalizeReturnValue: value is null or EmptyVariable");
            return value;
        }
        
        // Handle ListVariable - extract last non-empty item
        if (value instanceof ListVariable) {
            ListVariable listResult = (ListVariable) value;
            List<Variable> items = listResult.toList();
            LOGGER.debug("normalizeReturnValue: ListVariable with {} items", items.size());
            // Find the last non-empty item
            for (int i = items.size() - 1; i >= 0; i--) {
                Variable item = items.get(i);
                if (item != null && !(item instanceof EmptyVariable) && !item.isEmpty()) {
                    LOGGER.debug("normalizeReturnValue: Found non-empty item at index {}: '{}'", i, item.toString());
                    return normalizeReturnValue(item); // Recursively normalize
                }
            }
            LOGGER.debug("normalizeReturnValue: No non-empty items in ListVariable");
            return EmptyVariable.INSTANCE;
        }
        
        // Handle NodeVariable wrapping List
        if (value instanceof NodeVariable) {
            NodeVariable nodeVar = (NodeVariable) value;
            Object wrapped = nodeVar.getWrappedObject();
            if (wrapped instanceof java.util.List) {
                java.util.List<?> list = (java.util.List<?>) wrapped;
                if (list.isEmpty()) {
                    return EmptyVariable.INSTANCE;
                } else if (list.size() == 1) {
                    Object singleItem = list.get(0);
                    // If single item is also a List, normalize it recursively
                    if (singleItem instanceof java.util.List) {
                        return normalizeReturnValue(new NodeVariable(singleItem));
                    }
                    return new NodeVariable(singleItem);
                } else {
                    // Join list items with space (remove brackets)
                    StringBuilder sb = new StringBuilder();
                    for (Object obj : list) {
                        if (sb.length() > 0) {
                            sb.append(' ');
                        }
                        // Remove brackets from string representation if present
                        // Handle nested brackets like [[item]] -> item
                        String str = obj != null ? obj.toString() : "";
                        // Remove all leading and trailing brackets
                        while (str.startsWith("[") && str.endsWith("]")) {
                            str = str.substring(1, str.length() - 1);
                        }
                        sb.append(str);
                    }
                    return new NodeVariable(sb.toString());
                }
            }
            // Also check if toString() contains brackets that need to be removed
            // This handles cases where BaseTemplater returns "Hello [Alice]" as a string
            // or "[Hello][World]" -> "Hello World"
            String strValue = nodeVar.toString();
            if (strValue != null && strValue.contains("[") && strValue.contains("]")) {
                // Try to clean up bracket patterns:
                // - "Hello [Alice]" -> "Hello Alice" (single bracket pair with space before)
                // - "[Hello][World]" -> "Hello World" (multiple bracket pairs)
                // - "Hello[World]" -> "Hello World" (bracket pair without space, add space)
                // Use regex to replace bracket patterns, preserving spaces
                String cleaned = strValue.replaceAll("\\s*\\[([^\\]]+)\\]\\s*", " $1 ");
                // Clean up multiple spaces
                cleaned = cleaned.replaceAll("\\s+", " ").trim();
                // If the entire string is wrapped in brackets, remove them
                if (cleaned.startsWith("[") && cleaned.endsWith("]")) {
                    cleaned = cleaned.substring(1, cleaned.length() - 1);
                }
                if (!cleaned.equals(strValue)) {
                    return new NodeVariable(cleaned);
                }
            }
        }
        
        // For other types, return as-is
        return value;
    }
    
    /**
     * Capitalize first letter of a string.
     */
    private String capitalize(String str) {
        if (str == null || str.isEmpty()) {
            return str;
        }
        return str.substring(0, 1).toUpperCase() + (str.length() > 1 ? str.substring(1) : "");
    }
    
    /**
     * Find function configuration in the configuration tree.
     */
    private PluginConfiguration findFunctionConfiguration(PluginConfigurationTree tree, String functionName) {
        if (tree == null) {
            return null;
        }
        
        PluginConfiguration config = tree.getConfiguration();
        if (config != null && "function".equals(config.getElementName())) {
            String name = config.getProperty("name");
            if (functionName.equals(name)) {
                return config;
            }
        }
        
        // Search in children
        for (PluginConfigurationTree child : tree.getChildren()) {
            PluginConfiguration found = findFunctionConfiguration(child, functionName);
            if (found != null) {
                return found;
            }
        }
        
        return null;
    }
    
    /**
     * Execute call-param elements and collect parameter values.
     */
    private Map<String, Variable> collectCallParams(PluginConfiguration callConfig, DynamicScopeContext context) 
            throws InterruptedException {
        Map<String, Variable> params = new HashMap<>();
        
        if (callConfig == null || !callConfig.hasChildren()) {
            return params;
        }
        
        for (PluginConfiguration child : callConfig.getChildren()) {
            if ("call-param".equals(child.getElementName())) {
                String paramName = child.getProperty("name");
                if (paramName != null && !paramName.isEmpty()) {
                    try {
                        // Create and execute CallParamPlugin to get parameter value
                        CallParamPlugin paramPlugin = new CallParamPlugin();
                        paramPlugin.initialize(child);
                        Variable paramValue = paramPlugin.execute(context);
                        params.put(paramName, paramValue);
                        LOGGER.debug("CallPlugin: Collected parameter '{}' = {} chars", 
                            paramName, paramValue != null ? paramValue.toString().length() : 0);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw interrupted;
                    } catch (ScraperExecutionExitException e) {
                        throw e;
                    } catch (Exception e) {
                        IncludeExecutionException.rethrowIfIncludeFailure(e);
                        LOGGER.warn("CallPlugin: Failed to execute call-param '{}': {}", paramName, e.getMessage());
                        params.put(paramName, EmptyVariable.INSTANCE);
                    }
                }
            }
        }
        
        return params;
    }

    /**
     * Resolves the function, evaluates call-param children, runs the function body in a new scope, and returns the result.
     *
     * @param context execution scope including the configuration tree
     * @return function return value, or {@link EmptyVariable} when the call cannot be completed
     * @throws InterruptedException when a nested processor is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.info("CallPlugin.doExecute: START");
        
        PluginConfiguration config = getConfiguration();
        
        // Get function name
        String functionName = BaseTemplater.evaluateToString(config.getProperty("name", ""), null, context);
        LOGGER.info("CallPlugin.doExecute: Function name: {}", functionName);
        
        if (functionName.isEmpty()) {
            LOGGER.error("CallPlugin.doExecute: No function name specified");
            return EmptyVariable.INSTANCE;
        }

        try {
            // Step 1: Find function configuration in the configuration tree
            PluginConfigurationTree configTree = context.getConfig() != null ? 
                context.getConfig().getConfigurationTree() : null;
            
            if (configTree == null) {
                LOGGER.error("CallPlugin: Configuration tree is null, cannot find function '{}'", functionName);
                return EmptyVariable.INSTANCE;
            }
            
            PluginConfiguration functionConfig = findFunctionConfiguration(configTree, functionName);
            if (functionConfig == null) {
                LOGGER.error("CallPlugin: Function '{}' not found in configuration tree", functionName);
                return EmptyVariable.INSTANCE;
            }
            
            LOGGER.debug("CallPlugin: Found function configuration for '{}'", functionName);
            
            // Step 2: Collect call-param values
            Map<String, Variable> callParams = collectCallParams(config, context);
            LOGGER.debug("CallPlugin: Collected {} parameters", callParams.size());
            
            // Step 3: Execute function body in a new scope with parameters
            // Clear functionResult before execution (in outer scope)
            context.setLocalVar("functionResult", EmptyVariable.INSTANCE);
            
            // Execute function body in new scope with parameters available
            Variable functionResult = context.executeWithinNewContext(() -> {
                // Set call-param values in the new scope
                // These will be accessible via CallParamPlugin inside the function
                // Use a valid variable name pattern: callParamName (starts with letter)
                LOGGER.info("CallPlugin: Setting {} parameters in function scope", callParams.size());
                for (Map.Entry<String, Variable> param : callParams.entrySet()) {
                    // Store parameters with a special prefix so CallParamPlugin can find them
                    // Variable name must start with letter, so we use "callParam" prefix
                    String paramVarName = "callParam" + capitalize(param.getKey());
                    context.setLocalVar(paramVarName, param.getValue());
                    int paramLength = param.getValue() != null ? param.getValue().toString().length() : 0;
                    LOGGER.info("CallPlugin: Set parameter '{}' = {} chars in function scope (as '{}')", 
                        new Object[]{param.getKey(), paramLength, paramVarName});
                }
                
                // Clear functionResult in the new scope
                // Use a flag to detect if ReturnPlugin was called
                // Variable name must start with letter (VariableName validation)
                String returnFlagName = "returnCalled" + capitalize(functionName);
                context.setLocalVar(returnFlagName, new NodeVariable("false"));
                context.setLocalVar("functionResult", EmptyVariable.INSTANCE);
                
                // Execute function body using PluginBodyExecutor
                PluginBodyExecutor executor = DefaultPluginBodyExecutor.forContext(context);
                Variable bodyResult = executor.executeBody(functionConfig, context);
                LOGGER.info("CallPlugin: Function '{}' body executed, bodyResult type: {}, isEmpty: {}, toString: '{}'", 
                    new Object[]{
                        functionName, 
                        bodyResult != null ? bodyResult.getClass().getSimpleName() : "null",
                        bodyResult != null ? bodyResult.isEmpty() : "null",
                        bodyResult != null ? bodyResult.toString() : "null"
                    });
                
                // Check if ReturnPlugin was called (it sets the flag)
                Variable returnFlag = context.getVar(returnFlagName);
                Variable genericFlag = context.getVar("returnPluginCalled");
                Variable explicitReturn = context.getVar("functionResult");
                
                LOGGER.info("CallPlugin: Function '{}' - returnFlag: {}, genericFlag: {}, explicitReturn: {} (type: {})", 
                    new Object[]{
                        functionName,
                        returnFlag != null ? returnFlag.toString() : "null",
                        genericFlag != null ? genericFlag.toString() : "null",
                        explicitReturn != null ? explicitReturn.toString() : "null",
                        explicitReturn != null ? explicitReturn.getClass().getSimpleName() : "null"
                    });
                
                boolean returnWasCalled = (returnFlag != null && returnFlag.toString().equals("true")) ||
                                        (genericFlag != null && genericFlag.toString().equals("true"));
                
                if (returnWasCalled) {
                    // ReturnPlugin was called, use its value (even if EmptyVariable)
                    // Normalize the return value to handle NodeVariable wrapping List
                    Variable normalizedReturn = normalizeReturnValue(explicitReturn);
                    String returnValue = normalizedReturn != null ? normalizedReturn.toString() : "null";
                    LOGGER.info("CallPlugin: Function '{}' returned explicit value via <return> (may be empty): '{}'", 
                        functionName, returnValue);
                    return normalizedReturn != null ? normalizedReturn : EmptyVariable.INSTANCE;
                } else if (explicitReturn != null && !(explicitReturn instanceof EmptyVariable)) {
                    // Fallback: explicitReturn has value but flag wasn't set (shouldn't happen)
                    Variable normalizedReturn = normalizeReturnValue(explicitReturn);
                    LOGGER.info("CallPlugin: Function '{}' returned value (flag not set): '{}'", 
                        functionName, normalizedReturn != null ? normalizedReturn.toString() : "null");
                    return normalizedReturn != null ? normalizedReturn : explicitReturn;
                }
                
                // Otherwise, return the last expression result
                // Normalize bodyResult to handle ListVariable and NodeVariable wrapping List
                Variable normalizedBodyResult = normalizeReturnValue(bodyResult);
                LOGGER.info("CallPlugin: Function '{}' returned last expression result: '{}' (normalized from '{}')", 
                    new Object[]{
                        functionName,
                        normalizedBodyResult != null ? normalizedBodyResult.toString() : "null",
                        bodyResult != null ? bodyResult.toString() : "null"
                    });
                return normalizedBodyResult != null ? normalizedBodyResult : EmptyVariable.INSTANCE;
            });
            
            LOGGER.info("CallPlugin.doExecute: Function '{}' executed, result: {} chars", 
                functionName, functionResult != null ? functionResult.toString().length() : 0);
            
            // Normalize final result
            Variable normalizedResult = normalizeReturnValue(functionResult);
            return normalizedResult != null ? normalizedResult : EmptyVariable.INSTANCE;
            
        } catch (ScraperExecutionExitException e) {
            throw e;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (Exception e) {
            IncludeExecutionException.rethrowIfIncludeFailure(e);
            LOGGER.error("CallPlugin.doExecute: Error executing function call '{}': {}", 
                functionName, e.getMessage());
            LOGGER.error("CallPlugin.doExecute: Exception details", e);
            return EmptyVariable.INSTANCE;
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new CallPluginMetadata();
    }

    /**
     * Returns the configuration schema for required {@code name}, optional {@code id}, and call-param children.
     *
     * @return schema from {@link CallPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new CallPluginMetadata().getConfigurationSchema();
    }

    /**
     * Legacy test hook that stores a function result on this plugin instance (not used during normal execution).
     *
     * @param result result value to store
     */
    public void setFunctionResult(Variable result) {
        this.functionResult = result;
    }

    /**
     * Legacy test hook that records a parameter on this plugin instance (not used during normal execution).
     *
     * @param name parameter name (may be {@code null}; stored when non-null key is used)
     * @param value parameter value (may be {@code null})
     */
    public void addFunctionParam(String name, Variable value) {
        functionParams.put(name, value);
        LOGGER.debug("CallPlugin: Added function parameter '{}' = {}", name, value);
    }
}