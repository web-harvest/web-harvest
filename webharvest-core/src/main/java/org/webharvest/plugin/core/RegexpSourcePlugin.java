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
 * Source text for a parent {@code &lt;regexp&gt;} match.
 *
 * <p>
 * The {@code &lt;regexp-source&gt;} element supplies the haystack text for
 * {@link RegexpPlugin}. The parent evaluates body content (plain text, variables, or nested
 * processors) via {@link RegexpPlugin}'s child extraction helpers. This plugin's
 * {@link #doExecute(DynamicScopeContext)} returns {@link EmptyVariable} when run in isolation.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Inline source text</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;regexp&gt;
 *   &lt;regexp-pattern&gt;&lt;![CDATA[\d{3}-\d{3}-\d{4}]]&gt;&lt;/regexp-pattern&gt;
 *   &lt;regexp-source&gt;Call us at 555-123-4567&lt;/regexp-source&gt;
 * &lt;/regexp&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Variable or HTTP body as source</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="page"&gt;&lt;http url="https://example.com"/&gt;&lt;/def&gt;
 * &lt;regexp&gt;
 *   &lt;regexp-pattern&gt;&lt;![CDATA[&lt;a href="([^"]+)"&gt;]]&gt;&lt;/regexp-pattern&gt;
 *   &lt;regexp-source&gt;${page}&lt;/regexp-source&gt;
 * &lt;/regexp&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Optional {@code id}</strong>: Element identifier for tooling</li>
 *   <li><strong>Body</strong>: Text or nested processors that yield the match input</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Standalone execution returns {@link EmptyVariable}. The parent {@link RegexpPlugin} returns
 * an empty {@link org.webharvest.runtime.variables.ListVariable} when no source text resolves.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Parent:</strong> Must appear under {@code &lt;regexp&gt;}; required by {@link RegexpPlugin#getConfigurationSchema()}</li>
 *   <li><strong>Evaluation:</strong> {@link RegexpPlugin} prefers {@code _textContent}, otherwise evaluates the child body</li>
 *   <li><strong>Fallback:</strong> Parent may use {@code pattern}/{@code source} configuration properties in tests when children are absent</li>
 *   <li><strong>Placeholder runtime:</strong> Source resolution is owned by the parent processor</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;regexp&gt;} - Parent matcher ({@link RegexpPlugin})</li>
 *   <li>{@code &lt;regexp-pattern&gt;} - Pattern ({@link RegexpPatternPlugin})</li>
 *   <li>{@code &lt;regexp-result&gt;} - Output template ({@link RegexpResultPlugin})</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see RegexpPlugin
 * @see RegexpPatternPlugin
 * @see RegexpResultPlugin
 */
@CorePlugin(
    elementName = "regexp-source",
    description = "Regexp source plugin that provides regexp source functionality",
    version = "2.1.0"
)
public class RegexpSourcePlugin extends AbstractPlugin {

    /**
     * Metadata for RegexpSourcePlugin.
     *
     * <p>Detail plugin - requires {@code regexp} as parent. Defines source text consumed by {@link RegexpPlugin}.</p>
     */
    public static class RegexpSourcePluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "regexp-source";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Regexp Source";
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
            return "Defines the text content to match against using regular expressions. Must be used within regexp element. Supports variable substitution (${var}) and complex text sources from processors, files, and HTTP responses.";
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
            CorePlugin annotation = RegexpSourcePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "regexp", "source", "regex", "text", "extraction"};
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
            return RegexpSourcePlugin.class.getName();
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
            return "regexp-source";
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
            return new RegexpSourcePluginConfigurationSchema();
        }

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
                new InputPort("source", "Text content to match against (from body content)", PortType.STRING, true)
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
            return "Defines the text content to match against using regular expressions. Supports variable substitution and complex text sources.";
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
                "Regexp Source Plugin",
                "Defines the text content to match against using regular expressions.",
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
     * Configuration schema for RegexpSourcePlugin.
     */
    public static class RegexpSourcePluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the regexp-source element";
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
        return new RegexpSourcePluginMetadata();
    }

    /**
     * Returns the configuration schema for optional {@code id} and source body content.
     *
     * @return schema from {@link RegexpSourcePluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new RegexpSourcePluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration before execution.
     *
     * @param configuration parsed regexp-source element configuration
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
     * Placeholder execution; {@link RegexpPlugin} reads source content from configuration.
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