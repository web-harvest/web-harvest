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
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF THE POSSIBILITY
 * OF SUCH DAMAGE.
 */

package org.webharvest.plugin.core;

import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.VisualPluginMetadata;
import org.webharvest.plugin.InputPort;
import org.webharvest.plugin.OutputPort;
import org.webharvest.plugin.PortType;
import org.webharvest.plugin.KeyboardShortcut;
import org.webharvest.plugin.AccessibilityMetadata;
import org.webharvest.plugin.LinkedServiceMetadata;
import org.webharvest.plugin.ParentChildRelationship;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.annotations.ExpressionCapable;
import org.webharvest.plugin.annotations.UiField;
import org.webharvest.plugin.annotations.UiFieldKind;
import org.webharvest.plugin.annotations.UiTool;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.IncludeExecutionException;
import org.webharvest.plugin.metadata.CatalogUiToolMarkers;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;
import org.webharvest.runtime.templaters.BaseTemplater;
// REMOVED in v2.2.x
import org.webharvest.definition.XmlNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Variable definition plugin - defines or replaces a variable binding in the current execution scope.
 *
 * <p>
 * The {@code &lt;def&gt;} element is one of the most fundamental processors in WebHarvest.
 * It writes with {@link DynamicScopeContext#setLocalVar(String, Variable)}. A definition in a nested
 * scope may shadow a parent binding, but it does not update that parent binding. Values are available
 * to subsequent processors in the same scope through variable references ({@code ${varname}}).
 * </p>
 *
 * <h2>Variable Value Sources</h2>
 * <p>Variable value can be provided in three ways (in order of precedence):</p>
 * <ol>
 *   <li><strong>value attribute:</strong> Direct value assignment with template interpolation</li>
 *   <li><strong>Child processors:</strong> Result of executing nested processors</li>
 *   <li><strong>Text content:</strong> Plain text or text with variable interpolation</li>
 * </ol>
 *
 * <h3>Template Interpolation (v2.2.x Enhancement)</h3>
 * <p>
 * All value sources support template interpolation, allowing you to reference
 * other variables using {@code ${varname}} syntax. This applies to both the
 * {@code value} attribute and text content.
 * </p>
 *
 * <h3>Variable Scope</h3>
 * <p>
 * Variables are stored in the current execution scope and are accessible to:
 * </p>
 * <ul>
 *   <li>All subsequent processors in the same scope</li>
 *   <li>Child scopes (nested processors)</li>
 *   <li>Template expressions using {@code ${varname}} syntax</li>
 *   <li>Script processors via context API</li>
 * </ul>
 * <p>
 * Variables defined inside functions or loop iterations are local to that scope and do not
 * overwrite a same-named binding in an enclosing scope. Use a value-returning composition to
 * collect results; the legacy {@code &lt;set-var&gt;} processor is the in-place update operation.
 * </p>
 *
 * <h3>Usage Examples</h3>
 *
 * <h4>Example 1: Simple string value</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="apiKey" value="abc123xyz"/&gt;
 *
 * &lt;!-- Use the variable --&gt;
 * &lt;http url="https://api.example.com?key=${apiKey}"/&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h4>Example 2: Value from child processor (HTTP response)</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="htmlContent"&gt;
 *   &lt;http url="https://example.com"/&gt;
 * &lt;/def&gt;
 *
 * &lt;!-- Extract data from stored HTML --&gt;
 * &lt;def var="title"&gt;
 *   &lt;xpath expression="//title/text()"&gt;
 * &lt;html-to-xml&gt;${htmlContent}&lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h4>Example 3: Template interpolation in value attribute</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="baseUrl" value="https://example.com"/&gt;
 * &lt;def var="apiPath" value="/api/v1"/&gt;
 *
 * &lt;!-- Combine variables --&gt;
 * &lt;def var="fullUrl" value="${baseUrl}${apiPath}/users"/&gt;
 * &lt;!-- Result: https://example.com/api/v1/users --&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h4>Example 4: Text content with interpolation</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="firstName" value="John"/&gt;
 * &lt;def var="lastName" value="Doe"/&gt;
 *
 * &lt;def var="fullName"&gt;Hello, ${firstName} ${lastName}!&lt;/def&gt;
 * &lt;!-- Result: Hello, John Doe! --&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h4>Example 5: Complex value from multiple processors</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="productData"&gt;
 *   &lt;http url="https://api.example.com/product/123"/&gt;
 *   &lt;json-to-xml&gt;${http}&lt;/json-to-xml&gt;
 *   &lt;xpath expression="//product/name/text()"/&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h4>Example 6: Scope-local variables inside a loop</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="prefix" value="product-"/&gt;
 *
 * &lt;loop item="product" index="i" maxloops="100"&gt;
 *   &lt;def var="label" value="${prefix}${i}"/&gt;
 *   &lt;file path="labels.txt" action="append"&gt;${label}&lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * <p>The {@code label} binding is local to each loop iteration and is discarded when that
 * iteration scope ends; the outer {@code prefix} binding remains visible but unchanged.</p>
 *
 * <h3>Common Patterns</h3>
 *
 * <h4>Configuration Variables</h4>
 * <pre>{@code
 * &lt;config&gt;
 *   &lt;!-- Define constants at the top --&gt;
 *   &lt;def var="BASE_URL" value="https://production.example.com"/&gt;
 *   &lt;def var="API_KEY" value="secret_key_here"/&gt;
 *   &lt;def var="MAX_RETRIES" value="3"/&gt;
 *
 *   &lt;!-- Rest of scraper logic --&gt;
 *   &lt;http url="${BASE_URL}/api/data?key=${API_KEY}"/&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h4>Data Accumulation</h4>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="allProducts"&gt;
 *   &lt;loop item="page" index="i" maxloops="10"&gt;
 *     &lt;http url="https://api.example.com/products?page=${i}"/&gt;
 *   &lt;/loop&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Variable names:</strong> Must be valid identifiers (alphanumeric + underscore)</li>
 *   <li><strong>Within-scope overwrite:</strong> Defining an existing name replaces that binding in the current scope; a nested-scope definition does not replace a parent binding</li>
 *   <li><strong>Empty values:</strong> If no value is provided (no attribute, no body), variable is set to empty string</li>
 *   <li><strong>Type preservation:</strong> Variables store the actual Variable type (NodeVariable, ListVariable, etc.)</li>
 *   <li><strong>Performance:</strong> Variable lookup is O(1), safe to use extensively</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;var&gt;} - Alternative syntax for variable definition</li>
 *   <li>{@code &lt;get-var&gt;} - Retrieve variable value</li>
 *   <li>{@code &lt;set-var&gt;} - Legacy in-place update of an existing visible variable; deprecated</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 *
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "def",
    description = "Defines variables with their values",
    version = "2.1.0",
    category = "Variables"
)
@UiField(
    attribute = "var",
    kind = UiFieldKind.TEXT,
    group = "Variable",
    order = 1,
    helperText = "Name of the variable to define",
    placeholder = "result",
    localizationKey = "plugin.def.var",
    helperTextKey = "plugin.def.var.help",
    placeholderKey = "plugin.def.var.placeholder",
    minLength = 1,
    maxLength = 256
)
@UiField(
    attribute = "value",
    kind = UiFieldKind.EXPRESSION,
    group = "Variable",
    order = 2,
    helperText = "Optional inline value; supports template expressions",
    placeholder = "${...}",
    format = "template",
    expressionCapable = true,
    advanced = false
)
@ExpressionCapable(attribute = "value", context = "template")
@UiTool(
    value = CatalogUiToolMarkers.ExpressionBuilder.class,
    id = "expression-builder",
    label = "Expression Builder",
    description = "Build template expressions for variable values",
    icon = "fa-code",
    placement = "panel"
)
public class DefPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.DefPlugin");

    /**
     * Metadata for DefPlugin.
     *
     * <p>Standalone plugin - defines or replaces a variable binding in the current execution scope.</p>
     */
    public static class DefPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() { return "def"; }
        
        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() { return "Define Variable"; }
        
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() { return "2.3.0"; }
        
        /**
         * Returns a summary of what this processor does at runtime.
         *
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() { 
            return "Defines a variable binding in the current execution scope. A nested-scope definition shadows rather than updates an enclosing binding. Values can come from the value attribute, child processors, or text content, with template interpolation.";
        }
        
        /**
         * Returns the documented author of this processor.
         *
         * @return author name
         */
        @Override
        public String getAuthor() { return "Web-Harvest Team"; }
        
        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = DefPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Variables";
        }
        
        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() { return new String[]{"core", "def", "variable", "assignment"}; }
        
        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() { return new String[0]; }
        
        /**
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() { return new DefPluginConfigurationSchema(); }
        
        /**
         * Returns the XML namespace URI for this core element.
         *
         * @return core schema namespace
         */
        @Override
        public String getNamespace() { return "http://org.webharvest/schema/2.1/core"; }
        
        /**
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() { return "def"; }
        
        /**
         * Reports whether this processor belongs to the core schema.
         *
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() { return true; }
        
        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() { return DefPlugin.class.getName(); }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-variable";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#F59E0B"; // Amber for variables
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Variables";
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
                new InputPort("value", "Variable value (from value attribute or body content)", PortType.MIXED, false)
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
                new OutputPort("output", "Variable value (same as input)", PortType.MIXED)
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
            return "Defines or updates variables in the execution context. Variable value can come from value attribute, child processors, or text content. Supports template interpolation with ${var} syntax.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+D", "Add Define Variable", false)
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
                "Define Variable Plugin",
                "Defines or updates variables in the execution context. Variable value can come from value attribute, child processors, or text content.",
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
            return new String[0]; // Can contain any child plugins (for value computation)
        }
    }
    
    /**
     * Configuration schema for DefPlugin.
     */
    public static class DefPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[] {
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the XML attribute name.
                     *
                     * @return XML attribute name
                     */
                    @Override
                    public String getName() { return "var"; }
                    /**
                     * Returns a description of this XML attribute's purpose.
                     *
                     * @return human-readable attribute description
                     */
                    @Override
                    public String getDescription() { return "Variable name to define"; }
                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() { return PluginConfigurationSchema.AttributeType.STRING; }
                    /**
                     * Reports whether the attribute must be present on the element.
                     *
                     * @return {@code true} when required
                     */
                    @Override
                    public boolean isRequired() { return true; }
                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return max value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() { return null; }
                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return min value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() { return null; }
                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() { return null; }
                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() { return null; }
                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() { return null; }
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
            return new String[0]; // Can contain any child plugins (for value computation)
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"value"};
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{"var"};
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
            // Validation is handled in doValidateConfiguration
        }
    }

