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

import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
// REMOVED in v2.2.x
import org.webharvest.definition.XmlNode;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Legacy variable assignment processor (prefer {@link DefPlugin}).
 *
 * <p>
 * The {@code &lt;set-var&gt;} element evaluates a {@code value} attribute or text body
 * (via {@link BaseTemplater} or a limited {@code +}/{@code -} arithmetic path), then writes
 * into the execution scope. When the target name already exists in a visible scope,
 * {@link DynamicScopeContext#replaceExistingVar(String, Variable)} updates it in place
 * (for example loop counters); otherwise {@link DynamicScopeContext#setLocalVar(String, Variable)}
 * introduces a name local to the current scope.
 * </p>
 *
 * <h2>Write contract</h2>
 * <ul>
 *   <li><strong>Target name:</strong> {@code var} or legacy {@code name}; if both are set they must match or validation fails</li>
 *   <li><strong>Value source:</strong> Non-empty {@code value} wins over {@code _textContent} body text</li>
 *   <li><strong>Existing variable:</strong> {@code replaceExistingVar} when {@code context.containsVar(name)}</li>
 *   <li><strong>New variable:</strong> {@code setLocalVar} in the current scope</li>
 *   <li><strong>Return:</strong> The assigned {@link Variable} value</li>
 * </ul>
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * &lt;def var="counter" value="2"/&gt;
 * &lt;set-var var="counter"&gt;${counter + 1}&lt;/set-var&gt;
 * }</pre>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Deprecated:</strong> Use {@code &lt;def&gt;} for new configurations</li>
 *   <li><strong>Arithmetic:</strong> Body {@code +}/{@code -} uses numeric parsing; {@code *}/{@code /} delegates to the script templater</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @deprecated Use {@link DefPlugin} instead
 * @see DefPlugin
 * @see GetVarPlugin
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "set-var",
    description = "Sets a variable value in the context",
    version = "2.1.0",
    paletteComponent = false
)
public class SetVarPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.SetVarPlugin");

    /**
     * {@inheritDoc}
     */
    @Override
    public PluginMetadata getMetadata() {
        return new PluginMetadata() {
            @Override
            public String getId() { return "set-var"; }
            @Override
            public String getName() { return "set"; }
            @Override
            public String getVersion() { return "2.1.0"; }
            @Override
            public String getDescription() { return "Sets a variable value in the context"; }
            @Override
            public String getAuthor() { return "Web-Harvest Team"; }
            @Override
            public String getCategory() { return "core"; }
            @Override
            public String[] getTags() { return new String[0]; }
            @Override
            public String[] getDependencies() { return new String[0]; }
            @Override
            public PluginConfigurationSchema getConfigurationSchema() { return SetVarPlugin.this.getConfigurationSchema(); }
            @Override
            public String getNamespace() { return "http://org.webharvest/schema/2.1/core"; }
            @Override
            public String getElementName() { return "set-var"; }
            @Override
            public boolean isCorePlugin() { return true; }
            @Override
            public String getClassName() { return SetVarPlugin.this.getClass().getName(); }
        };
    }

    /**
     * Returns the configuration schema for the {@code set-var} element.
     *
     * @return schema allowing body text and optional {@code name}, {@code var}, {@code value}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new PluginConfigurationSchema() {
            @Override public String getVersion() { return "2.1.0"; }
            @Override public boolean allowsBody() { return true; }
            @Override public String[] getRequiredSubElements() { return new String[0]; }
            @Override public String[] getAllowedSubElements() { return new String[0]; }
            @Override public String[] getOptionalAttributes() { return new String[]{"name", "var", "value"}; }
            @Override public String[] getRequiredAttributes() { return new String[0]; }
            @Override public AttributeDefinition getAttribute(String name) {
                for (AttributeDefinition attribute : getAttributeDefinitions()) {
                    if (attribute.getName().equals(name)) return attribute;
                }
                return null;
            }
            @Override public AttributeDefinition[] getAttributeDefinitions() {
                return new AttributeDefinition[]{
                    createNameAttribute("var", "Variable name accepted by current configurations"),
                    createNameAttribute("name", "Legacy WebHarvest 1.0 variable name"),
                    createNameAttribute("value", "Value expression or literal assigned to the variable")
                };
            }
            private AttributeDefinition createNameAttribute(final String attributeName, final String description) {
                return new AttributeDefinition() {
                    @Override public String getName() { return attributeName; }
                    @Override public String getDescription() { return description; }
                    @Override public boolean isRequired() { return false; }
                    @Override public AttributeType getType() { return AttributeType.STRING; }
                    @Override public String getPattern() { return null; }
                    @Override public Number getMaxValue() { return null; }
                    @Override public Number getMinValue() { return null; }
                    @Override public String[] getAllowedValues() { return null; }
                    @Override public String getDefaultValue() { return null; }
                };
            }
            @Override public void validate(PluginConfiguration configuration) throws PluginValidationException {
                SetVarPlugin.this.doValidateConfiguration(configuration);
            }
        };
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // AbstractPlugin.initialize() does not invoke validateConfiguration().
        doValidateConfiguration(configuration);
    }

    /**
     * Evaluates the assignment expression and writes the result using the scope rules
     * documented on this class.
     *
     * @param context execution scope
     * @return the value that was stored
     * @throws InterruptedException when evaluation is interrupted
     * @throws RuntimeException when the variable name is missing or evaluation fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("SetVarPlugin.doExecute: START");
        PluginConfiguration config = getConfiguration();
        String varName = resolveVariableName(config);
        String valueAttr = config.getProperty("value", "");
        String defaultAttr = config.getProperty("default", "");

        LOGGER.debug("SetVarPlugin.doExecute: varName='" + varName + "', valueAttr='" + valueAttr + "'");
        
        if (varName.isEmpty()) {
            throw new RuntimeException("Variable name is required for set operation");
        }

        try {
            Variable value;
            
            if (valueAttr != null && !valueAttr.isEmpty()) {
                // Preserve the historical default fallback for a missing simple variable reference.
                if (isSimpleVariableExpression(valueAttr)) {
                    Variable referenced = context.getVar(extractVariableName(valueAttr));
                    if (referenced == null && !hasDefault(defaultAttr)) {
                        throw new RuntimeException("Variable '" + extractVariableName(valueAttr)
                            + "' is not defined");
                    }
                    value = referenced == null ? EmptyVariable.INSTANCE : referenced;
                // Use value attribute and process it as template (v2.2.x FIX)
                } else if (BaseTemplater.scriptEngineFactory != null) {
                    value = BaseTemplater.evaluateToVariable(valueAttr, context.getScriptingLanguage(), context);
                    if (value == null) {
                        value = EmptyVariable.INSTANCE;
                    }
                } else {
                    // Fallback for unit tests without BaseTemplater
                    value = new NodeVariable(valueAttr);
                }
            } else {
                // Get the body content and process it as template
                LOGGER.debug("SetVarPlugin.doExecute: Getting body content from XML node");
                Variable bodyContent = getBodyContentFromXmlNode();
                LOGGER.debug("SetVarPlugin.doExecute: Body content=" + bodyContent);
                if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                    // Process body content as template
                    String bodyText = bodyContent.toString();
                    LOGGER.debug("SetVarPlugin.doExecute: Body text='" + bodyText + "'");
                    LOGGER.debug("SetVarPlugin.doExecute: bodyContent class=" + bodyContent.getClass().getName());
                    
                    // For arithmetic expressions, we need to handle them specially
                    if (bodyText.contains("+") || bodyText.contains("-") || bodyText.contains("*") || bodyText.contains("/")) {
                        LOGGER.debug("SetVarPlugin.doExecute: Calling evaluateArithmeticExpression");
                        value = evaluateArithmeticExpression(bodyText, context);
                    } else {
                        LOGGER.debug("SetVarPlugin.doExecute: Calling BaseTemplater.evaluateToVariable");
                        // v2.2.x FIX: Use context.getScriptingLanguage() and null-safety
                        if (BaseTemplater.scriptEngineFactory != null) {
                            value = BaseTemplater.evaluateToVariable(bodyText, context.getScriptingLanguage(), context);
                        } else {
                            // Fallback for unit tests
                            value = new NodeVariable(bodyText);
                        }
                    }
                    LOGGER.debug("SetVarPlugin.doExecute: Evaluated value=" + value);
                    if (value == null) {
                        value = EmptyVariable.INSTANCE;
                    }
                } else {
                    LOGGER.debug("SetVarPlugin.doExecute: No body content, using EmptyVariable");
                    value = EmptyVariable.INSTANCE;
                }
            }
            
            // The legacy default attribute preserves an existing value for the
            // no-value/no-body shorthand, otherwise it supplies an empty result.
            if (isEmpty(value) && (valueAttr == null || valueAttr.isEmpty())
                    && !hasBodyContent(config) && hasDefault(defaultAttr)) {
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

            // SetVar is an assignment operation: update an existing visible variable
            // in place so loop-body changes survive the iteration scope. A new variable
            // remains local to the current scope and is cleaned up with that scope.
            if (context.containsVar(varName)) {
                context.replaceExistingVar(varName, value);
            } else {
                context.setLocalVar(varName, value);
            }
            LOGGER.debug("SetVarPlugin.doExecute: Set variable '" + varName + "' to value: " + value);
            
            // Verify the variable was set
            Variable verifyVar = context.getVar(varName);
            LOGGER.debug("SetVarPlugin.doExecute: Verified variable '" + varName + "' = " + verifyVar);
            
            LOGGER.debug("Set variable '{}' with value: {}", varName, value);
            return value;
            
        } catch (Exception e) {
            LOGGER.error("Error setting variable '{}': {}", varName, e.getMessage());
            throw new RuntimeException("Error setting variable '" + varName + "': " + e.getMessage(), e);
        }
    }

    /**
     * Gets the body content directly from configuration (v2.2.x ULTRA-LEAN).
     * Uses _textContent property populated by StreamingXmlParser.
     */
    private Variable getBodyContentFromXmlNode() {
        // v2.2.x: Use _textContent property from PluginConfiguration
        String textContent = getConfiguration().getProperty("_textContent");
        if (textContent != null && !textContent.trim().isEmpty()) {
            return new NodeVariable(textContent);
        }
        
        return EmptyVariable.INSTANCE;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) throw new PluginValidationException("Configuration cannot be null");
        try {
            String varName = resolveVariableName(configuration);
            if (varName == null || varName.trim().isEmpty()) {
                throw new PluginValidationException("Variable name is required: provide 'name' or 'var'");
            }
        } catch (IllegalArgumentException e) {
            throw new PluginValidationException(e.getMessage(), e);
        }
    }

    /** Resolves the WebHarvest 1.0 name attribute or the current var spelling. */
    private String resolveVariableName(PluginConfiguration configuration) {
        String legacyName = configuration.getProperty("name", "");
        String varName = configuration.getProperty("var", "");
        // Retain compatibility with PluginConfiguration implementations and test doubles
        // that expose only the one-argument property accessor.
        if (legacyName == null || legacyName.isEmpty()) {
            legacyName = configuration.getProperty("name");
        }
        if (varName == null || varName.isEmpty()) {
            varName = configuration.getProperty("var");
        }
        boolean hasLegacyName = legacyName != null && !legacyName.trim().isEmpty();
        boolean hasVarName = varName != null && !varName.trim().isEmpty();
        if (hasLegacyName && hasVarName && !legacyName.equals(varName)) {
            throw new IllegalArgumentException("Conflicting 'name' and 'var' attributes on <set-var>; provide one or use the same value");
        }
        return hasVarName ? varName : legacyName;
    }
    
    private boolean hasDefault(String defaultValue) {
        return defaultValue != null && !defaultValue.trim().isEmpty();
    }

    private boolean isEmpty(Variable value) {
        return value == null || value.isEmpty();
    }

    private boolean hasBodyContent(PluginConfiguration configuration) {
        String text = configuration.getProperty("_textContent", "");
        return !text.trim().isEmpty()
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
     * Evaluates arithmetic expressions like ${counter + 1}
     */
    private Variable evaluateArithmeticExpression(String expression, DynamicScopeContext context) {
        try {
            LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: expression='" + expression + "'");
            
            // Handle template expressions like ${counter + 1}
            if (expression.contains("${") && expression.contains("}")) {
                // Extract the expression inside ${...}
                String innerExpression = expression.substring(expression.indexOf("${") + 2, expression.lastIndexOf("}"));
                LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: innerExpression='" + innerExpression + "'");
                
                // Handle addition like "counter + 1"
                if (innerExpression.contains("+")) {
                    String[] parts = innerExpression.split("\\+");
                    if (parts.length == 2) {
                        String leftVar = parts[0].trim();
                        String rightValueStr = parts[1].trim();
                        
                        LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: leftVar='" + leftVar + "', rightValueStr='" + rightValueStr + "'");
                        
                        // Get the variable value from context
                        Variable leftVarValue = context.getVar(leftVar);
                        double leftValue = 0.0;
                        if (leftVarValue != null) {
                            try {
                                leftValue = Double.parseDouble(leftVarValue.toString());
                            } catch (NumberFormatException e) {
                                LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: Cannot parse left value '" + leftVarValue.toString() + "' as number, using 0");
                                leftValue = 0.0;
                            }
                        }
                        
                        // Parse right value
                        double rightValue = 0.0;
                        try {
                            rightValue = Double.parseDouble(rightValueStr);
                        } catch (NumberFormatException e) {
                            LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: Cannot parse right value '" + rightValueStr + "' as number, using 0");
                            rightValue = 0.0;
                        }
                        
                        double result = leftValue + rightValue;
                        LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: " + leftValue + " + " + rightValue + " = " + result);
                        return new NodeVariable(String.valueOf((int) result)); // Return as integer
                    }
                }
                
                // Handle subtraction like "counter - 1"
                if (innerExpression.contains("-")) {
                    String[] parts = innerExpression.split("-");
                    if (parts.length == 2) {
                        String leftVar = parts[0].trim();
                        String rightValueStr = parts[1].trim();
                        
                        Variable leftVarValue = context.getVar(leftVar);
                        double leftValue = 0.0;
                        if (leftVarValue != null) {
                            try {
                                leftValue = Double.parseDouble(leftVarValue.toString());
                            } catch (NumberFormatException e) {
                                leftValue = 0.0;
                            }
                        }
                        
                        double rightValue = 0.0;
                        try {
                            rightValue = Double.parseDouble(rightValueStr);
                        } catch (NumberFormatException e) {
                            rightValue = 0.0;
                        }
                        
                        double result = leftValue - rightValue;
                        return new NodeVariable(String.valueOf((int) result));
                    }
                }
            }
            
            // Fallback to BaseTemplater for other expressions (v2.2.x FIX)
            if (BaseTemplater.scriptEngineFactory != null) {
                return BaseTemplater.evaluateToVariable(expression, context.getScriptingLanguage(), context);
            } else {
                // Fallback for unit tests
                return new NodeVariable(expression);
            }
        } catch (Exception e) {
            LOGGER.debug("SetVarPlugin.evaluateArithmeticExpression: Error evaluating expression '" + expression + "': " + e.getMessage());
            return EmptyVariable.INSTANCE;
        }
    }
}
