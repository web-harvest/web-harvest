/*
 * Copyright (c) 2006-2025 the original author or authors.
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
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Feature Request #2: Log Plugin
 * 
 * <p>
 * Writes text to standard output (stdout) or standard error (stderr).
 * Useful for debugging, progress monitoring, and integration with CI/CD pipelines.
 * </p>
 * 
 * <h2>Overview</h2>
 * <p>
 * The {@code <log>} plugin provides a simple way to output messages during scraper execution.
 * Unlike the {@code <echo>} plugin which stores values in variables, {@code <log>} writes
 * directly to console streams, making it perfect for:
 * </p>
 * <ul>
 *   <li><strong>Debugging:</strong> Track execution flow and variable values</li>
 *   <li><strong>Progress Monitoring:</strong> Show scraping progress in real-time</li>
 *   <li><strong>Error Reporting:</strong> Log errors to stderr for CI/CD visibility</li>
 *   <li><strong>Production Monitoring:</strong> Track scraper behavior in batch mode</li>
 * </ul>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>dest</strong> (optional): Destination stream
 *     <ul>
 *       <li>"out" - Standard output (default)</li>
 *       <li>"err" - Standard error</li>
 *     </ul>
 *   </li>
 * </ul>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Basic Progress Logging</h3>
 * <pre>{@code
 * &lt;config&gt;
 *     &lt;loop item="url" index="i"&gt;
 *         &lt;list&gt;
 *             &lt;template&gt;https://page1.com&lt;/template&gt;
 *             &lt;template&gt;https://page2.com&lt;/template&gt;
 *             &lt;template&gt;https://page3.com&lt;/template&gt;
 *         &lt;/list&gt;
 *         
 *         &lt;log&gt;Processing page ${i}: ${url}&lt;/log&gt;
 *         
 *         &lt;var-def name="response"&gt;
 *             &lt;http url="${url}"/&gt;
 *         &lt;/var-def&gt;
 *     &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Error Logging</h3>
 * <pre>{@code
 * &lt;config&gt;
 *     &lt;try&gt;
 *         &lt;var-def name="data"&gt;
 *             &lt;http url="https://api.example.com/data"/&gt;
 *         &lt;/var-def&gt;
 *     &lt;/try&gt;
 *     &lt;catch&gt;
 *         &lt;log dest="err"&gt;ERROR: Failed to fetch data - ${sys.exception}&lt;/log&gt;
 *         &lt;log dest="err"&gt;Timestamp: ${sys.currentTime()}&lt;/log&gt;
 *     &lt;/catch&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Debug Information</h3>
 * <pre>{@code
 * &lt;config&gt;
 *     &lt;log&gt;Starting scraper...&lt;/log&gt;
 *     
 *     &lt;var-def name="page"&gt;
 *         &lt;http url="https://example.com"/&gt;
 *     &lt;/var-def&gt;
 *     
 *     &lt;log&gt;Page fetched: ${sys.length(page)} bytes&lt;/log&gt;
 *     
 *     &lt;var-def name="title"&gt;
 *         &lt;xpath type="css" expression="title"&gt;
 *             &lt;html-to-xml&gt;${page}&lt;/html-to-xml&gt;
 *         &lt;/xpath&gt;
 *     &lt;/var-def&gt;
 *     
 *     &lt;log&gt;Title extracted: ${title}&lt;/log&gt;
 *     &lt;log&gt;Scraper completed successfully!&lt;/log&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: Conditional Logging</h3>
 * <pre>{@code
 * &lt;config&gt;
 *     &lt;var-def name="count"&gt;
 *         &lt;xpath expression="count(//item)"&gt;
 *             &lt;html-to-xml&gt;${response}&lt;/html-to-xml&gt;
 *         &lt;/xpath&gt;
 *     &lt;/var-def&gt;
 *     
 *     &lt;if condition="${count &gt; 0}">
 *         &lt;log&gt;Found ${count} items to process&lt;/log&gt;
 *     &lt;/if&gt;
 *     &lt;else&gt;
 *         &lt;log dest="err"&gt;WARNING: No items found!&lt;/log&gt;
 *     &lt;/else&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Best Practices</h3>
 * <ul>
 *   <li><strong>Use stdout for info:</strong> Progress, status, normal messages</li>
 *   <li><strong>Use stderr for errors:</strong> Errors, warnings, failures</li>
 *   <li><strong>Include context:</strong> Add timestamps, iteration counters, variable values</li>
 *   <li><strong>Be concise:</strong> Short messages are easier to read in logs</li>
 *   <li><strong>Structure messages:</strong> Use prefixes like [INFO], [ERROR], [DEBUG]</li>
 * </ul>
 * 
 * <h3>Integration with CI/CD</h3>
 * <p>
 * LogPlugin is particularly useful in CI/CD pipelines:
 * </p>
 * <ul>
 *   <li>Stdout messages appear in build logs</li>
 *   <li>Stderr triggers CI/CD error detection</li>
 *   <li>Real-time monitoring during batch execution</li>
 *   <li>No file management needed</li>
 * </ul>
 * 
 * <h3>Comparison with Alternatives</h3>
 * 
 * <table border="1">
 * <caption>Logging output alternatives</caption>
 *   <tr>
 *     <th>Feature</th>
 *     <th>&lt;log&gt;</th>
 *     <th>&lt;echo&gt;</th>
 *     <th>SLF4J</th>
 *   </tr>
 *   <tr>
 *     <td>Console output</td>
 *     <td>✅ Yes</td>
 *     <td>❌ No (variables)</td>
 *     <td>✅ Yes (Java)</td>
 *   </tr>
 *   <tr>
 *     <td>stdout/stderr control</td>
 *     <td>✅ Yes</td>
 *     <td>❌ No</td>
 *     <td>⚠️ Via config</td>
 *   </tr>
 *   <tr>
 *     <td>XML usage</td>
 *     <td>✅ Direct</td>
 *     <td>✅ Direct</td>
 *     <td>❌ Java only</td>
 *   </tr>
 *   <tr>
 *     <td>CI/CD friendly</td>
 *     <td>✅ Perfect</td>
 *     <td>❌ No</td>
 *     <td>✅ Yes</td>
 *   </tr>
 * </table>
 * 
 * <h3>Return Value</h3>
 * <p>
 * The plugin returns the logged message as a {@link Variable}, allowing it to be
 * used in variable assignments or passed to other processors.
 * </p>
 * 
 * <pre>{@code
 * &lt;!-- Log AND store the message --&gt;
 * &lt;var-def name="status"&gt;
 *     &lt;log&gt;Processing completed at ${sys.currentTime()}&lt;/log&gt;
 * &lt;/var-def&gt;
 * }</pre>
 * 
 * <h3>Return Value</h3>
 * <p>
 * Writes the evaluated body to {@code System.out} or {@code System.err} based on {@code dest}
 * (default {@code out}). Returns a {@link NodeVariable} holding the message when body content
 * is non-empty; otherwise {@link EmptyVariable}.
 * </p>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.2.0
 */
