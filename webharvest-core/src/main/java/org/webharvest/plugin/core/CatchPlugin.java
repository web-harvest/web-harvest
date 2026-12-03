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
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;

/**
 * Exception catch block processor - handles failures from an associated {@code &lt;try&gt;} block.
 *
 * <p>
 * The {@code &lt;catch&gt;} processor runs recovery logic when an ordinary execution exception
 * occurred in the paired Try body. {@link org.webharvest.plugin.DefaultPluginBodyExecutor}
 * sets {@code ${error}} and {@code ${errorType}} before invoking Catch; this processor
 * executes its body only when {@code error} is present and not empty in the current scope.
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
 *     &lt;def var="fallback_data"&gt;Default data&lt;/def&gt;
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
 *   <li><strong>Error variables</strong>: {@code ${error}} holds the message; {@code ${errorType}} holds the root cause type name (set by Try execution, not by Catch itself)</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns the aggregated body result when an error is present; otherwise {@link EmptyVariable}.
 * Sets local {@code catchResult} to the body result when the handler runs.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Try pairing</strong>: Catch may be the final child inside Try, or the immediately following sibling of Try in the same parent body (enforced by {@link org.webharvest.plugin.DefaultPluginBodyExecutor})</li>
 *   <li><strong>Child placement</strong>: When nested in Try, Catch must be the last child; otherwise configuration fails validation at runtime</li>
   *   <li><strong>Failure policy</strong>: Ordinary runtime failures invoke Catch; Include failures, validation failures, {@link org.webharvest.exception.ScraperExecutionExitException}, and {@link InterruptedException} bypass Catch</li>
 *   <li><strong>No error</strong>: When Try succeeds, Catch body is skipped and an empty result is returned</li>
 *   <li><strong>Handler failures</strong>: Failures inside the Catch body propagate (this plugin opts into fail-fast body execution)</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;try&gt;} - Try block for exception handling</li>
 *   <li>{@code &lt;log&gt;} - Logging error messages</li>
 *   <li>{@code &lt;def&gt;} - Define fallback variables</li>
 * </ul>
 *
 * <p>See {@link TryPlugin} for additional try-catch examples.</p>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see TryPlugin
 */
@CorePlugin(
    elementName = "catch",
    description = "Catch plugin that provides the catch block for exception handling",
    version = "2.1.0",
    category = "Control"
)
public class CatchPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.CatchPlugin");

    /**
     * Metadata for CatchPlugin.
     *
     * <p>Detail plugin - requires try as parent. Handles exceptions from try block.</p>
     */
    public static class CatchPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "catch";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Catch";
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
            return "Executes the Catch child when an ordinary execution exception occurs in Try. Provides the message through ${error}. Include failures, validation failures and interruption bypass Catch.";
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
            CorePlugin annotation = CatchPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "catch", "exception", "error-handling", "try-catch", "detail"};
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
            return CatchPlugin.class.getName();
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
            return "catch";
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
            return new CatchPluginConfigurationSchema();
        }

        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-exclamation-triangle";
        }

        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#F59E0B"; // Amber for error handling detail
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
            return 200;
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
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("error", "Error details from Try (${error})", PortType.STRING, false)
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
                new OutputPort("output", "Result from body execution (error recovery)", PortType.MIXED)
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
            return "Executes the Catch child when an ordinary execution exception occurs in Try. Provides the message through ${error}. Include failures, validation failures and interruption bypass Catch.";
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
                "Catch Plugin",
                "Executes the Catch child when an ordinary execution exception occurs in Try. Provides the message through ${error}.",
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
         * @return parent relationship, or {@code null} when standalone
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return new ParentChildRelationship("try", true, "Try"); // Required parent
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
     * Configuration schema for CatchPlugin.
     */
    public static class CatchPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the catch element";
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
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins for error recovery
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

        /**
         * Reports whether this element may appear at the configuration root.
         *
         * @return {@code false}; Catch requires a Try parent
         */
        @Override
        public boolean canAppearAtRoot() {
            return false;
        }

        /**
         * Returns parent element names required by the configuration schema.
         *
         * @return required parent element names
         */
        @Override
        public String[] getRequiredParents() {
            return new String[]{"try"};
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new CatchPluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id} and executable catch body content.
     *
     * @return schema from {@link CatchPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new CatchPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed catch element configuration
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
     * Opts into fail-fast body execution so recovery-handler failures are not swallowed.
     *
     * @return {@code true} to propagate body execution failures
     */
    @Override
    protected boolean shouldPropagateBodyExecutionFailures() {
        // A failed recovery handler must not be silently swallowed by its own body executor.
        return true;
    }

    /**
     * Executes the catch body when {@code error} is set in the current scope; otherwise returns empty.
     * {@link org.webharvest.plugin.DefaultPluginBodyExecutor} sets {@code error} after Try failures
     * before invoking this processor.
     *
     * @param context execution scope including {@code error} from the paired Try
     * @return aggregated body result, or {@link EmptyVariable} when no error is present
     * @throws InterruptedException when a nested processor is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("doExecute: START");

        // Check if there was an error in the try block
        Variable errorVar = context.getVar("error");
        if (errorVar != null && !(errorVar instanceof EmptyVariable)) {
            LOGGER.info("Error detected, executing catch block: {}", errorVar);

            // Execute child elements directly in the same context (not using BodyProcessor)
            LOGGER.debug("About to execute child elements directly");
            Variable result = executeChildElementsDirectly(context);
            LOGGER.debug("Child elements executed, result={}", result);

            // Set the result as a variable in the context
            context.setLocalVar("catchResult", result);
            LOGGER.debug("Set variable 'catchResult' in context");

            return result;
        } else {
            LOGGER.debug("No error detected, skipping catch block");
            return EmptyVariable.INSTANCE;
        }
    }

    /**
     * Execute child elements directly in the same context (v2.2.x ULTRA-LEAN)
     * Uses new architecture: configuration.getChildren() + Plugin
     */
    private Variable executeChildElementsDirectly(DynamicScopeContext context) throws InterruptedException {
        // v2.2.x: Use AbstractPlugin.executeBody() which uses PluginBodyExecutor
        // PluginBodyExecutor handles children execution properly
        return super.executeBody(context);
    }
}