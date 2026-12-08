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
import com.google.inject.Inject;
import org.webharvest.definition.Config;
import org.webharvest.definition.ConfigFactory;
import org.webharvest.definition.ConfigSource;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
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
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.templaters.BaseTemplater;

/**
 * External configuration include processor - loads and executes another configuration file.
 *
 * <p>
 * The {@code &lt;include&gt;} processor evaluates the {@code path} attribute with
 * {@link BaseTemplater}, resolves the path through the active {@link Config#getConfigSource()},
 * builds a nested {@link Config} using an injected {@link ConfigFactory}, temporarily replaces
 * {@link DynamicScopeContext#setConfig(Config)} while the included children run, and restores
 * the parent {@link Config} in a {@code finally} block. Variable bindings are shared across the
 * include boundary.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Modular includes</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 *   &lt;include path="shared/helpers.xml"/&gt;
 *   &lt;def var="afterInclude" value="done"/&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Nested relative resolution</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 *   &lt;include path="sub/first.xml"/&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Required {@code path}</strong>: Evaluated with the context scripting language; must be non-empty after evaluation</li>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns the aggregated result from executing the included configuration root children via
 * {@link DefaultPluginBodyExecutor}.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Path evaluation</strong>: {@code path} is evaluated with {@link BaseTemplater#evaluateToString(String, org.webharvest.runtime.scripting.ScriptingLanguage, DynamicScopeContext)} using the context scripting language</li>
 *   <li><strong>Active Config</strong>: Requires {@code context.getConfig()} and a non-null {@link ConfigSource}; otherwise {@link org.webharvest.plugin.exceptions.IncludeExecutionException} is thrown</li>
 *   <li><strong>ConfigFactory injection</strong>: Requires Guice-injected {@link ConfigFactory}; manually constructed plugin instances fail with an explicit message</li>
 *   <li><strong>Included config loading</strong>: Resolves via {@link ConfigSource#include(ConfigSource.Location)}, then {@link ConfigFactory#create(ConfigSource)} and {@link Config#reload()}</li>
 *   <li><strong>Context replacement</strong>: Sets the included {@link Config} on the context for the duration of child execution and restores the parent in {@code finally}</li>
 *   <li><strong>Exception translation</strong>: {@link ScraperExecutionExitException}, {@link InterruptedException}, and {@link org.webharvest.plugin.exceptions.IncludeExecutionException} propagate unchanged; other failures wrap as {@link org.webharvest.plugin.exceptions.IncludeExecutionException}</li>
 *   <li><strong>Interruption</strong>: {@link InterruptedException} re-interrupts the thread after restoring the parent {@link Config}</li>
 *   <li><strong>Failure policy</strong>: Fatal include failures bypass {@code &lt;try&gt;}/{@code &lt;catch&gt;} recovery and function-call swallowing</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;function&gt;} - Define reusable logic inline</li>
 *   <li>{@code &lt;file&gt;} - Read file content as data without executing it as configuration</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see ConfigFactory
 * @see ConfigSource
 */
