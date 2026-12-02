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
 * XQuery parameter definition - used within {@code &lt;xquery&gt;} to pass parameters.
 * 
 * <p>
 * The {@code &lt;xq-param&gt;} processor defines parameters for XQuery expressions, enabling
 * dynamic data binding and type-safe parameter passing. Must be used as a child element of {@code &lt;xquery&gt;}.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Basic parameter binding</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       declare variable $minPrice as xs:double external;
 *       //product[price &gt; $minPrice]
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 *   &lt;xq-param name="minPrice" type="xs:double"&gt;100.0&lt;/xq-param&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Multiple parameters with different types</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       declare variable $category as xs:string external;
 *       declare variable $maxPrice as xs:double external;
 *       declare variable $includeOutOfStock as xs:boolean external;
 *       
 *       for $p in //product
 *       where $p/category = $category
 *         and $p/price &lt;= $maxPrice
 *         and ($includeOutOfStock or $p/stock &gt; 0)
 *       return $p
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 *   &lt;xq-param name="category" type="xs:string"&gt;electronics&lt;/xq-param&gt;
 *   &lt;xq-param name="maxPrice" type="xs:double"&gt;500.0&lt;/xq-param&gt;
 *   &lt;xq-param name="includeOutOfStock" type="xs:boolean"&gt;false&lt;/xq-param&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Dynamic parameters from variables</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="searchTerm"&gt;laptop&lt;/def&gt;
 * &lt;def var="priceRange"&gt;1500&lt;/def&gt;
 * 
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       declare variable $search as xs:string external;
 *       declare variable $maxPrice as xs:double external;
 *       
 *       &lt;results&gt;
 *         {
 *           for $p in //product
 *           where contains(lower-case($p/name), lower-case($search))
 *             and $p/price &lt;= $maxPrice
 *           order by $p/price ascending
 *           return $p
 *         }
 *       &lt;/results&gt;
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 *   &lt;xq-param name="search" type="xs:string"&gt;${searchTerm}&lt;/xq-param&gt;
 *   &lt;xq-param name="maxPrice" type="xs:double"&gt;${priceRange}&lt;/xq-param&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: XML node parameters (Bug #61 fix)</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="userProfile"&gt;
 *   &lt;html-to-xml&gt;
 *     &lt;http url="https://api.example.com/user/123"/&gt;
 *   &lt;/html-to-xml&gt;
 * &lt;/def&gt;
 * 
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       declare variable $profile as node() external;
 *       
 *       &lt;userSummary&gt;
 *         &lt;name&gt;{$profile//name/text()}&lt;/name&gt;
 *         &lt;email&gt;{$profile//email/text()}&lt;/email&gt;
 *         &lt;preferences&gt;
 *           {
 *             for $pref in $profile//preference
 *             return &lt;pref&gt;{$pref/@name}&lt;/pref&gt;
 *           }
 *         &lt;/preferences&gt;
 *       &lt;/userSummary&gt;
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 *   &lt;xq-param name="profile" type="node()"&gt;
 *     &lt;get var="userProfile"/&gt;
 *   &lt;/xq-param&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>name</strong> (required): The parameter name (matches XQuery variable)</li>
 *   <li><strong>type</strong> (optional): XQuery data type (xs:string, xs:integer, xs:double, xs:boolean, node())</li>
 *   <li><strong>Content (body)</strong>: The parameter value</li>
 * </ul>
 * 
 * <h3>Supported Types</h3>
 * <ul>
 *   <li><strong>xs:string</strong> - Text values</li>
 *   <li><strong>xs:integer</strong> - Whole numbers</li>
 *   <li><strong>xs:double</strong> - Decimal numbers</li>
 *   <li><strong>xs:boolean</strong> - true/false values</li>
 *   <li><strong>node()</strong> - XML/HTML content (often via {@code &lt;get&gt;} child body)</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Parent Element</strong>: Must be used as child of {@code &lt;xquery&gt;} element</li>
 *   <li><strong>Variable Declaration</strong>: XQuery must declare external variables</li>
 *   <li><strong>Type Safety</strong>: Use type attribute for proper data type conversion</li>
 *   <li><strong>Multiple Parameters</strong>: Can define multiple parameters for single query</li>
 *   <li><strong>Dynamic Values</strong>: Supports ${var} syntax for dynamic parameter values</li>
 * </ul>
 * 
 * <h3>Bug Fix (r825 - Oct 2025)</h3>
 * <p>
 * <strong>Critical Fix:</strong> XQParamPlugin.doExecute() now properly executes child elements
 * like {@code &lt;get&gt;} instead of returning EmptyVariable. This enables node() type parameters
 * to receive actual XML data from context variables.
 * </p>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;xquery&gt;} - Main XQuery processor (parent element)</li>
 *   <li>{@code &lt;xq-expression&gt;} - XQuery expression definition</li>
 *   <li>{@code &lt;get-var&gt;} - Retrieve variable value for node() parameters</li>
 *   <li>{@code &lt;def&gt;} - Variable definition for dynamic values</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 * @see XQueryPlugin
 * @see XQExpressionPlugin
 */
@CorePlugin(
    elementName = "xq-param",
    description = "XQParam plugin that provides XQuery parameter functionality",
    version = "2.1.0"
)
public class XQParamPlugin extends AbstractPlugin {

    /**
     * Metadata for XQParamPlugin.
     * 
     * <p>Detail plugin - requires xquery as parent. Defines parameters for XQuery expressions, enabling dynamic data binding and type-safe parameter passing.</p>
     */
    public static class XQParamPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "xq-param";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "XQuery Parameter";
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
            return "XQuery parameter definition used within XQuery expressions to pass parameters. Enables dynamic data binding and type-safe parameter passing. Supports multiple types: xs:string, xs:integer, xs:double, xs:boolean, and node() for XML content. Parameters can be defined with sequences (integer*, double*, etc.) and support dynamic values using ${var} syntax.";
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
            CorePlugin annotation = XQParamPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "xq-param", "xquery", "parameter", "external", "binding"};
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
            return XQParamPlugin.class.getName();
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
            return "xq-param";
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
         * @return schema from metadata
         */
        @Override
        /**
         * Returns the configuration schema for this processor element.
         *
         * @return schema from metadata
         */
        public PluginConfigurationSchema getConfigurationSchema() {
            return new XQParamPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-tag";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#10B981"; // Green for extraction/query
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
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("value", "Parameter value (from body content)", PortType.MIXED, true)
            };
        }
        
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0]; // No output - parameter is bound to XQuery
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
            return "XQuery parameter definition. Defines parameters for XQuery expressions, enabling dynamic data binding and type-safe parameter passing.";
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
                "XQuery Parameter Plugin",
                "Defines parameters for XQuery expressions. Enables dynamic data binding and type-safe parameter passing.",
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
            return new ParentChildRelationship("xquery", true, "XQuery");
        }
        
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         *
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // Can contain any child plugins for parameter value generation
        }
    }
    
    /**
     * Configuration schema for XQParamPlugin.
     */
    public static class XQParamPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the xq-param element";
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
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() {
                        return "name";
                    }

                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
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
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Name of the XQuery parameter (matches XQuery variable name)";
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
                     * Returns the attribute name.
                     *
                     * @return attribute local name
                     */
                    @Override
                    public String getName() {
                        return "type";
                    }

                    /**
                     * Returns the attribute value type.
                     *
                     * @return attribute type
                     */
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
                        return "node()";
                    }

                    /**
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "XQuery data type: xs:string, xs:integer, xs:double, xs:boolean, node(), or sequences (integer*, double*, etc.)";
                    }

                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() {
                        return new String[]{"node()", "node()*", "integer", "integer*", "long", "long*", 
                                          "float", "float*", "double", "double*", "boolean", "boolean*", 
                                          "string", "string*"};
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
            return new String[0]; // Can contain any child plugins for parameter value generation
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id", "type"};
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{"name"};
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
            
            String name = configuration.getProperty("name");
            if (name == null || name.trim().isEmpty()) {
                throw new PluginValidationException("Name attribute is required");
            }
            
            String type = configuration.getProperty("type");
            if (type != null && !type.trim().isEmpty()) {
                String[] allowedTypes = {"node()", "node()*", "integer", "integer*", "long", "long*", 
                                       "float", "float*", "double", "double*", "boolean", "boolean*", 
                                       "string", "string*"};
                boolean validType = false;
                for (String allowedType : allowedTypes) {
                    if (allowedType.equals(type)) {
                        validType = true;
                        break;
                    }
                }
                if (!validType) {
                    throw new PluginValidationException("Invalid type: " + type);
                }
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
        return new XQParamPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return schema from metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new XQParamPluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration and prepares the processor for execution.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Ensures configuration satisfies the schema contract.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String name = configuration.getProperty("name");
        if (name == null || name.trim().isEmpty()) {
            throw new PluginValidationException("Name attribute is required");
        }
        
        String type = configuration.getProperty("type");
        if (type != null && !type.trim().isEmpty()) {
            String[] allowedTypes = {"node()", "node()*", "integer", "integer*", "long", "long*", 
                                   "float", "float*", "double", "double*", "boolean", "boolean*", 
                                   "string", "string*"};
            boolean validType = false;
            for (String allowedType : allowedTypes) {
                if (allowedType.equals(type)) {
                    validType = true;
                    break;
                }
            }
            if (!validType) {
                throw new PluginValidationException("Invalid type: " + type);
            }
        }
    }

    /**
     * Executes this processor against the current scope.
     *
     * @param context execution scope
     * @return processor result variable
     * @throws InterruptedException when execution is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Execute child elements (like <get-var>) to get parameter value
        // This is used by XQueryPlugin when binding node() parameters
        return super.executeBody(context);
    }
}

















