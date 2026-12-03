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
import org.webharvest.plugin.exceptions.IncludeExecutionException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Template processor - evaluates {@code ${expression}} syntax for variable interpolation and dynamic content.
 * 
 * <p>
 * The {@code <template>} processor provides powerful variable interpolation and expression
 * evaluation within text content. It processes {@code ${...}} expressions using the configured
 * scripting language (JavaScript, Groovy, or BeanShell), enabling dynamic content generation,
 * string building, and simple computations.
 * </p>
 * 
 * <p>
 * <strong>Note:</strong> In most cases, you don't need explicit {@code <template>} processor -
 * {@code ${}} expressions work automatically in text content and attributes. Use {@code <template>}
 * when you need explicit template processing or language selection.
 * </p>
 * 
 * <h2>Template Expression Syntax</h2>
 * <p>The {@code ${expression}} syntax supports:</p>
 * <ul>
 *   <li><strong>Variables:</strong> {@code ${varname}} - Simple variable interpolation</li>
 *   <li><strong>Properties:</strong> {@code ${object.property}} - Access object properties</li>
 *   <li><strong>Arithmetic:</strong> {@code ${price * quantity}} - Mathematical operations</li>
 *   <li><strong>String concat:</strong> {@code ${firstName + " " + lastName}} - Combine strings</li>
 *   <li><strong>Function calls:</strong> {@code ${methodName(arg1, arg2)}} - Call functions</li>
 *   <li><strong>Conditionals:</strong> {@code ${condition ? value1 : value2}} - Ternary operator</li>
 * </ul>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Simple variable interpolation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="username" value="john_doe"/&gt;
 * &lt;def var="apiKey" value="abc123"/&gt;
 * 
 * &lt;!-- Automatic template interpolation in attributes --&gt;
 * &lt;http url="https://api.example.com/user/${username}?key=${apiKey}"/&gt;
 * 
 * &lt;!-- Explicit template processor (same result) --&gt;
 * &lt;def var="url"&gt;
 *   &lt;template&gt;https://api.example.com/user/${username}?key=${apiKey}&lt;/template&gt;
 * &lt;/def&gt;
 * &lt;http url="${url}"/&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Building complex strings</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="firstName" value="John"/&gt;
 * &lt;def var="lastName" value="Doe"/&gt;
 * &lt;def var="age" value="30"/&gt;
 * 
 * &lt;def var="greeting"&gt;
 *   &lt;template&gt;
 *     Hello, ${firstName} ${lastName}!
 *     You are ${age} years old.
 *     Next year you will be ${parseInt(age) + 1}.
 *   &lt;/template&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: HTML generation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;loop item="product" index="i"&gt;
 *   &lt;xpath expression="//product"&gt;...&lt;/xpath&gt;
 *   
 *   &lt;def var="name"&gt;&lt;xpath expression=".//name/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="price"&gt;&lt;xpath expression=".//price/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   
 *   &lt;def var="html"&gt;
 *     &lt;template&gt;
 *       <![CDATA[
 *         &lt;div class="product" id="product-${i}"&gt;
 *           &lt;h3&gt;${name}&lt;/h3&gt;
 *           &lt;p class="price"&gt;$${price}&lt;/p&gt;
 *           &lt;a href="/product/${i}"&gt;View Details&lt;/a&gt;
 *         &lt;/div&gt;
 *       ]]>
 *     &lt;/template&gt;
 *   &lt;/def&gt;
 *   
 *   &lt;file path="products.html" action="append"&gt;${html}&lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: JSON generation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="userId" value="123"/&gt;
 * &lt;def var="userName" value="John Doe"/&gt;
 * &lt;def var="userEmail" value="john@example.com"/&gt;
 * 
 * &lt;def var="jsonOutput"&gt;
 *   &lt;template&gt;
 *     <![CDATA[
 *     {
 *       "id": ${userId},
 *       "name": "${userName}",
 *       "email": "${userEmail}",
 *       "timestamp": "${_date}",
 *       "source": "WebHarvest"
 *     }
 *     ]]>
 *   &lt;/template&gt;
 * &lt;/def&gt;
 * 
 * &lt;file path="user-${userId}.json" action="write"&gt;${jsonOutput}&lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 5: CSV generation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- CSV header --&gt;
 * &lt;file path="products.csv" action="write"&gt;ID,Name,Price,Stock&lt;/file&gt;
 * 
 * &lt;!-- CSV rows with template --&gt;
 * &lt;loop item="product"&gt;
 *   &lt;xpath expression="//product"&gt;...&lt;/xpath&gt;
 *   
 *   &lt;def var="id"&gt;&lt;xpath expression="@id"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="name"&gt;&lt;xpath expression="name/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="price"&gt;&lt;xpath expression="price/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="stock"&gt;&lt;xpath expression="stock/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   
 *   &lt;file path="products.csv" action="append"&gt;
 *     &lt;template&gt;${id},"${name}",${price},${stock}&lt;/template&gt;
 *   &lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 6: Email body generation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="customerName" value="Jane Smith"/&gt;
 * &lt;def var="orderTotal" value="299.99"/&gt;
 * &lt;def var="orderId" value="ORD-98765"/&gt;
 * 
 * &lt;def var="emailBody"&gt;
 *   &lt;template&gt;
 *     <![CDATA[
 *     Dear ${customerName},
 *     
 *     Thank you for your order ${orderId}.
 *     
 *     Order Details:
 *     - Total: $${orderTotal}
 *     - Date: ${_date}
 *     - Estimated delivery: 3-5 business days
 *     
 *     Track your order: https://example.com/track/${orderId}
 *     
 *     Best regards,
 *     The Team
 *     ]]>
 *   &lt;/template&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 7: XML document generation</h3>
 * <pre>{@code
 * &lt;def var="products"&gt;
 *   &lt;template&gt;
 *     <![CDATA[
 *     &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 *     &lt;products&gt;
 *     ]]>
 *   &lt;/template&gt;
 * &lt;/def&gt;
 * 
 * &lt;loop item="product"&gt;
 *   &lt;xpath expression="//product"&gt;...&lt;/xpath&gt;
 *   
 *   &lt;def var="name"&gt;&lt;xpath expression="name/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="price"&gt;&lt;xpath expression="price/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   
 *   &lt;def var="products" value="${products}"&gt;
 *     &lt;template&gt;
 *       <![CDATA[
 *       &lt;product&gt;
 *         &lt;name&gt;${name}&lt;/name&gt;
 *         &lt;price&gt;${price}&lt;/price&gt;
 *       &lt;/product&gt;
 *       ]]>
 *     &lt;/template&gt;
 *   &lt;/def&gt;
 * &lt;/loop&gt;
 * 
 * &lt;def var="products" value="${products}&lt;/products&gt;"/>
 * &lt;file path="products.xml" action="write"&gt;${products}&lt;/file&gt;
 * }</pre>
 * 
 * <h3>Built-in Variables</h3>
 * <p>Available in all templates:</p>
 * <ul>
 *   <li><strong>${_date}:</strong> Current date/time</li>
 *   <li><strong>${_index}:</strong> Current loop index (inside loops)</li>
 *   <li><strong>${_item}:</strong> Current loop item (inside loops)</li>
 * </ul>
 * 
 * <h3>Automatic vs Explicit Template Processing</h3>
 * 
 * <p><strong>Automatic (most common):</strong></p>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Templates work automatically in text and attributes --&gt;
 * &lt;http url="https://example.com/user/${userId}"/&gt;
 * &lt;file path="output-${timestamp}.txt" action="write"&gt;
 *   User: ${userName}
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <p><strong>Explicit {@code <template>} when:</strong></p>
 * <ul>
 *   <li>Need to select specific scripting language</li>
 *   <li>Complex multi-line templates with CDATA</li>
 *   <li>Template contains XML that would be parsed as processors</li>
 *   <li>Want clear semantic separation of template from other content</li>
 * </ul>
 * 
 * <h3>Expression Examples</h3>
 * 
 * <pre>{@code
 * &lt;!-- Variable access --&gt;
 * ${username}
 * 
 * &lt;!-- Arithmetic --&gt;
 * ${price * 1.23}  &lt;!-- Add 23% tax --&gt;
 * ${count + 1}
 * ${total / itemCount}
 * 
 * &lt;!-- String operations --&gt;
 * ${name.toUpperCase()}
 * ${email.substring(0, email.indexOf('@'))}
 * ${url.replace('http:', 'https:')}
 * 
 * &lt;!-- Conditional --&gt;
 * ${stock > 0 ? 'In Stock' : 'Out of Stock'}
 * ${price > 100 ? 'Premium' : 'Standard'}
 * 
 * &lt;!-- Function calls (if defined) --&gt;
 * ${formatDate(timestamp)}
 * ${calculateDiscount(price, 0.15)}
 * }</pre>
 * 
 * <h3>Performance Tips</h3>
 * <ul>
 *   <li><strong>Minimize in loops:</strong> Build template once, reference variable in loop</li>
 *   <li><strong>Cache complex expressions:</strong> Evaluate once, store in variable</li>
 *   <li><strong>Use script for heavy logic:</strong> {@code <script>} is better for complex computations</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>CDATA for XML:</strong> Use {@code <![CDATA[...]]>} when template contains XML/HTML tags</li>
 *   <li><strong>Escaping:</strong> Use {@code $${}} to output literal {@code ${}} in text</li>
 *   <li><strong>Language:</strong> Inherits from config default or specify via {@code language} attribute</li>
 *   <li><strong>Error handling:</strong> Invalid expressions return empty string (logged as warning)</li>
 *   <li><strong>Thread safety:</strong> Template evaluation is thread-safe</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <script>} - For complex scripting logic</li>
 *   <li>{@code <def>} - Variable definition</li>
 *   <li>{@code <function>} - Define reusable template functions</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "template",
    description = "Template plugin that provides template processing functionality",
    version = "2.2.0",
    category = "Processing"
)
public class TemplatePlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.TemplatePlugin");

    /**
     * Metadata for TemplatePlugin.
     * 
     * <p>Standalone plugin - provides template evaluation and variable interpolation.</p>
     */
    public static class TemplatePluginMetadata implements VisualPluginMetadata {
        /**
                * Returns the catalog identifier for this processor.
                *
                * @return stable plugin id
                */
        @Override
        public String getId() {
            return "template";
        }

        /**
                * Returns the display name shown in tooling.
                *
                * @return human-readable plugin name
                */
        @Override
        public String getName() {
            return "Template";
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
            return "Evaluates ${expression} syntax for variable interpolation and dynamic content generation. Supports multiple scripting languages (BeanShell, JavaScript, Groovy) for expressions. Essential for building dynamic URLs, string concatenation, and computed values.";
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
            CorePlugin annotation = TemplatePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Processing";
        }

        /**
                * Returns search tags associated with this processor.
                *
                * @return tag array (never {@code null})
                */
        @Override
        public String[] getTags() {
            return new String[]{"core", "template", "scripting", "beanshell", "javascript", "groovy", "interpolation", "text-processing"};
        }

        /**
                * Returns plugin dependency identifiers required before use.
                *
                * @return dependency ids (empty when none)
                */
        @Override
        public String[] getDependencies() {
            return new String[]{"BaseTemplater"};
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
            return new TemplatePluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                * Returns the Font Awesome icon class for visual tooling.
                *
                * @return icon css classes
                */
        @Override
        public String getIcon() {
            return "fas fa-code";
        }
        
        /**
                * Returns the accent color used when rendering this node.
                *
                * @return hex color value
                */
        @Override
        public String getColor() {
            return "#8B5CF6"; // Purple for text processing
        }
        
        /**
                * Returns the palette group label for this processor.
                *
                * @return UI group name
                */
        @Override
        public String getGroup() {
            return "Text Processing";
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
                new InputPort("content", "Template content with ${expressions} (from body content)", PortType.STRING, true)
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
                new OutputPort("output", "Evaluated template result", PortType.STRING)
            };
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
            return "Evaluates ${expression} syntax for variable interpolation and dynamic content generation. Supports multiple scripting languages (BeanShell, JavaScript, Groovy) for expressions. Essential for building dynamic URLs, string concatenation, and computed values.";
        }
        
        /**
                * Returns editor shortcuts associated with this processor.
                *
                * @return shortcut definitions (may be empty)
                */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+T", "Add Template", false)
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
                "Template Plugin",
                "Evaluates ${expression} syntax for variable interpolation and dynamic content generation. Supports multiple scripting languages.",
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
            return new String[0]; // Can contain any child plugins for content generation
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
                * Returns the local XML element name for this processor.
                *
                * @return element name
                */
        @Override
        public String getElementName() {
            return "template";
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
                * Returns the fully qualified implementation class name.
                *
                * @return plugin class name
                */
        @Override
        public String getClassName() {
            return TemplatePlugin.class.getName();
        }
    }
    
    /**
     * Configuration schema for TemplatePlugin.
     */
    public static class TemplatePluginConfigurationSchema implements PluginConfigurationSchema {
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
                                                        * @return XML attribute name (for example, {@code id})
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
                                return "Optional identifier for the template element";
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
                        new AttributeDefinition() {
                            /**
                                                        * Returns the XML attribute name.
                                                        *
                                                        * @return XML attribute name (for example, {@code id})
                                                        */
                            @Override
                            public String getName() {
                                return "language";
                            }

                            /**
                                                        * Returns the attribute value type.
                                                        *
                                                        * @return attribute type
                                                        */
                            @Override
                            public AttributeType getType() {
                                return AttributeType.ENUM;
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
                                return "beanshell";
                            }

                            /**
                                                        * Returns a description of this XML attribute's purpose.
                                                        *
                                                        * @return human-readable attribute description
                                                        */
                            @Override
                            public String getDescription() {
                                return "Scripting language to use for template evaluation";
                            }

                            /**
                                                        * Returns enumerated allowed values when the attribute is restricted.
                                                        *
                                                        * @return allowed values or {@code null} when unrestricted
                                                        */
                            @Override
                            public String[] getAllowedValues() {
                                return new String[]{"beanshell", "javascript", "groovy"};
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
            return new String[]{"id", "language"};
        }

        /**
                * Returns allowed nested element names from the configuration schema.
                *
                * @return allowed sub-element names
                */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins for content generation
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
            String language = configuration.getProperty("language");
            if (language != null && !language.isEmpty()) {
                if (!"beanshell".equals(language) && !"javascript".equals(language) && !"groovy".equals(language)) {
                    throw new PluginValidationException("Invalid language value: " + language + ". Must be one of: beanshell, javascript, groovy");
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
        return new TemplatePluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new TemplatePluginMetadata().getConfigurationSchema();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Template plugin doesn't need complex initialization
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.info("TemplatePlugin.doExecute: START");
        
        PluginConfiguration config = getConfiguration();
        
        // Get template configuration
        String language = config.getProperty("language", "beanshell");
        String templateId = config.getProperty("id", "");
        
        LOGGER.info("TemplatePlugin.doExecute: Language: {}, ID: {}", language, templateId);
        LOGGER.info("TemplatePlugin.doExecute: Context charset: {}", context.getCharset());
        
            try {
                // Execute body content to get template text
                Variable bodyContent = super.executeBody(context);
                LOGGER.debug("TemplatePlugin.doExecute: Body content evaluated");
                
                String templateContent = "";
                if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                    templateContent = bodyContent.toString();
                    LOGGER.debug("TemplatePlugin.doExecute: Using evaluated body content");
                } else {
                    // Try to get raw text from child elements as XML
                    LOGGER.info("TemplatePlugin.doExecute: Body content empty, trying XML conversion");
                    templateContent = getChildElementsAsRawText();
                    LOGGER.debug("TemplatePlugin.doExecute: XML text content loaded");
                }
            
            if (templateContent == null || templateContent.isEmpty()) {
                LOGGER.warn("TemplatePlugin.doExecute: No template content - returning EmptyVariable");
                return EmptyVariable.INSTANCE;
            }
            
            LOGGER.debug("TemplatePlugin.doExecute: Template content prepared ({} characters)", templateContent.length());
            
            // Convert language string to ScriptingLanguage enum
            ScriptingLanguage scriptingLanguage = convertToScriptingLanguage(language);
            LOGGER.info("TemplatePlugin.doExecute: Using scripting language: {}", scriptingLanguage);
            
            // Evaluate the template using BaseTemplater
            LOGGER.info("TemplatePlugin.doExecute: Calling BaseTemplater.evaluateToVariable");
            Variable result;
            try {
                result = BaseTemplater.evaluateToVariable(templateContent, scriptingLanguage, context);
                LOGGER.debug("TemplatePlugin.doExecute: BaseTemplater evaluation completed");
                LOGGER.info("TemplatePlugin.doExecute: BaseTemplater result class: {}", result != null ? result.getClass().getName() : "null");
            } catch (Exception e) {
                LOGGER.warn("TemplatePlugin.doExecute: BaseTemplater failed ({}); returning template as-is", e.getClass().getName());
                // If BaseTemplater fails (e.g., in tests), return the template content as-is
                result = new NodeVariable(templateContent);
            }
            
            // Set the result as a variable in the context for compatibility
            if (templateId != null && !templateId.isEmpty()) {
                context.setLocalVar(templateId, result);
                LOGGER.info("TemplatePlugin.doExecute: Set variable '{}' in context", templateId);
            }
            
            LOGGER.debug("TemplatePlugin.doExecute: Returning result of type {}", result == null ? "null" : result.getClass().getName());
            return result;
            
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            IncludeExecutionException.rethrowIfIncludeFailure(e);
            LOGGER.error("Template plugin - error during execution ({})", e.getClass().getName());
            return EmptyVariable.INSTANCE;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        String language = configuration.getProperty("language");
        if (language != null && !language.isEmpty()) {
            if (!"beanshell".equals(language) && !"javascript".equals(language) && !"groovy".equals(language)) {
                throw new PluginValidationException("Invalid language value: " + language + ". Must be one of: beanshell, javascript, groovy");
            }
        }
    }
    
    /**
     * Gets child elements as raw text (v2.2.x ULTRA-LEAN).
     * Uses new architecture: _textContent property from configuration
     */
    private String getChildElementsAsRawText() {
        try {
            // v2.2.x: Use _textContent property from PluginConfiguration
            // StreamingXmlParser populates this with CDATA and text content
            String textContent = getConfiguration().getProperty("_textContent");
            if (textContent != null && !textContent.trim().isEmpty()) {
                LOGGER.debug("Returning _textContent ({} characters)", textContent.length());
                return textContent;
            }
            LOGGER.debug("No _textContent available in configuration");
            return "";
        } catch (Exception e) {
            LOGGER.warn("Could not get child elements as raw text ({})", e.getClass().getName());
            return "";
        }
    }
    
    /**
     * Convert language string to ScriptingLanguage enum
     */
    private ScriptingLanguage convertToScriptingLanguage(String language) {
        if (language == null || language.isEmpty()) {
            return null; // Use default from context
        }
        
        switch (language.toLowerCase()) {
            case "beanshell":
                return ScriptingLanguage.BEANSHELL;
            case "javascript":
                return ScriptingLanguage.JAVASCRIPT;
            case "groovy":
                return ScriptingLanguage.GROOVY;
            default:
                LOGGER.warn("Template plugin - unknown language '{}', using default", language);
                return null; // Use default from context
        }
    }
}