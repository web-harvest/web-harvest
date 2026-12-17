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
import org.webharvest.exception.PluginException;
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
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;


/**
 * Multi-branch conditional processor - evaluates {@code &lt;if&gt;} branches and optional default {@code &lt;else&gt;}.
 *
 * <p>
 * The {@code &lt;case&gt;} processor walks child {@link IfPlugin} elements in document order,
 * evaluates each {@code condition} via {@link IfPlugin#matchesCondition(DynamicScopeContext)},
 * and executes the first matching branch through the normal plugin lifecycle.
 * An optional {@link ElsePlugin} child (at most one) runs when no {@code &lt;if&gt;} condition matches.
 * {@code &lt;if&gt;} elements nested inside Case do not use their own sibling {@code &lt;else&gt;} for
 * branch selection; Case owns default-branch semantics.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Route by HTTP status</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;case&gt;
 *   &lt;if condition="${httpStatus == '200'}"&gt;
 *     &lt;def var="result" value="success"/&gt;
 *   &lt;/if&gt;
 *   &lt;if condition="${httpStatus == '404'}"&gt;
 *     &lt;def var="result" value="not_found"/&gt;
 *   &lt;/if&gt;
 *   &lt;if condition="${httpStatus &gt;= '500'}"&gt;
 *     &lt;def var="result" value="server_error"/&gt;
 *   &lt;/if&gt;
 *   &lt;else&gt;
 *     &lt;def var="result" value="unknown"/&gt;
 *   &lt;/else&gt;
 * &lt;/case&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: User role-based processing</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;case&gt;
 *   &lt;if condition="${userRole == 'admin'}"&gt;
 *     &lt;def var="permissions" value="full_access"/&gt;
 *   &lt;/if&gt;
 *   &lt;if condition="${userRole == 'moderator'}"&gt;
 *     &lt;def var="permissions" value="moderate_content"/&gt;
 *   &lt;/if&gt;
 *   &lt;if condition="${userRole == 'user'}"&gt;
 *     &lt;def var="permissions" value="basic_access"/&gt;
 *   &lt;/if&gt;
 *   &lt;else&gt;
 *     &lt;def var="permissions" value="guest_access"/&gt;
 *   &lt;/else&gt;
 * &lt;/case&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Body children</strong>: One or more {@code &lt;if&gt;} branches and at most one {@code &lt;else&gt;} default branch</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns the variable from the first matching {@link IfPlugin} branch, the {@link ElsePlugin} body when
 * no condition matches, or {@link EmptyVariable} when there is no match and no default branch.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Sequential evaluation</strong>: Branches are tested in document order; the first match wins</li>
 *   <li><strong>Condition errors</strong>: Failures while evaluating a condition propagate; they are not treated as a non-match</li>
 *   <li><strong>Branch cleanup</strong>: Non-matching {@code &lt;if&gt;} instances are {@link org.webharvest.plugin.Plugin#cleanup() cleaned up} before the next branch is tested</li>
 *   <li><strong>Structure validation</strong>: At most one {@code &lt;else&gt;}; only {@code &lt;if&gt;} and {@code &lt;else&gt;} are allowed as Case children</li>
 *   <li><strong>Registry types</strong>: Child elements must instantiate {@link IfPlugin} and {@link ElsePlugin} via the core registry</li>
 *   <li><strong>Else detail</strong>: {@link MasterDetailConstraint} allows at most one Else section in visual tooling</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;if&gt;} - Conditional branch with {@code condition} attribute</li>
 *   <li>{@code &lt;else&gt;} - Default branch when no {@code &lt;if&gt;} matches</li>
 *   <li>{@code &lt;def&gt;} - Define variables inside a branch body</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see IfPlugin
 * @see ElsePlugin
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "case",
    description = "Case plugin that provides conditional execution with multiple if-else branches",
    version = "2.1.0",
    category = "Control"
)
@MasterDetailConstraint(
    detailType = "else",
    maxOccurs = 1,
    minOccurs = 0,
    sectionTitle = "Else Branch",
    addLabel = "Add Else"
)
public class CasePlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.CasePlugin");

    /**
     * Metadata for CasePlugin.
     *
     * <p>Master plugin - allows {@code if} and {@code else} as children. Multi-branch conditional execution.</p>
     */
    public static class CasePluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "case";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Case";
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
            return "Multi-branch conditional processor - evaluates multiple if-else conditions in sequence and executes the first matching branch. Equivalent to if-else-if chains but with cleaner syntax. Provides structured conditional logic for routing execution flow.";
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
            CorePlugin annotation = CasePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "case", "conditional", "if", "else", "switch", "master"};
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
            return CasePlugin.class.getName();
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
            return "case";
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
        /**
     * Returns the configuration schema for optional {@code id} and {@code if}/{@code else} branch children.
     *
     * @return schema from {@link CasePluginMetadata}
     */
        public PluginConfigurationSchema getConfigurationSchema() {
            return new CasePluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-code-branch";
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
            return new InputPort[0]; // No input ports
        }
        
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Result from executed branch", PortType.MIXED)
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
            return "Multi-branch conditional processor - evaluates multiple if-else conditions in sequence and executes the first matching branch. Allows if and else as children. Provides structured conditional logic for routing execution flow.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+C", "Add Case", false)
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
                "Case Plugin",
                "Multi-branch conditional processor - evaluates multiple if-else conditions in sequence and executes the first matching branch.",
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
         * Returns the visual-metadata child allow-list.
         *
         * @return allowed child plugin element names ({@code if}, {@code else})
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"if", "else"}; // Master plugin - allows if and else
        }
    }
    
    /**
     * Configuration schema for CasePlugin element attributes and body children.
     */
    public static class CasePluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the case element";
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
            return new String[]{"if"};
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"if", "else"};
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
        return new CasePluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id} and {@code if}/{@code else} branch children.
     *
     * @return schema from {@link CasePluginMetadata}
     */
        public PluginConfigurationSchema getConfigurationSchema() {
        return new CasePluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed case element configuration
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
     * Selects and executes the first matching {@link IfPlugin} branch, or the default {@link ElsePlugin}.
     * Validates branch structure (allowed element types, single default Else) before evaluating conditions.
     * Uses {@link IfPlugin#matchesCondition(DynamicScopeContext)} for branch selection and
     * {@link IfPlugin#execute(DynamicScopeContext)} for the matching branch so lifecycle events and cleanup run.
     *
     * @param context execution scope for condition evaluation and branch bodies
     * @return result from the chosen branch, or {@link EmptyVariable} when nothing matches
     * @throws InterruptedException when a nested processor is interrupted
     * @throws IllegalArgumentException when branch children violate Case structure rules
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.info("CasePlugin.doExecute: START");

        java.util.List<PluginConfiguration> branches = getConfiguration().getChildren();
        PluginConfiguration defaultBranch = null;
        for (PluginConfiguration child : branches) {
            if ("else".equals(child.getElementName())) {
                if (defaultBranch != null) {
                    throw new IllegalArgumentException(
                            "Case may contain only one default Else branch");
                }
                defaultBranch = child;
            } else if (!"if".equals(child.getElementName())) {
                throw new IllegalArgumentException(
                        "Unsupported Case branch element '" + child.getElementName()
                                + "'; expected If or Else");
            }
        }

        org.webharvest.plugin.DefaultPluginBodyExecutor bodyExecutor =
                org.webharvest.plugin.DefaultPluginBodyExecutor.forContext(context);
        for (PluginConfiguration child : branches) {
            if ("else".equals(child.getElementName())) {
                continue;
            }

            org.webharvest.plugin.Plugin childPlugin = bodyExecutor.createChildPlugin(child, context);
            if (childPlugin instanceof org.webharvest.runtime.composition.PluginInstanceLease) {
                org.webharvest.runtime.composition.PluginInstanceLease lease =
                        (org.webharvest.runtime.composition.PluginInstanceLease) childPlugin;
                try (org.webharvest.runtime.composition.PluginInstanceLease branchLease = lease) {
                    if (!branchLease.isInstanceOf(IfPlugin.class)) {
                        throw invalidBranchPlugin(branchLease, "IfPlugin");
                    }
                    final boolean matches = branchLease.matchesCondition(context);
                    if (matches) {
                        LOGGER.debug("CasePlugin: executing first matching If branch");
                        return branchLease.execute(context);
                    }
                }
            } else {
                if (!(childPlugin instanceof IfPlugin)) {
                    throw invalidBranchPlugin(childPlugin, "IfPlugin");
                }
                IfPlugin branch = (IfPlugin) childPlugin;
                try {
                    if (branch.matchesCondition(context)) {
                        LOGGER.debug("CasePlugin: executing first matching If branch");
                        return branch.execute(context);
                    }
                } finally {
                    branch.cleanup();
                }
            }
        }

        if (defaultBranch != null) {
            org.webharvest.plugin.Plugin fallback = bodyExecutor.createChildPlugin(defaultBranch, context);
            if (fallback instanceof org.webharvest.runtime.composition.PluginInstanceLease) {
                org.webharvest.runtime.composition.PluginInstanceLease lease =
                        (org.webharvest.runtime.composition.PluginInstanceLease) fallback;
                try (org.webharvest.runtime.composition.PluginInstanceLease fallbackLease = lease) {
                    if (!fallbackLease.isInstanceOf(ElsePlugin.class)) {
                        throw invalidBranchPlugin(fallbackLease, "ElsePlugin");
                    }
                    LOGGER.debug("CasePlugin: executing default Else branch");
                    return fallbackLease.execute(context);
                }
            }
            if (!(fallback instanceof ElsePlugin)) {
                throw invalidBranchPlugin(fallback, "ElsePlugin");
            }
            try {
                LOGGER.debug("CasePlugin: executing default Else branch");
                return fallback.execute(context);
            } finally {
                fallback.cleanup();
            }
        }

        LOGGER.debug("CasePlugin: no matching branch and no default Else");
        return EmptyVariable.INSTANCE;
    }
    private IllegalStateException invalidBranchPlugin(
            org.webharvest.plugin.Plugin plugin, String expectedType) {
        IllegalStateException failure = new IllegalStateException(
                "Registered branch element must create " + expectedType + ", but created "
                        + plugin.getClass().getName());
        try {
            plugin.cleanup();
        } catch (RuntimeException | Error cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
        return failure;
    }

}