@CorePlugin(
    elementName = "include",
    description = "Include plugin that includes external configuration files",
    version = "2.1.0"
)
public class IncludePlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.IncludePlugin");

    @Inject
    private ConfigFactory configFactory;

    /**
     * Supplies the runtime's plain-Java configuration factory when the host
     * construction adapter has not already injected one.
     *
     * @param configFactory borrowed host factory or runtime-scoped default
     */
    public void setConfigFactoryIfAbsent(ConfigFactory configFactory) {
        if (this.configFactory == null) {
            this.configFactory = java.util.Objects.requireNonNull(
                configFactory, "Config factory cannot be null");
        }
    }

    /**
     * Metadata for IncludePlugin.
     * 
     * <p>Standalone plugin - loads external configuration files and executes them inline at the include point.</p>
     */
    public static class IncludePluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "include";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Include";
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
            return "Includes external configuration files into the current configuration. Enables modular scraper design by allowing reuse of common configurations, shared logic, and templates. The included file must be a valid Web-Harvest configuration XML file.";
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
            CorePlugin annotation = IncludePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "core";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "include", "modular", "reuse", "configuration"};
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
            return IncludePlugin.class.getName();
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
            return "include";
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
            return new IncludePluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-file-import";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#6B7280"; // Gray for utilities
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
                new InputPort("path", "Path to configuration file to include (from path attribute)", PortType.STRING, true)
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
                new OutputPort("output", "Result from included configuration execution", PortType.MIXED)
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
            return "Includes external configuration files into the current configuration. Enables modular scraper design by allowing reuse of common configurations, shared logic, and templates.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0]; // Rarely used directly
        }
        
        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Include Plugin",
                "Includes external configuration files into the current configuration. Enables modular scraper design.",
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
     * Configuration schema for IncludePlugin.
     *
     * <p>Declares required {@code path} (file path type) and optional {@code id}; no XML body.</p>
     */
    public static class IncludePluginConfigurationSchema implements PluginConfigurationSchema {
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
                     * Returns a description of this XML attribute's purpose.
                     *
                     * @return human-readable attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the include element";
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
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                     * Returns the XML attribute name.
                     *
                     * @return XML attribute name
                     */
                    @Override
                    public String getName() {
                        return "path";
                    }

                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.FILE_PATH;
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
                        return "Path to the configuration file to include";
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
            return false;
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
         * Returns allowed nested element names from the configuration schema. This element allows no children.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // No children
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
            return new String[]{"path"};
        }

        /**
         * Performs schema-level validation before execution. Requires a non-empty {@code path} attribute.
         *
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            if (configuration == null) {
                throw new PluginValidationException("Configuration cannot be null");
            }
            
            String path = configuration.getProperty("path");
            if (path == null || path.trim().isEmpty()) {
                throw new PluginValidationException("Path attribute is required");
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
        return new IncludePluginMetadata();
    }

    /**
     * Returns the configuration schema for required {@code path} and optional {@code id}.
     *
     * @return schema from {@link IncludePluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new IncludePluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration and prepares the processor for execution.
     *
     * @param configuration parsed include element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Ensures {@code path} is present and non-empty at validation time.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String path = configuration.getProperty("path");
        if (path == null || path.trim().isEmpty()) {
            throw new PluginValidationException("Path attribute is required");
        }
    }

    /**
     * Evaluates {@code path}, loads the included configuration, swaps {@link Config} on the
     * context for child execution, and restores the parent configuration in {@code finally}.
     *
     * @param context execution scope shared with the included configuration
     * @return aggregated variable from included root children
     * @throws InterruptedException when included execution is interrupted (thread re-interrupted)
     * @throws org.webharvest.plugin.exceptions.IncludeExecutionException when path, config source, injection, or load fails
     * @throws ScraperExecutionExitException when included content triggers exit (propagated unchanged)
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        final String configuredPath = getConfiguration().getProperty("path");
        final String path = BaseTemplater.evaluateToString(
                configuredPath, context.getScriptingLanguage(), context);
        if (path == null || path.trim().isEmpty()) {
            throw new org.webharvest.plugin.exceptions.IncludeExecutionException(
                    "IncludePlugin requires a non-empty 'path' attribute");
        }

        final Config parentConfig = context.getConfig();
        if (parentConfig == null || parentConfig.getConfigSource() == null) {
            throw new org.webharvest.plugin.exceptions.IncludeExecutionException(
                    "Cannot resolve include '" + path + "' because the active configuration source is unavailable");
        }
        if (configFactory == null) {
            throw new org.webharvest.plugin.exceptions.IncludeExecutionException(
                    "Cannot execute include '" + path
                    + "' because ConfigFactory was not injected; IncludePlugin requires the configured Guice injector");
        }

        try {
            final ConfigSource.Location location = new ConfigSource.Location() {
                /**
                 * Returns the location label used when resolving the included configuration source.
                 *
                 * @return evaluated include path
                 */
                @Override
                public String toString() {
                    return path;
                }
            };
            final ConfigSource includedSource =
                    parentConfig.getConfigSource().include(location);
            final Config includedConfig = configFactory.create(includedSource);
            includedConfig.reload();

            final PluginConfigurationTree tree = includedConfig.getConfigurationTree();
            if (tree == null || tree.getConfiguration() == null) {
                throw new IllegalStateException("Included configuration has no root element: " + path);
            }

            context.setConfig(includedConfig);
            try {
                LOGGER.debug("Executing included configuration: {}", includedSource.getLocation());
                return createBodyExecutor(context).executeChildren(
                        tree.getConfiguration().getChildren(), context);
            } finally {
                context.setConfig(parentConfig);
            }
        } catch (ScraperExecutionExitException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (org.webharvest.plugin.exceptions.IncludeExecutionException e) {
            throw e;
        } catch (Exception e) {
            throw new org.webharvest.plugin.exceptions.IncludeExecutionException(
                    "Failed to include configuration '" + path + "'", e);
        }
    }
}





