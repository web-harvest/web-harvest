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
import org.webharvest.plugin.annotations.MasterDetailConstraint;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
// import org.webharvest.utils.CommonUtil;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Conditional execution processor - runs the true or false branch from a {@code condition} attribute.
 *
 * <p>
 * The {@code &lt;if&gt;} processor evaluates its {@code condition} and executes non-Else body children
 * when the condition is truthy, or the owned {@code &lt;else&gt;} branch when it is falsy.
 * {@link org.webharvest.plugin.DefaultPluginBodyExecutor} may attach a synthetic sibling Else
 * ({@linkplain org.webharvest.plugin.DefaultPluginBodyExecutor#SYNTHETIC_SIBLING_ELSE_PROPERTY});
 * nested {@code &lt;else&gt;} immediately after a nested {@code &lt;if&gt;} belongs to that inner If, not the outer one.
 * </p>
 *
 * <h2>Condition Evaluation</h2>
 * <p>
 * The {@code condition} attribute is required by the configuration schema. At runtime, a {@code null} or
 * blank condition evaluates to {@code false}; {@link #doValidateConfiguration} does not reject a missing
 * condition attribute by itself.
 * </p>
 * <ul>
 *   <li><strong>Scripting language configured</strong>: the trimmed condition is evaluated with
 *       {@link BaseTemplater#evaluateToVariable(String, org.webharvest.runtime.scripting.ScriptingLanguage, DynamicScopeContext)}, then
 *       standard If truthiness (boolean as-is; nonzero non-NaN numbers; falsy text for
 *       empty, {@code false}, {@code null}, {@code 0}, and {@code NaN}).</li>
 *   <li><strong>No scripting language</strong>: legacy {@code ==} / {@code !=} variable comparison,
 *       boolean/numeric/text literals, and variable truthiness; other operators throw
 *       {@link IllegalArgumentException}.</li>
 *   <li><strong>Evaluation failures</strong>: {@link RuntimeException} from condition evaluation
 *       propagates (not treated as a false condition).</li>
 * </ul>
 *
 * <h3>Usage Examples</h3>
 *
 * <h3>Example 1: Basic conditional execution</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="httpStatus" value="200"/&gt;
 *
 * &lt;if condition="${httpStatus == '200'}"&gt;
 *   &lt;file path="success.log" action="append"&gt;
 *     Request succeeded at ${_date}
 *   &lt;/file&gt;
 * &lt;/if&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: If-else pattern</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="stock" value="5"/&gt;
 *
 * &lt;if condition="${stock &gt; 0}"&gt;
 *   &lt;def var="status" value="In Stock"/&gt;
 * &lt;/if&gt;
 * &lt;else&gt;
 *   &lt;def var="status" value="Out of Stock"/&gt;
 * &lt;/else&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns the aggregated {@link Variable} from the selected branch: non-Else children when the condition
 * matches, owned Else children when it does not, or {@link EmptyVariable} when the selected branch has
 * no executable children.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Else ownership</strong>: At most one Else may belong to this If; multiple unpaired Else
 *       elements cause {@link IllegalArgumentException} during validation before evaluation.</li>
 *   <li><strong>True branch</strong>: Owned Else elements are skipped on the true path; when this If has
 *       no owned Else, the full body may run via {@link AbstractPlugin#executeBody(DynamicScopeContext)}.</li>
 *   <li><strong>{@link #matchesCondition(DynamicScopeContext)}</strong>: Used by {@code Case} to pre-evaluate
 *       and cache the condition for a subsequent {@link #doExecute(DynamicScopeContext)}.</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;else&gt;} - Alternative branch when the condition is falsy</li>
 *   <li>{@code &lt;while&gt;} - Condition-driven looping</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see ElsePlugin
 */
@CorePlugin(
    elementName = "if",
    description = "If plugin that provides conditional processing",
    version = "2.1.0",
    category = "Control"
)
@MasterDetailConstraint(
    detailType = "else",
    maxOccurs = 1,
    minOccurs = 0,
    sectionTitle = "Else Branch",
    addLabel = "Add Else",
    emptyLabel = "No else branch",
    usesBody = true
)
@org.webharvest.plugin.annotations.UiField(
    attribute = "condition",
    kind = org.webharvest.plugin.annotations.UiFieldKind.EXPRESSION,
    group = "Condition",
    order = 1,
    helperText = "Boolean expression controlling the if branch",
    placeholder = "${flag} == true",
    expressionCapable = true,
    format = "template"
)
@org.webharvest.plugin.annotations.ExpressionCapable(attribute = "condition", context = "template")
public class IfPlugin extends AbstractPlugin {
    
    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.IfPlugin");

    private Boolean preEvaluatedCondition;

    /**
     * Metadata for IfPlugin.
     *
     * <p>Master plugin: conditional execution with optional owned {@code else} child in tooling metadata.</p>
     */
    public static class IfPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "if";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "If";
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
            return "Executes body content only if condition is true. Essential for conditional logic, error handling, and data validation. Supports boolean expressions, comparisons, and empty checks.";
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
            CorePlugin annotation = IfPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "if", "conditional", "control", "master"};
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
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() {
            return "if";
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
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return IfPlugin.class.getName();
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
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new IfPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-question-circle";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#10B981"; // Green for control flow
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
            return 220;
        }
        
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 160;
        }
        
        /**
         * Describes the condition expression input for visual metadata consumers.
         *
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("condition", "Boolean condition to evaluate (from condition attribute)", PortType.STRING, true)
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
                new OutputPort("output", "Result from body execution (if condition is true)", PortType.MIXED)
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
            return "Executes body content only if condition is true. Essential for conditional logic, error handling, and data validation. Supports boolean expressions, comparisons, and empty checks. Allows else as child.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+I", "Add If", false)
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
                "If Plugin",
                "Executes body content only if condition is true. Essential for conditional logic, error handling, and data validation.",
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
         * Returns parent element requirements; this processor is standalone at the metadata level.
         *
         * @return {@code null} when no parent is required in tooling metadata
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }
        
        /**
         * Returns the visual-metadata detail child allow-list for the Else branch.
         *
         * @return allowed detail child plugin id
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"else"}; // Master plugin - allows else child
        }

        /**
         * Reports whether arbitrary nested processors may appear in the XML body beyond the detail Else slot.
         *
         * @return {@code true}; non-Else body children are allowed
         */
        @Override
        public boolean acceptsArbitraryChildren() {
            return true;
        }
    }
    
    /**
     * Configuration schema for IfPlugin.
     */
    public static class IfPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public AttributeDefinition[] getAttributeDefinitions() {
            return new AttributeDefinition[]{
                new AttributeDefinition() {
                    /**
                     * Returns the attribute name.
                     *
                     * @return attribute local name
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
                    public AttributeType getType() {
                        return AttributeType.STRING;
                    }

                    /**
                     * Reports whether the attribute must be present on the element for valid configuration.
                     *
                     * @return {@code true}; {@code condition} is required by schema
                     */
                    @Override
                    public boolean isRequired() {
                        return true;
                    }

                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return {@code null}; no default is defined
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
                        return "Condition expression to evaluate";
                    }

                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() {
                        return null;
                    }

                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return {@code null} when not used
                     */
                    @Override
                    public String getPattern() {
                        return null;
                    }
                },
                new AttributeDefinition() {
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
                    public AttributeType getType() {
                        return AttributeType.STRING;
                    }

                    /**
                     * Reports whether the attribute must be present on the element.
                     *
                     * @return {@code false}
                     */
                    @Override
                    public boolean isRequired() {
                        return false;
                    }

                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return {@code null} when none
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
                        return "Optional identifier for the if element";
                    }

                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() {
                        return null;
                    }

                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return {@code null} when not used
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
        public AttributeDefinition getAttribute(String name) {
            for (AttributeDefinition attr : getAttributeDefinitions()) {
                if (attr.getName().equals(name)) {
                    return attr;
                }
            }
            return null;
        }

        /**
         * Returns the configuration schema version string.
         *
         * @return schema version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }

        /**
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true}
         */
        @Override
        public boolean allowsBody() {
            return true;
        }

        /**
         * Returns required nested element names, if any.
         *
         * @return empty array; Else is optional
         */
        @Override
        public String[] getRequiredSubElements() {
            return new String[0];
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         *
         * @return {@code else} as the only named sub-element
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"else"}; // Allows else child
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
            return new String[]{"condition"};
        }

        /**
         * Ensures configuration is non-null before execution; defers attribute rules to schema metadata.
         *
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is {@code null}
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
        return new IfPluginMetadata();
    }
    
    /**
     * Returns the configuration schema for required {@code condition}, optional {@code id}, and body content.
     *
     * @return schema from {@link IfPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new IfPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed if element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    /**
     * Ensures configuration is non-null before execution.
     * Does not verify that {@code condition} is present; an empty condition is treated as false at runtime.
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
     * Validates Else ownership, evaluates the condition, and runs the true or false branch.
     * Reuses {@link #preEvaluatedCondition} when {@link #matchesCondition(DynamicScopeContext)} ran first.
     *
     * @param context execution scope and scripting language
     * @return branch execution result, or {@link EmptyVariable} when the selected branch is empty
     * @throws InterruptedException when a nested processor is interrupted
     * @throws IllegalArgumentException when Else ownership rules are violated
     * @throws RuntimeException when condition evaluation fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("IfPlugin.doExecute: START");
        validateElseOwnership();
        Boolean cachedCondition = preEvaluatedCondition;
        preEvaluatedCondition = null;
        boolean conditionMatched = cachedCondition != null
                ? cachedCondition
                : evaluateCondition(getConfiguration().getProperty("condition", ""), context);

        if (conditionMatched) {
            LOGGER.debug("IfPlugin.doExecute: condition matched");
            return executeMatchedBranch(context);
        }

        LOGGER.debug("IfPlugin.doExecute: condition did not match");
        return executeElseBranch(context);
    }

    /**
     * Validates Else ownership, evaluates the condition, caches the result for {@link #doExecute}, and reports match.
     *
     * @param context execution scope and scripting language
     * @return {@code true} when the condition is truthy under If rules
     * @throws IllegalArgumentException when Else ownership rules are violated
     * @throws RuntimeException when condition evaluation fails
     */
    public boolean matchesCondition(DynamicScopeContext context) {
        validateElseOwnership();
        PluginConfiguration config = getConfiguration();
        preEvaluatedCondition = evaluateCondition(config.getProperty("condition", ""), context);
        return preEvaluatedCondition;
    }

    /**
     * Runs the true branch: non-Else children, keeping nested If/Else pairs intact and skipping owned Else.
     * When this If has no owned Else, delegates to {@link AbstractPlugin#executeBody(DynamicScopeContext)}.
     *
     * @param context execution scope
     * @return aggregated true-branch result
     * @throws InterruptedException when a nested processor is interrupted
     */
    Variable executeMatchedBranch(DynamicScopeContext context) throws InterruptedException {
        // An Else immediately following a nested If belongs to that nested If.
        // Only an Else not paired with a preceding child If belongs to this If.
        return hasOwnElseBranch() ? executeSelectedChildren(context, false) : executeBody(context);
    }

    private boolean hasOwnElseBranch() {
        java.util.List<PluginConfiguration> children = getConfiguration().getChildren();
        for (int i = 0; i < children.size(); i++) {
            PluginConfiguration child = children.get(i);
            if ("else".equals(child.getElementName())
                    && (child.getBooleanProperty(
                            org.webharvest.plugin.DefaultPluginBodyExecutor.SYNTHETIC_SIBLING_ELSE_PROPERTY,
                            false)
                        || i == 0
                        || !"if".equals(children.get(i - 1).getElementName()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Executes the nested Else children only when the If condition is false.
     */
    private Variable executeElseBranch(DynamicScopeContext context) throws InterruptedException {
        return executeSelectedChildren(context, true);
    }

    private Variable executeSelectedChildren(
            DynamicScopeContext context, boolean elseChildren) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        java.util.List<PluginConfiguration> selected = new java.util.ArrayList<>();
        java.util.List<PluginConfiguration> children = config.getChildren();
        for (int i = 0; i < children.size(); i++) {
            PluginConfiguration child = children.get(i);
            boolean isElse = "else".equals(child.getElementName());
            boolean syntheticSiblingElse = isElse && child.getBooleanProperty(
                    org.webharvest.plugin.DefaultPluginBodyExecutor.SYNTHETIC_SIBLING_ELSE_PROPERTY,
                    false);
            boolean pairedWithPreviousIf = isElse
                    && !syntheticSiblingElse
                    && i > 0
                    && "if".equals(children.get(i - 1).getElementName());

            if (!isElse) {
                // Every non-Else child belongs to the true branch, including
                // ordinary plugins such as Def and nested If containers.
                if (!elseChildren) {
                    selected.add(child);
                }
            } else if (pairedWithPreviousIf) {
                // Keep the nested If/Else pair together when executing the
                // outer true branch; it is not the outer If's fallback.
                if (!elseChildren) {
                    selected.add(child);
                }
            } else if (elseChildren) {
                // An unpaired Else belongs to this If and is selected only
                // when this If condition is false.
                selected.add(child);
            }
        }

        if (selected.isEmpty()) {
            return EmptyVariable.INSTANCE;
        }
        return org.webharvest.plugin.DefaultPluginBodyExecutor.forContext(context)
                .executeSelectedBranch(selected, context);
    }

    /**
     * Validates Else ownership inside this If before condition evaluation.
     * A sibling Else following a nested If belongs to that nested If; a synthetic
     * sibling Else belongs to this If. At most one Else may belong to this If.
     */
    private void validateElseOwnership() {
        java.util.List<PluginConfiguration> children = getConfiguration().getChildren();
        int ownedElseBranches = 0;
        for (int i = 0; i < children.size(); i++) {
            PluginConfiguration child = children.get(i);
            if (!"else".equals(child.getElementName())) {
                continue;
            }
            boolean syntheticSiblingElse = child.getBooleanProperty(
                    org.webharvest.plugin.DefaultPluginBodyExecutor.SYNTHETIC_SIBLING_ELSE_PROPERTY,
                    false);
            boolean pairedWithPreviousIf = !syntheticSiblingElse
                    && i > 0
                    && "if".equals(children.get(i - 1).getElementName());
            if (!pairedWithPreviousIf && ++ownedElseBranches > 1) {
                throw new IllegalArgumentException(
                        "If may own only one Else branch; found multiple unpaired Else elements");
            }
        }
    }

    private boolean evaluateCondition(String condition, DynamicScopeContext context) {
        if (condition == null || condition.trim().isEmpty()) {
            return false;
        }

        try {
            // Older callers can execute plugins with a bare ScraperContext that has
            // no scripting language configured. Preserve the historical variable /
            // comparison contract in that case instead of asking BaseTemplater to
            // return the unevaluated template as plain text.
            if (context.getScriptingLanguage() == null) {
                return evaluateWithoutConfiguredLanguage(condition, context);
            }

            // Use the same configured expression engine as templates and scripts.
            Variable evaluated = BaseTemplater.evaluateToVariable(
                    condition.trim(), context.getScriptingLanguage(), context);
            return isTruthyConditionValue(evaluated);
        } catch (RuntimeException e) {
            LOGGER.error("Error evaluating If condition: {}", condition, e);
            // An evaluation error is not a false condition: selecting Else/Case
            // defaults after a syntax or engine failure would hide the defect.
            throw e;
        }
    }

    /**
     * Preserves the legacy If behavior for direct plugin callers that have not
     * configured a scripting language on their context.
     */
    private boolean evaluateWithoutConfiguredLanguage(
            String condition, DynamicScopeContext context) {
        String expression = condition.trim();
        if (expression.startsWith("${") && expression.endsWith("}")) {
            expression = expression.substring(2, expression.length() - 1).trim();
        }

        for (String operator : new String[] {"==", "!="}) {
            int operatorIndex = expression.indexOf(operator);
            if (operatorIndex >= 0) {
                String leftName = expression.substring(0, operatorIndex).trim();
                String rightValue = unquote(expression.substring(operatorIndex + operator.length()).trim());
                Variable leftVariable = context.getVar(leftName);
                String leftValue = leftVariable == null ? "" : leftVariable.toString().trim();
                boolean equal = leftValue.equals(rightValue);
                return "==".equals(operator) ? equal : !equal;
            }
        }

        // Without a configured expression engine, only simple variable
        // truthiness and == / != are supported. Do not treat an unrecognized
        // comparison or boolean expression as a non-empty truthy string.
        for (String operator : new String[] {">=", "<=", ">", "<", "&&", "||", "!", "="}) {
            if (expression.contains(operator)) {
                throw new IllegalArgumentException(
                    "Unsupported If operator without a configured scripting language: " + operator);
            }
        }

        // Literal values are not variable names. Resolve them before consulting
        // the context (which correctly rejects names such as "0" and "false").
        if ("true".equalsIgnoreCase(expression)
                || "false".equalsIgnoreCase(expression)
                || "null".equalsIgnoreCase(expression)) {
            return isTruthyConditionValue(new NodeVariable(expression));
        }
        try {
            Double numericLiteral = Double.valueOf(expression);
            return isTruthyConditionValue(new NodeVariable(numericLiteral));
        } catch (NumberFormatException notNumericLiteral) {
            // Continue with variable lookup for non-literal expressions.
        }

        Variable variable = context.getVar(expression);
        if (variable != null) {
            return isTruthyConditionValue(variable);
        }
        return isTruthyConditionValue(new NodeVariable(expression));
    }

    private String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    /**
     * Applies the documented If truthiness rules without changing the shared
     * Variable conversion contract used by other plugins.
     */
    private boolean isTruthyConditionValue(Variable value) {
        if (value == null || value.getWrappedObject() == null) {
            return false;
        }

        Object wrapped = value.getWrappedObject();
        if (wrapped instanceof Boolean) {
            return (Boolean) wrapped;
        }
        if (wrapped instanceof Number) {
            double number = ((Number) wrapped).doubleValue();
            return !Double.isNaN(number) && number != 0.0d;
        }

        String text = value.toString().trim();
        if (text.isEmpty() || "false".equalsIgnoreCase(text) || "null".equalsIgnoreCase(text)) {
            return false;
        }
        try {
            double number = Double.parseDouble(text);
            return !Double.isNaN(number) && number != 0.0d;
        } catch (NumberFormatException ignored) {
            // Per the If contract, every non-empty non-falsy string is truthy.
            return true;
        }
    }

}