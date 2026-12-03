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
import org.webharvest.plugin.annotations.MasterDetailConstraint;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;

/**
 * Exception try block processor - runs guarded body content with optional {@code &lt;catch&gt;} recovery.
 *
 * <p>
 * The {@code &lt;try&gt;} processor executes its non-Catch children under fail-fast body rules.
 * Ordinary execution exceptions are handled by {@link org.webharvest.plugin.DefaultPluginBodyExecutor},
 * which sets {@code ${error}} and {@code ${errorType}} and then runs an associated
 * {@link CatchPlugin} when one is configured. This class delegates body execution to that
 * executor via {@link #doExecute(DynamicScopeContext)}; Try/Catch pairing and failure dispatch
 * are enforced in the executor, not in this type alone.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Catch nested as the final Try child</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;try&gt;
 *   &lt;http url="https://unreliable-api.com/data"/&gt;
 *   &lt;catch&gt;
 *     &lt;log message="API request failed: ${error}"/&gt;
 *     &lt;var name="fallback_data"&gt;Default data&lt;/var&gt;
 *   &lt;/catch&gt;
 * &lt;/try&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Catch as the immediately following sibling of Try</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;try&gt;
 *   &lt;http url="https://unreliable-api.com/data"/&gt;
 * &lt;/try&gt;
 * &lt;catch&gt;
 *   &lt;log message="API request failed: ${error}"/&gt;
 * &lt;/catch&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Error variables</strong>: Set by {@link org.webharvest.plugin.DefaultPluginBodyExecutor}
 *       on failure before Catch runs ({@code ${error}} message, {@code ${errorType}} root cause type name)</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns the aggregated Try body result on success, the Catch body result when recovery runs,
 * or an empty result when the Try body fails and no Catch is present. Sets local {@code tryResult}
 * to the value returned from this processor.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Catch pairing</strong>: Catch may be the final child inside Try, or the immediately
 *       following sibling of Try in the same parent body (enforced by
 *       {@link org.webharvest.plugin.DefaultPluginBodyExecutor})</li>
 *   <li><strong>Child placement</strong>: When nested, at most one Catch is allowed and it must be
 *       the last child; otherwise configuration fails at runtime with {@link IllegalArgumentException}</li>
 *   <li><strong>Catch is optional</strong>: Without Catch, an ordinary failure yields an empty result;
 *       {@code error} may remain set for the enclosing scope when no handler is configured</li>
 *   <li><strong>Failure policy</strong>: Ordinary checked and unchecked execution exceptions invoke Catch; Include failures,
 *       validation failures, {@link org.webharvest.exception.ScraperExecutionExitException}, and
 *       {@link InterruptedException} bypass Catch</li>
 *   <li><strong>Body failures</strong>: Try opts into fail-fast body execution
 *       ({@link #shouldPropagateBodyExecutionFailures()}); failures in non-Catch Try children propagate
 *       unless the executor dispatches them to Catch</li>
 *   <li><strong>Handler ownership</strong>: Catch runs outside the guarded Try body; handler failures
 *       propagate and are not re-dispatched as Try body failures</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;catch&gt;} - Catch block for recovery</li>
 *   <li>{@code &lt;log&gt;} - Logging error messages</li>
 *   <li>{@code &lt;var&gt;} - Define fallback variables</li>
 * </ul>
 *
 * <p>See {@link CatchPlugin} for catch-side behavior and additional examples.</p>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see CatchPlugin
 * @see org.webharvest.plugin.DefaultPluginBodyExecutor
 */
@CorePlugin(
    elementName = "try",
    description = "Try plugin that provides exception handling with try-catch functionality",
    version = "2.1.0",
    category = "Control"
)
@MasterDetailConstraint(
    detailType = "catch",
    maxOccurs = 1,
    minOccurs = 0,
    sectionTitle = "Catch Block",
    addLabel = "Add Catch",
    emptyLabel = "No catch block",
    primaryAttribute = "id",
    secondaryAttribute = "var",
    usesBody = true
)
public class TryPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.TryPlugin");

    /**
     * Metadata for TryPlugin.
     *
     * <p>Master plugin - allows {@code catch} as an optional detail child and arbitrary body processors.</p>
     */
    public static class TryPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "try";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Try";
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
            return "Executes body content with exception handling. If an exception occurs, the catch block is executed with error details available in ${error} variable. Essential for robust error handling, graceful degradation, and fault-tolerant scraping.";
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
            CorePlugin annotation = TryPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "try", "catch", "exception", "error-handling", "master"};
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
            return TryPlugin.class.getName();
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
            return "try";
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
            return new TryPluginConfigurationSchema();
        }

        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-shield-alt";
        }

        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#EF4444"; // Red for error handling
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
            return 180;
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
                new OutputPort("output", "Result from body execution (if no exception)", PortType.MIXED),
                new OutputPort("error", "Error details (if exception occurs, passed to catch)", PortType.STRING)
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
            return "Executes body content with exception handling. If an exception occurs, the catch block is executed with error details available in ${error} variable. Essential for robust error handling, graceful degradation, and fault-tolerant scraping. Allows catch as child.";
        }

        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+T", "Add Try-Catch", false)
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
                "Try Plugin",
                "Executes body content with exception handling. If an exception occurs, the catch block is executed with error details available in ${error} variable.",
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
         * Returns the visual-metadata detail child allow-list.
         *
         * @return allowed detail plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"catch"}; // Master plugin - allows catch child
        }

        /**
         * Reports whether arbitrary non-detail body processors may appear under Try in tooling.
         *
         * @return {@code true} when body processors beyond the detail child are allowed
         */
        @Override
        public boolean acceptsArbitraryChildren() {
            return true;
        }
    }

    /**
     * Configuration schema for TryPlugin.
     */
    public static class TryPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the try element";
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
            return new String[0]; // Body is optional, catch is optional but recommended
        }

        /**
         * Returns allowed nested detail element names from the configuration schema.
         * Non-Catch body processors are governed by runtime body execution rules.
         *
         * @return allowed detail sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"catch"}; // Allows catch child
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
         * Defers element rules to plugin lifecycle hooks where noted in code.
         *
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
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
        return new TryPluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id} and executable try body content.
     *
     * @return schema from {@link TryPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new TryPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed try element configuration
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
     * Opts into fail-fast body execution so Try child failures surface unless the body executor
     * dispatches them to an associated Catch.
     *
     * @return {@code true} to propagate body execution failures
     */
    @Override
    protected boolean shouldPropagateBodyExecutionFailures() {
        return true;
    }

    /**
     * Executes the Try body through {@link org.webharvest.plugin.DefaultPluginBodyExecutor}, which
     * applies Try/Catch pairing and failure dispatch rules.
     *
     * @param context execution scope for nested processors
     * @return aggregated body or Catch result from the executor
     * @throws InterruptedException when a nested processor is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("TryPlugin.doExecute: START");

        Variable result = executeChildElementsDirectly(context);
        context.setLocalVar("tryResult", result);
        return result;
    }

    /**
     * Execute child elements directly in the same context (v2.2.x ULTRA-LEAN)
     * Uses new architecture: PluginBodyExecutor
     */
    private Variable executeChildElementsDirectly(DynamicScopeContext context) throws InterruptedException {
        // v2.2.x: Use AbstractPlugin.executeBody() which uses PluginBodyExecutor
        return super.executeBody(context);
    }
}