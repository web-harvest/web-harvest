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
 * INTERRUPTION) HOWEVER CAUSED AND ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF THE POSSIBILITY
 * OF SUCH DAMAGE.
 */

package org.webharvest.plugin.core;

import java.text.MessageFormat;

import org.webharvest.exception.VariableException;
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
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Variable lookup processor - returns a {@link Variable} from {@link DynamicScopeContext} by name.
 *
 * <p>
 * The {@code &lt;get&gt;} element (catalog id {@code get-var}) resolves the {@code var} attribute,
 * optionally interpolating {@code ${...}} in the attribute value, then returns
 * {@link DynamicScopeContext#getVar(String)} without converting to {@code String}.
 * Use this when a child processor must receive the original variable type (binary, XML, lists).
 * </p>
 *
 * <h2>Lookup contract</h2>
 * <ul>
 *   <li><strong>Scope:</strong> Delegates to {@code context.getVar}; parent scopes are visible per context rules</li>
 *   <li><strong>Dynamic names:</strong> When {@code var} contains {@code ${}}, the name is evaluated via {@link BaseTemplater} before lookup</li>
 *   <li><strong>Missing variable:</strong> Throws {@link RuntimeException} when lookup returns {@code null}</li>
 *   <li><strong>Validation:</strong> {@code var} is required at configuration validation time</li>
 * </ul>
 *
 * <h2>get vs template {@code ${}} syntax</h2>
 * <table>
 * <caption>Variable access styles</caption>
 *   <tr>
 *     <th>Syntax</th>
 *     <th>Use case</th>
 *     <th>Result type</th>
 *   </tr>
 *   <tr>
 *     <td>{@code ${varname}}</td>
 *     <td>Text interpolation in attributes or content</td>
 *     <td>{@code String} ({@code toString()})</td>
 *   </tr>
 *   <tr>
 *     <td>{@code &lt;get var="varname"/&gt;}</td>
 *     <td>Pass {@link Variable} to a child processor</td>
 *     <td>Original variable type</td>
 *   </tr>
 * </table>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Pass XML to XPath</h3>
 * <pre>{@code
 * &lt;def var="page"&gt;
 *   &lt;http url="https://example.com"/&gt;
 * &lt;/def&gt;
 * &lt;xpath expression="//title/text()"&gt;
 *   &lt;get var="page"/&gt;
 * &lt;/xpath&gt;
 * }</pre>
 *
 * <h3>Example 2: Dynamic variable name</h3>
 * <pre>{@code
 * &lt;def var="targetName" value="payload"/&gt;
 * &lt;def var="payload" value="stored-value"/&gt;
 * &lt;get var="${targetName}"/&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Required {@code var}:</strong> Variable name to read (supports template interpolation)</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>The resolved {@link Variable}; not coerced to {@code String}.</p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Element name:</strong> XML element is {@code get}; catalog id is {@code get-var}</li>
 *   <li><strong>No body:</strong> Schema disallows child processors or text body</li>
 *   <li><strong>Errors:</strong> Undefined names fail fast with {@code Error retrieving variable ...}</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@link DefPlugin} - define or update variables (preferred)</li>
 *   <li>{@link SetVarPlugin} - legacy in-place assignment</li>
 *   <li>{@code &lt;var&gt;} - historical strict-read alias; the 1.0 {@code name} attribute is normalized to {@code var}</li>
 *   <li>{@link VarPlugin} - deprecated read-or-define helper, not the Core XML dispatch target</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see DefPlugin
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "get",
    description = "Retrieves a variable value from the context",
    version = "2.1.0",
    category = "Variables"
)
public class GetVarPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.GetVarPlugin");

    /**
     * Metadata for GetVarPlugin.
     * 
     * <p>Standalone plugin - retrieves variable value from execution context, preserving Variable type.</p>
     */
    public static class GetVarPluginMetadata implements VisualPluginMetadata {
        @Override
        public String getId() { return "get-var"; }
        @Override
        public String getName() { return "Get Variable"; }
        @Override
        public String getVersion() { return "2.3.0"; }
        @Override
        public String getDescription() { return "Retrieves the value of a previously defined variable and returns it for use in the current execution flow. Preserves the original Variable type (binary data, XML structure, lists). Commonly used to pass data between different parts of a scraper configuration. In most cases, use ${varname} syntax for text interpolation. Use get-var when you need to pass the actual Variable object without String conversion."; }
        @Override
        public String getAuthor() { return "Web-Harvest Team"; }
        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = GetVarPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Variables";
        }
        @Override
        public String[] getTags() { return new String[]{"core", "variable", "get", "retrieve", "context"}; }
        @Override
        public String[] getDependencies() { return new String[0]; }
        @Override
        public PluginConfigurationSchema getConfigurationSchema() { return new GetVarPluginConfigurationSchema(); }
        @Override
        public String getNamespace() { return "http://org.webharvest/schema/2.1/core"; }
        @Override
        public String getElementName() { return "get"; }
        @Override
        public boolean isCorePlugin() { return true; }
        @Override
        public String getClassName() { return GetVarPlugin.class.getName(); }
        
        // VisualPluginMetadata implementation
        @Override
        public String getIcon() { return "fas fa-download"; }
        @Override
        public String getColor() { return "#EC4899"; } // Pink for variables
        @Override
        public String getGroup() { return "Variables"; }
        @Override
        public int getDefaultWidth() { return 180; }
        @Override
        public int getDefaultHeight() { return 100; }
        /**
         * Returns visual input ports (the {@code var} attribute).
         *
         * @return input port descriptors
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("var", "Variable name to retrieve (from var attribute)", PortType.STRING, true)
            };
        }
        /**
         * Returns the mixed-type output port carrying the retrieved variable.
         *
         * @return output port descriptors
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Variable value (preserves original type)", PortType.MIXED)
            };
        }
        @Override
        public PortType getPortType() { return PortType.MIXED; }
        @Override
        public String getTooltip() { return "Retrieves the value of a previously defined variable and returns it for use in the current execution flow. Preserves the original Variable type (binary data, XML structure, lists). Use when you need to pass the actual Variable object without String conversion."; }
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() { return new KeyboardShortcut[0]; } // Rarely used directly
        /**
         * Returns accessibility metadata for catalog and screen-reader tooling.
         *
         * @return accessibility description
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Get Variable Plugin",
                "Retrieves the value of a previously defined variable and returns it for use in the current execution flow.",
                new String[]{"Tab", "Enter"}
            );
        }
        @Override
        public LinkedServiceMetadata[] getLinkedServices() { return new LinkedServiceMetadata[0]; }
        @Override
        public ParentChildRelationship getParentRelationship() { return null; } // Standalone plugin
        @Override
        public String[] getAllowedChildPlugins() { return new String[0]; } // No children
    }
    
    /**
     * Configuration schema for GetVarPlugin.
     */
    public static class GetVarPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions for the required {@code var} name.
         *
         * @return attribute schema entries
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[] {
                new PluginConfigurationSchema.AttributeDefinition() {
                    @Override
                    public String getName() { return "var"; }
                    @Override
                    public String getDescription() { return "Name of the variable to retrieve"; }
                    @Override
                    public boolean isRequired() { return true; }
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() { return PluginConfigurationSchema.AttributeType.STRING; }
                    @Override
                    public String getPattern() { return null; }
                    @Override
                    public Number getMaxValue() { return null; }
                    @Override
                    public Number getMinValue() { return null; }
                    @Override
                    public String[] getAllowedValues() { return null; }
                    @Override
                    public String getDefaultValue() { return null; }
                }
            };
        }
        /**
         * Looks up a single attribute definition by name.
         *
         * @param name attribute name
         * @return definition for {@code var}, or {@code null}
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) { 
            if ("var".equals(name)) {
                return getAttributeDefinitions()[0];
            }
            return null;
        }
        @Override
        public String getVersion() { return "2.3.0"; }
        @Override
        public boolean allowsBody() { return false; }
        @Override
        public String[] getRequiredSubElements() { return new String[0]; }
        @Override
        public String[] getAllowedSubElements() { return new String[0]; }
        @Override
        public String[] getOptionalAttributes() { return new String[0]; }
        @Override
        public String[] getRequiredAttributes() { return new String[]{"var"}; }
        /**
         * Ensures {@code var} is present and non-blank.
         *
         * @param configuration configuration to validate
         * @throws org.webharvest.plugin.exceptions.PluginValidationException when invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws org.webharvest.plugin.exceptions.PluginValidationException {
            if (configuration == null) {
                throw new org.webharvest.plugin.exceptions.PluginValidationException("Configuration cannot be null");
            }
            String varName = configuration.getProperty("var");
            if (varName == null || varName.trim().isEmpty()) {
                throw new org.webharvest.plugin.exceptions.PluginValidationException("var attribute is required");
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
        return new GetVarPluginMetadata();
    }

    /**
     * Returns the configuration schema for the {@code get} element.
     *
     * @return schema requiring {@code var} and disallowing body content
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new PluginConfigurationSchema() {
            @Override
            public AttributeDefinition[] getAttributeDefinitions() {
                return new AttributeDefinition[] {
                    new AttributeDefinition() {
                        @Override
                        public String getName() { return "var"; }
                        @Override
                        public String getDescription() { return "Name of the variable to retrieve"; }
                        @Override
                        public boolean isRequired() { return true; }
                        @Override
                        public AttributeType getType() { return AttributeType.STRING; }
                        @Override
                        public String getPattern() { return null; }
                        @Override
                        public Number getMaxValue() { return null; }
                        @Override
                        public Number getMinValue() { return null; }
                        @Override
                        public String[] getAllowedValues() { return null; }
                        @Override
                        public String getDefaultValue() { return null; }
                    }
                };
            }
            @Override
            public String getVersion() { return "2.1.0"; }
            @Override
            public boolean allowsBody() { return false; }
            @Override
            public String[] getRequiredSubElements() { return new String[0]; }
            @Override
            public String[] getAllowedSubElements() { return new String[0]; }
            @Override
            public String[] getOptionalAttributes() { return new String[0]; }
            @Override
            public String[] getRequiredAttributes() { return new String[]{"var"}; }
            @Override
            public AttributeDefinition getAttribute(String name) { 
                if ("var".equals(name)) {
                    return getAttributeDefinitions()[0];
                }
                return null;
            }
            @Override
            public void validate(PluginConfiguration configuration) throws PluginValidationException {
                // Validation is handled in doValidateConfiguration
            }
        };
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // No initialization needed for GetVarPlugin
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected Variable executeBody(DynamicScopeContext context) throws InterruptedException {
        // GetVarPlugin should return the variable value directly, not use BodyProcessor
        return doExecute(context);
    }

    /**
     * Resolves the {@code var} attribute (with optional template interpolation) and returns
     * {@link DynamicScopeContext#getVar(String)}.
     *
     * @param context execution scope
     * @return the variable value without string conversion
     * @throws InterruptedException when template evaluation is interrupted
     * @throws RuntimeException when the name is missing or the variable is undefined
     */
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        String varName = config.getProperty("var", "");
        
        LOGGER.debug("GetVarPlugin: doExecute called with varName='" + varName + "'");
        LOGGER.debug("GetVarPlugin: config=" + config);
        
        if (varName.isEmpty()) {
            throw new RuntimeException("Variable name is required for get operation");
        }
        
        // Evaluate the var name as a template if it contains template expressions
        if (varName.contains("${")) {
            Variable evaluatedVarName = BaseTemplater.evaluateToVariable(varName, null, context);
            if (evaluatedVarName != null) {
                varName = evaluatedVarName.toString();
                LOGGER.debug("GetVarPlugin: evaluated varName to: '" + varName + "'");
            }
        }

               try {
                   Variable variable = context.getVar(varName);
                   LOGGER.debug("GetVarPlugin: context.getVar('" + varName + "') returned: " + variable);
                   
                   if (variable == null) {
                       throw new RuntimeException(MessageFormat.format("Error retrieving variable ''{0}'': Variable ''{0}'' is not defined!", varName));
                   }
                   
                   LOGGER.debug("Retrieved variable '{}' with value: {}", varName, variable);
                   LOGGER.debug("GetVarPlugin: returning variable: " + variable);
                   return variable;
                   
               } catch (Exception e) {
                   LOGGER.error("Error retrieving variable '{}': {}", varName, e.getMessage());
                   LOGGER.debug("GetVarPlugin: Error retrieving variable '" + varName + "': " + e.getMessage());
                   if (e instanceof RuntimeException) {
                       // Check if this is already our formatted error message
                       if (e.getMessage() != null && e.getMessage().startsWith("Error retrieving variable")) {
                           throw e; // Re-throw as-is
                       }
                       // Wrap RuntimeException with our error message format
                       throw new RuntimeException(MessageFormat.format("Error retrieving variable ''{0}'': {1}", varName, e.getMessage()), e);
                   }
                   throw new RuntimeException(MessageFormat.format("Error retrieving variable ''{0}'': {1}", varName, e.getMessage()), e);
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
        
        String varName = configuration.getProperty("var", "");
        if (varName.isEmpty()) {
            throw new PluginValidationException("Variable name 'var' is required");
        }
    }
}