/**
 * Returns visual and catalog metadata for this processor.
 *
 * @return plugin metadata instance
 */
    @Override
    public PluginMetadata getMetadata() {
        return new DefPluginMetadata();
    }

/**
 * Returns the configuration schema describing {@code var}, optional {@code value}, and body content.
 *
 * @return schema from {@link DefPluginMetadata}
 */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new DefPluginMetadata().getConfigurationSchema();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // No initialization needed for DefPlugin
    }

    /**
     * Resolves the variable value from the {@code value} attribute, body processors, or
     * interpolated text, then binds it to the {@code var} name in the current scope.
     *
     * @param context execution context that receives the variable binding
     * @return the stored variable value
     * @throws InterruptedException when child execution is interrupted
     * @throws RuntimeException when {@code var} is missing or value resolution fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.info("DefPlugin.doExecute: START");
        PluginConfiguration config = getConfiguration();
        LOGGER.info("DefPlugin.doExecute: config: {}", config);

        String varName = resolveVariableName(config);
        LOGGER.info("DefPlugin.doExecute: varName = '{}'", varName);

        if (varName.isEmpty()) {
            LOGGER.error("DefPlugin.doExecute: Variable name is required for def operation");
            throw new RuntimeException("Variable name is required for def operation");
        }

        try {
            // Get value from "value" attribute or execute child elements
            String valueAttr = config.getProperty("value", "");
            Variable value;
            
            if (!valueAttr.isEmpty()) {
                // Use value from attribute WITH template interpolation (v2.2.x FIX)
                LOGGER.debug("DefPlugin.doExecute: Processing value attribute with template interpolation");
                // Check if BaseTemplater is available (it might be null in unit tests)
                if (isSimpleVariableExpression(valueAttr)) {
                    Variable referenced = context.getVar(extractVariableName(valueAttr));
                    if (referenced == null && !hasDefault(defaultAttr)) {
                        throw new RuntimeException("Variable '" + extractVariableName(valueAttr)
                            + "' is not defined");
                    }
                    value = referenced == null ? EmptyVariable.INSTANCE : referenced;
                } else if (BaseTemplater.scriptEngineFactory != null) {
                    Variable interpolated = BaseTemplater.evaluateToVariable(valueAttr,
                                                                             context.getScriptingLanguage(),
                                                                             context);
                    value = interpolated;
                    LOGGER.debug("DefPlugin.doExecute: Interpolated value attribute: {}", value);
                } else {
                    // Fallback for unit tests or when BaseTemplater is not initialized
                    value = new NodeVariable(valueAttr);
                    LOGGER.warn("DefPlugin.doExecute: BaseTemplater not available, using value attribute without interpolation");
                }
            } else {
                // Execute child elements to get the value
                value = super.executeBody(context);
            }
            LOGGER.info("DefPlugin.doExecute: Body content result: {}", value);
            
            // If no result from child processors, try XML node (text content).
            if (isEmpty(value)) {
                LOGGER.info("DefPlugin.doExecute: No child processors result, trying XML node");
                value = getBodyContentFromXmlNode(context);
                LOGGER.info("DefPlugin.doExecute: XML node result: {}", value);
            }

            // The historical default attribute is applied only after value and body resolution.
            if (isEmpty(value) && !hasBodyContent(config) && valueAttr.isEmpty()
                    && hasDefault(defaultAttr)) {
                Variable existing = context.getVar(varName);
                if (!isEmpty(existing)) {
                    value = existing;
                }
            }
            if (isEmpty(value) && hasDefault(defaultAttr)) {
                value = evaluateFallbackExpression(defaultAttr, context);
            }
            if (value == null) {
                value = EmptyVariable.INSTANCE;
            }

            // Historical var-def defaults to overwrite=true; false preserves the current binding.
            String overwriteAttr = config.getProperty("overwrite");
            if (overwriteAttr != null) {
                String evaluatedOverwrite = BaseTemplater.scriptEngineFactory == null
                    ? overwriteAttr
                    : BaseTemplater.evaluateToString(overwriteAttr, null, context);
                if (!CommonUtil.isBooleanTrue(evaluatedOverwrite)) {
                    Variable existing = context.getVar(varName);
                    if (existing != null) {
                        return existing;
                    }
                }
            }

            // Set the variable in the context
            context.setLocalVar(varName, value);
            LOGGER.info("DefPlugin.doExecute: Set variable '{}' in context with value: {}", varName, value);

            LOGGER.info("DefPlugin.doExecute: Returning value: {}", value);
            return value;

        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            IncludeExecutionException.rethrowIfIncludeFailure(e);
            LOGGER.error("Error defining variable '" + varName + "': " + e.getMessage(), e);
            throw new RuntimeException("Error defining variable '" + varName + "': " + e.getMessage(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String varName = resolveVariableName(configuration);
        if (varName.isEmpty()) {
            throw new PluginValidationException("Variable name is required: provide 'var' or historical 'name'");
        }
    }

    /**
     * Resolves the current {@code var} spelling and the historical 1.0 {@code name} spelling.
     *
     * @param configuration plugin configuration
     * @return the configured variable name
     * @throws IllegalArgumentException when both spellings conflict
     */
    private String resolveVariableName(PluginConfiguration configuration) {
        String varName = configuration.getProperty("var", "");
        String legacyName = configuration.getProperty("name", "");
        varName = varName == null ? "" : varName;
        legacyName = legacyName == null ? "" : legacyName;
        if (!varName.isEmpty() && !legacyName.isEmpty() && !varName.equals(legacyName)) {
            throw new IllegalArgumentException(
                "Conflicting 'var' and historical 'name' attributes on variable definition");
        }
        return varName.isEmpty() ? legacyName : varName;
    }

    private boolean hasDefault(String defaultValue) {
        return defaultValue != null && !defaultValue.trim().isEmpty();
    }

    private boolean isEmpty(Variable value) {
        return value == null || value.isEmpty();
    }

    private boolean hasBodyContent(PluginConfiguration configuration) {
        String text = configuration.getProperty("_textContent", "");
        return (text != null && !text.trim().isEmpty())
            || (configuration.getChildren() != null && !configuration.getChildren().isEmpty());
    }

    private boolean isSimpleVariableExpression(String expression) {
        if (expression == null || !expression.startsWith("${") || !expression.endsWith("}")) {
            return false;
        }
        String name = extractVariableName(expression);
        return !name.isEmpty() && name.matches("\\w+");
    }

    private String extractVariableName(String expression) {
        return expression.substring(2, expression.length() - 1).trim();
    }

    private Variable evaluateFallbackExpression(String expression, DynamicScopeContext context) {
        if (BaseTemplater.scriptEngineFactory != null) {
            Variable evaluated = BaseTemplater.evaluateToVariable(
                expression, context.getScriptingLanguage(), context);
            return evaluated == null ? EmptyVariable.INSTANCE : evaluated;
        }
        return new NodeVariable(expression);
    }

    /**
     * Gets the body content directly from configuration (v2.2.x ULTRA-LEAN).
     * Uses _textContent property populated by StreamingXmlParser.
     * Applies template interpolation for ${variable} expressions.
     *
     * @param context the execution context (needed for template interpolation)
     * @return the interpolated body content as Variable
     */
    private Variable getBodyContentFromXmlNode(DynamicScopeContext context) {
        // v2.2.x: Use _textContent property from PluginConfiguration
        String textContent = getConfiguration().getProperty("_textContent");
        if (textContent != null && !textContent.trim().isEmpty()) {
            // v2.2.x FIX: Apply template interpolation to resolve ${variable} expressions
            // Check if BaseTemplater is available (it might be null in unit tests)
            if (BaseTemplater.scriptEngineFactory != null) {
                LOGGER.debug("DefPlugin.getBodyContentFromXmlNode: Applying template interpolation to: {}", textContent);
                Variable interpolated = BaseTemplater.evaluateToVariable(textContent, 
                                                                         context.getScriptingLanguage(), 
                                                                         context);
                LOGGER.debug("DefPlugin.getBodyContentFromXmlNode: Interpolated result: {}", interpolated);
                return interpolated;
            } else {
                // Fallback for unit tests or when BaseTemplater is not initialized
                LOGGER.warn("DefPlugin.getBodyContentFromXmlNode: BaseTemplater not available, returning text content without interpolation");
                return new NodeVariable(textContent);
            }
        }
        
        return EmptyVariable.INSTANCE;
    }
}
