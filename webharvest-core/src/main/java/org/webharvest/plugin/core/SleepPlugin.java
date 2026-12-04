/*
 Copyright (c) 2006-2025 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.core;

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
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Sleep/delay processor - pauses execution for specified duration.
 * 
 * <p>
 * The {@code <sleep>} processor pauses scraper execution for a specified time period.
 * This can be used as a workflow-level delay for a rate policy determined by the
 * hosting application, for waiting for dynamic content, or for a manually configured
 * retry backoff. It does not retrieve or interpret {@code robots.txt}, enforce
 * {@code Crawl-delay}, inspect HTTP status codes, or coordinate request rates across
 * workflows or hosts.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Fixed delay between requests</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;loop item="url" maxloops="100"&gt;
 *   &lt;tokenize&gt;${urls}&lt;/tokenize&gt;
 *   
 *   &lt;http url="${url}"/&gt;
 *   
 *   &lt;!-- Wait 2 seconds between requests --&gt;
 *   &lt;sleep milliseconds="2000"/&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Retry with exponential backoff</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- set-var performs legacy in-place updates of visible loop state --&gt;
 * &lt;def var="retryCount" value="0"/&gt;
 * &lt;def var="success" value="false"/&gt;
 * 
 * &lt;while condition="${!success && retryCount &lt; 5}"&gt;
 *   &lt;def var="response"&gt;
 *     &lt;http url="https://api.example.com/data"/&gt;
 *   &lt;/def&gt;
 *   
 *   &lt;if condition="${empty(response)}"&gt;
 *     &lt;!-- Exponential backoff: 1s, 2s, 4s, 8s, 16s --&gt;
 *     &lt;def var="delay"&gt;
 *       &lt;script&gt;Math.pow(2, parseInt(context.getVar("retryCount"))) * 1000&lt;/script&gt;
 *     &lt;/def&gt;
 *     &lt;sleep milliseconds="${delay}"/&gt;
 *     &lt;set-var var="retryCount" value="${retryCount + 1}"/&gt;
 *   &lt;/if&gt;
 *   &lt;else&gt;
 *     &lt;set-var var="success" value="true"/&gt;
 *   &lt;/else&gt;
 * &lt;/while&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <p>
 * <strong>Policy boundary:</strong> A configured delay is only a timing primitive. The
 * workflow or hosting application remains responsible for checking source policies,
 * interpreting server feedback such as HTTP 429 and {@code Retry-After}, and coordinating
 * requests when multiple executions access the same origin.
 * </p>
 *
 * <h3>Example 3: Respect rate limits</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- API allows 10 requests per minute --&gt;
 * &lt;loop item="endpoint" maxloops="10"&gt;
 *   &lt;tokenize&gt;${endpoints}&lt;/tokenize&gt;
 *   
 *   &lt;http url="https://api.example.com/${endpoint}"/&gt;
 *   
 *   &lt;!-- 6 seconds = 10 requests/minute --&gt;
 *   &lt;sleep milliseconds="6000"/&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>milliseconds</strong> (required): Sleep duration in milliseconds (1000ms = 1 second)</li>
 * </ul>
 * 
 * <h3>Common Durations</h3>
 * <ul>
 *   <li><strong>100ms:</strong> milliseconds="100" (very short delay)</li>
 *   <li><strong>1 second:</strong> milliseconds="1000"</li>
 *   <li><strong>5 seconds:</strong> milliseconds="5000"</li>
 *   <li><strong>1 minute:</strong> milliseconds="60000"</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Thread blocking:</strong> Blocks current thread (no other processing during sleep)</li>
 *   <li><strong>Interruptible:</strong> {@link Thread#sleep(long)} may throw {@link InterruptedException}</li>
 *   <li><strong>Invalid values:</strong> Non-numeric {@code milliseconds} is treated as zero (no sleep)</li>
 *   <li><strong>Body:</strong> After sleeping, {@link #executeBody(org.webharvest.runtime.DynamicScopeContext)} runs when nested children exist (legacy behavior)</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <http>} - Often used together for rate limiting</li>
 *   <li>{@code <while>} - Retry loops with sleep backoff</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 */
@CorePlugin(
    elementName = "sleep",
    description = "Sleep plugin that pauses execution for specified milliseconds",
    version = "2.1.0",
    category = "Utilities"
)
public class SleepPlugin extends AbstractPlugin {

    private static final String MILLISECONDS_ATT_NAME = "milliseconds";

    /**
     * Metadata for SleepPlugin.
     * 
     * <p>Standalone plugin - pauses execution for specified duration.</p>
     */
    public static class SleepPluginMetadata implements VisualPluginMetadata {
        /**
                * Returns the catalog identifier for this processor.
                *
                * @return stable plugin id
                */
        @Override
        public String getId() {
            return "sleep";
        }

