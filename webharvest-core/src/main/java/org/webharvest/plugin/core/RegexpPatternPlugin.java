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
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Pattern string for a parent {@code &lt;regexp&gt;} match.
 *
 * <p>
 * The {@code &lt;regexp-pattern&gt;} element holds the Java regular expression used by
 * {@link RegexpPlugin}. At runtime the parent reads pattern text from child
 * {@code PluginConfiguration} (body text or nested processors) rather than relying on
 * this plugin's {@link #doExecute(DynamicScopeContext)} implementation, which is a
 * placeholder returning {@link EmptyVariable}.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Extract link targets from HTML</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;regexp&gt;
 *   &lt;regexp-pattern&gt;&lt;![CDATA[&lt;a href="([^"]+)"&gt;]]&gt;&lt;/regexp-pattern&gt;
 *   &lt;regexp-source&gt;${htmlPage}&lt;/regexp-source&gt;
 * &lt;/regexp&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Capture groups in the pattern</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;regexp&gt;
 *   &lt;regexp-pattern&gt;&lt;![CDATA[(\w+)=(\d+)]]&gt;&lt;/regexp-pattern&gt;
 *   &lt;regexp-source&gt;id=7&lt;/regexp-source&gt;
 * &lt;/regexp&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Body</strong>: Regular expression text ({@code java.util.regex.Pattern} syntax)</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Standalone execution returns {@link EmptyVariable}. Match results are produced by the
 * parent {@link RegexpPlugin}.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Parent:</strong> Must appear under {@code &lt;regexp&gt;} ({@link RegexpPlugin#getConfigurationSchema()} marks {@code regexp-pattern} as required)</li>
 *   <li><strong>CDATA:</strong> Wrap patterns containing {@code &lt;}, {@code &gt;}, or {@code &amp;} in CDATA to keep XML valid</li>
 *   <li><strong>Capture groups:</strong> Parentheses define {@code group1}, {@code group2}, … published by {@link RegexpPlugin}</li>
 *   <li><strong>Placeholder runtime:</strong> Pattern evaluation is owned by the parent processor, not this detail plugin</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;regexp&gt;} - Parent matcher ({@link RegexpPlugin})</li>
 *   <li>{@code &lt;regexp-source&gt;} - Text to scan ({@link RegexpSourcePlugin})</li>
 *   <li>{@code &lt;regexp-result&gt;} - Per-match output template ({@link RegexpResultPlugin})</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see RegexpPlugin
 * @see RegexpSourcePlugin
 * @see RegexpResultPlugin
 */
@CorePlugin(
    elementName = "regexp-pattern",
    description = "Regexp pattern plugin that provides regexp pattern functionality",
    version = "2.1.0"
)
public class RegexpPatternPlugin extends AbstractPlugin {

    /**
     * Metadata for RegexpPatternPlugin.
     *
     * <p>Detail plugin - requires {@code regexp} as parent. Defines the pattern string consumed by {@link RegexpPlugin}.</p>
     */
    public static class RegexpPatternPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "regexp-pattern";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Regexp Pattern";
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
            return "Defines the regular expression pattern for matching and extraction. Must be used within regexp element. Supports Java regex syntax with capture groups (parentheses). Use CDATA for patterns with special XML characters.";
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
            CorePlugin annotation = RegexpPatternPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "regexp", "pattern", "regex", "matching", "extraction"};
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
            return RegexpPatternPlugin.class.getName();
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
            return "regexp-pattern";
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
            return new RegexpPatternPluginConfigurationSchema();
        }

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
            return "#10B981";
        }

        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Extraction";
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
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("pattern", "Regular expression pattern (from body content)", PortType.STRING, true)
            };
        }

        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports (empty for detail placeholder)
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0];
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
            return "Defines the regular expression pattern for matching and extraction. Supports Java regex syntax with capture groups.";
        }

        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0];
        }

        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Regexp Pattern Plugin",
                "Defines the regular expression pattern for matching and extraction.",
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
         * @return parent relationship requiring {@code regexp}
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return new ParentChildRelationship("regexp", true, "Regular Expression");
        }

        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         *
         * @return allowed child plugin ids (empty array here)
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0];
        }
    }

    /**
     * Configuration schema for RegexpPatternPlugin.
     */
    public static class RegexpPatternPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the regexp-pattern element";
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
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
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
        return new RegexpPatternPluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id} and pattern body content.
     *
     * @return schema from {@link RegexpPatternPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new RegexpPatternPluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration before execution.
     *
     * @param configuration parsed regexp-pattern element configuration
     * @throws PluginException when validation fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        doValidateConfiguration(configuration);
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
        getConfigurationSchema().validate(configuration);
    }

    /**
     * Placeholder execution; {@link RegexpPlugin} reads pattern content from configuration.
     *
     * @param context execution scope (unused)
     * @return {@link EmptyVariable}
     * @throws InterruptedException when nested evaluation is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        return EmptyVariable.INSTANCE;
    }
}