@CorePlugin(
    elementName = "log",
    description = "Log plugin that writes text to stdout or stderr",
    version = "2.2.0",
    category = "Utilities"
)
public class LogPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(LogPlugin.class);
    
    private String dest;

    /**
     * Validates configuration; rejects null configuration and invalid attribute values.
     *
     * @param configuration parsed element configuration
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String dest = configuration.getProperty("dest");
        if (dest != null && !dest.isEmpty()) {
            if (!"out".equals(dest) && !"err".equals(dest)) {
                throw new PluginValidationException("dest must be 'out' or 'err', got: " + dest);
            }
        }
    }

    /**
     * Initializes runtime state from configuration.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        this.dest = configuration.getProperty("dest");
        if (this.dest == null || this.dest.trim().isEmpty()) {
            this.dest = "out"; // Default to stdout
        }
        
        LOGGER.debug("LogPlugin initialized: dest={}", this.dest);
    }

    /**
     * Executes the processor against the current scope.
     *
     * @param context execution scope
     * @return processor result variable
     * @throws InterruptedException when execution is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Read inline XML text first, then execute nested body plugins if present.
        Variable bodyContent = getBodyTextContent(context);
        
        if (bodyContent == null || bodyContent instanceof EmptyVariable) {
            return EmptyVariable.INSTANCE;
        }
        
        String message = bodyContent.toString();
        
        // Write to appropriate stream
        return writeLog(message, this.dest);
    }
    
    /**
     * Write log message to stdout or stderr.
     * TDD helper method for testing.
     * 
     * @param message Message to log
     * @param destination "out" for stdout, "err" for stderr
     * @return Original message as Variable
     */
    protected Variable writeLog(String message, String destination) {
        if ("err".equals(destination)) {
            System.err.println(message);
            LOGGER.debug("Logged to stderr: {}", message);
        } else {
            System.out.println(message);
            LOGGER.debug("Logged to stdout: {}", message);
        }
        
        return new NodeVariable(message);
    }

    /**
     * Metadata for LogPlugin.
     * 
     * <p>Standalone plugin - writes text to standard output (stdout) or standard error (stderr).</p>
     */
    public static class LogPluginMetadata implements VisualPluginMetadata {
        /**
                * Returns the catalog identifier for this processor.
                *
                * @return stable plugin id
                */
        @Override
        public String getId() {
            return "log";
        }

        /**
                * Returns the display name shown in tooling.
                *
                * @return human-readable plugin name
                */
        @Override
        public String getName() {
            return "Log";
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
            return "Writes text to standard output (stdout) or standard error (stderr). Essential for debugging, progress monitoring, and integration with CI/CD pipelines. Supports variable interpolation in messages.";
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
            CorePlugin annotation = LogPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        /**
                * Returns search tags associated with this processor.
                *
                * @return tag array (never {@code null})
                */
        @Override
        public String[] getTags() {
            return new String[]{"core", "log", "output", "debug", "console", "utility", "monitoring"};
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
            return LogPlugin.class.getName();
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
            return "log";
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
            return new LogPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                * Returns the Font Awesome icon class for visual tooling.
                *
                * @return icon css classes
                */
        @Override
        public String getIcon() {
            return "fas fa-file-alt";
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
            return 200;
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
                new InputPort("message", "Log message (from body content)", PortType.STRING, true)
            };
        }
        
        /**
                * Describes output ports exposed by this processor in tooling.
                *
                * @return configured output ports
                */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0]; // No output - writes to console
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
            return "Writes text to standard output (stdout) or standard error (stderr). Essential for debugging, progress monitoring, and integration with CI/CD pipelines. Supports variable interpolation in messages.";
        }
        
        /**
                * Returns editor shortcuts associated with this processor.
                *
                * @return shortcut definitions (may be empty)
                */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+L", "Add Log", false)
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
                "Log Plugin",
                "Writes text to standard output (stdout) or standard error (stderr). Essential for debugging and progress monitoring.",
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
            return new String[0]; // Can contain any child plugins for message generation
        }
    }
    
    /**
     * Configuration schema for LogPlugin.
     */
    public static class LogPluginConfigurationSchema implements PluginConfigurationSchema {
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
                                        * Returns the display name shown in tooling.
                                        *
                                        * @return human-readable plugin name
                                        */
                    @Override
                    public String getName() {
                        return "dest";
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
                                return "out";
                            }

                            /**
                                                        * Returns a summary of what this processor does at runtime.
                                                        *
                                                        * @return plugin description for catalogs
                                                        */
                            @Override
                            public String getDescription() {
                                return "Destination: 'out' for stdout, 'err' for stderr";
                            }

                            /**
                                                        * Returns enumerated allowed values when the attribute is restricted.
                                                        *
                                                        * @return allowed values or {@code null} when unrestricted
                                                        */
                            @Override
                            public String[] getAllowedValues() {
                                return new String[]{"out", "err"};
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
                * Returns required XML attribute names.
                *
                * @return required attribute names
                */
        @Override
        public String[] getRequiredAttributes() {
            return new String[0];
        }

        /**
                * Returns optional XML attribute names.
                *
                * @return optional attribute names
                */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"dest"};
        }

        /**
                * Returns allowed nested element names from the configuration schema.
                *
                * @return allowed sub-element names
                */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins for message generation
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
            return true;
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
        return new LogPluginMetadata();
    }
    
    /**
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new LogPluginMetadata().getConfigurationSchema();
    }
}