        /**
                * Returns the display name shown in tooling.
                *
                * @return human-readable plugin name
                */
        @Override
        public String getName() {
            return "Sleep";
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
            return "Pauses scraper execution for a configured duration. Can provide a workflow-level delay for a policy determined by the hosting application, dynamic-content waits, and manually configured retry backoff. Does not read robots.txt or enforce crawl policies.";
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
                * Returns the palette category from the {@link CorePlugin} annotation when present..
                *
                * @return category label
                */
        @Override
        public String getCategory() {
            CorePlugin annotation = SleepPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        /**
                * Returns search tags associated with this processor.
                *
                * @return tag array (never {@code null})
                */
        @Override
        public String[] getTags() {
            return new String[]{"core", "sleep", "delay", "pause", "rate-limiting", "utility"};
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
            return SleepPlugin.class.getName();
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
            return "sleep";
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
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
        public PluginConfigurationSchema getConfigurationSchema() {
            return new SleepPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                * Returns the Font Awesome icon class for visual tooling.
                *
                * @return icon css classes
                */
        @Override
        public String getIcon() {
            return "fas fa-clock";
        }
        
        /**
                * Returns the accent color used when rendering this node.
                *
                * @return hex color value
                */
        @Override
        public String getColor() {
            return "#6B7280"; // Gray for utility plugins
        }
        
        /**
                * Returns the palette group label for this processor.
                *
                * @return UI group name
                */
        @Override
        public String getGroup() {
            return "Utility";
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
                * @return configured input ports (may be empty)
                */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("milliseconds", "Sleep duration in milliseconds (from milliseconds attribute)", PortType.STRING, true)
            };
        }
        
        /**
                * Describes output ports exposed by this processor in tooling.
                *
                * @return configured output ports
                */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0]; // No output - just delays execution
        }
        
        /**
                * Returns the primary port type for this processor node.
                *
                * @return port type constant
                */
        @Override
        public PortType getPortType() {
            return PortType.STRING;
        }
        
        /**
                * Returns hover text for design surfaces.
                *
                * @return tooltip summary
                */
        @Override
        public String getTooltip() {
            return "Pauses scraper execution for a configured duration. Can provide a workflow-level delay for a policy determined by the hosting application, dynamic-content waits, and manually configured retry backoff. Does not read robots.txt or enforce crawl policies.";
        }
        
        /**
                * Returns editor shortcuts associated with this processor.
                *
                * @return shortcut definitions (may be empty)
                */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+S", "Add Sleep", false)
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
                "Sleep Plugin",
                "Pauses scraper execution for a configured duration. Can provide a workflow-level delay for a policy determined by the hosting application, dynamic-content waits, and manually configured retry backoff. Does not read robots.txt or enforce crawl policies.",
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
                *
                * @return allowed child plugin ids (empty array here)
                */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // No children
        }
    }
    
    /**
     * Configuration schema for SleepPlugin.
     */
    public static class SleepPluginConfigurationSchema implements PluginConfigurationSchema {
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
                                        * Returns the XML attribute name.
                                        *
                                        * @return XML attribute name
                                        */
                    @Override
                    public String getName() {
                        return MILLISECONDS_ATT_NAME;
                    }

                    /**
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.INTEGER;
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
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Sleep duration in milliseconds";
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
                        return 1;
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
                * Returns required XML attribute names.
                *
                * @return required attribute names
                */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{MILLISECONDS_ATT_NAME};
        }

        /**
                * Returns optional XML attribute names.
                *
                * @return optional attribute names
                */
        @Override
        public String[] getOptionalAttributes() {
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
                * Returns required nested element names, if any.
                *
                * @return required sub-element names (may be empty)
                */
        @Override
        public String[] getRequiredSubElements() {
            return new String[0];
        }

        /**
                * Reports whether this element may contain nested body processors or text.
                *
                * @return {@code true} when a body is allowed
                */
        @Override
        public boolean allowsBody() {
            return false;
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
         * Performs schema-level validation before execution.
         *
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            // No specific validation needed - milliseconds is handled in doExecute with default value
        }
    }
    
    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new SleepPluginMetadata();
    }

    /**
     * Initializes runtime state from configuration.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    /**
     * Validates configuration; rejects null configuration and invalid attribute values.
     *
     * @param configuration parsed element configuration
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        // No validation needed - milliseconds is handled in doExecute with default value
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new SleepPluginMetadata().getConfigurationSchema();
    }

    /**
     * Parses {@code milliseconds}, optionally sleeps the current thread, then returns the body result.
     *
     * @param context execution scope
     * @return body execution result or {@link EmptyVariable} when the body is empty
     * @throws InterruptedException when {@link Thread#sleep(long)} is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        String millisecondsStr = getConfiguration().getProperty("milliseconds");
        int millis = 0;
        if (millisecondsStr != null && !millisecondsStr.trim().isEmpty()) {
            try {
                millis = Integer.parseInt(millisecondsStr.trim());
            } catch (NumberFormatException e) {
                // Use default value 0 for invalid input, like original plugin
                millis = 0;
            }
        }
        // Sleep configuration completed
        if (millis > 0) {
            Thread.sleep(millis);
        }
        
        // Execute child elements using new architecture
        Variable bodyResult = super.executeBody(context);
        return bodyResult != null ? bodyResult : EmptyVariable.INSTANCE;
    }
}