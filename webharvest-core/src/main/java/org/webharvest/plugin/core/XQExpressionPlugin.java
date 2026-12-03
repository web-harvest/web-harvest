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
 * XQuery expression definition - used within {@code &lt;xquery&gt;} to specify query.
 * 
 * <p>
 * The {@code &lt;xq-expression&gt;} processor defines the XQuery expression for complex XML processing.
 * Must be used as a child element of {@code &lt;xquery&gt;}. Supports XQuery 1.0 syntax with Saxon engine.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Basic XQuery with parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       for $p in //product
 *       where $p/price &gt; $minPrice
 *       return $p/name
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 *   &lt;xq-param name="minPrice" type="double"&gt;100&lt;/xq-param&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Complex data transformation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       &lt;products&gt;
 *         {
 *           for $p in //product
 *           let $discount := if ($p/category = "electronics") then 0.1 else 0.05
 *           return
 *             &lt;product&gt;
 *               &lt;name&gt;{$p/name/text()}&lt;/name&gt;
 *               &lt;originalPrice&gt;{$p/price/text()}&lt;/originalPrice&gt;
 *               &lt;discountedPrice&gt;{$p/price * (1 - $discount)}&lt;/discountedPrice&gt;
 *               &lt;category&gt;{$p/category/text()}&lt;/category&gt;
 *             &lt;/product&gt;
 *         }
 *       &lt;/products&gt;
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Aggregation and grouping</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xquery&gt;
 *   &lt;xq-expression&gt;
 *     &lt;![CDATA[
 *       &lt;summary&gt;
 *         {
 *           for $category in distinct-values(//product/category)
 *           let $products := //product[category = $category]
 *           return
 *             &lt;category name="{$category}"&gt;
 *               &lt;count&gt;{count($products)}&lt;/count&gt;
 *               &lt;avgPrice&gt;{avg($products/price)}&lt;/avgPrice&gt;
 *               &lt;maxPrice&gt;{max($products/price)}&lt;/maxPrice&gt;
 *             &lt;/category&gt;
 *         }
 *       &lt;/summary&gt;
 *     ]]&gt;
 *   &lt;/xq-expression&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: External variable binding</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="searchTerm"&gt;laptop&lt;/def&gt;
 * &lt;def var="maxPrice"&gt;2000&lt;/def&gt;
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
 *   &lt;xq-param name="search" type="string"&gt;${searchTerm}&lt;/xq-param&gt;
 *   &lt;xq-param name="maxPrice" type="double"&gt;${maxPrice}&lt;/xq-param&gt;
 * &lt;/xquery&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Content (body)</strong>: The XQuery expression</li>
 * </ul>
 * 
 * <h3>XQuery Features</h3>
 * <ul>
 *   <li><strong>FLWOR Expressions:</strong> for, let, where, order by, return</li>
 *   <li><strong>Functions:</strong> Built-in XQuery functions (count, sum, avg, etc.)</li>
 *   <li><strong>Conditionals:</strong> if-then-else expressions</li>
 *   <li><strong>String Functions:</strong> contains, substring, concat, etc.</li>
 *   <li><strong>Mathematical:</strong> Basic arithmetic and math functions</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Parent Element</strong>: Must be used as child of {@code &lt;xquery&gt;} element</li>
 *   <li><strong>XQuery Syntax</strong>: Uses XQuery 1.0 syntax with Saxon engine</li>
 *   <li><strong>CDATA Usage</strong>: Use CDATA for queries with special XML characters (&lt;, &gt;, &amp;)</li>
 *   <li><strong>Parameter Binding</strong>: Use {@code &lt;xq-param&gt;} to bind external variables</li>
 *   <li><strong>Namespace Support</strong>: Supports XML namespaces in queries</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;xquery&gt;} - Main XQuery processor (parent element)</li>
 *   <li>{@code &lt;xq-param&gt;} - XQuery parameter binding</li>
 *   <li>{@code &lt;xpath&gt;} - XPath expressions for simpler queries</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 * @see XQueryPlugin
 * @see XQParamPlugin
 */
@CorePlugin(
    elementName = "xq-expression",
    description = "XQExpression plugin that provides XQuery expression evaluation functionality",
    version = "2.1.0"
)
public class XQExpressionPlugin extends AbstractPlugin {

    /**
     * Metadata for XQExpressionPlugin.
     * 
     * <p>Detail plugin - requires xquery as parent. Defines the XQuery expression for complex XML processing. Supports XQuery 1.0 syntax with Saxon engine, FLWOR expressions, and external variable binding.</p>
     */
    public static class XQExpressionPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() { return "xq-expression"; }
        /**
         * Returns the attribute name.
         *
         * @return attribute local name
         */
        @Override
        public String getName() { return "XQuery Expression"; }
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() { return "2.3.0"; }
        /**
         * Returns a summary of what this processor does at runtime.
         *
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Defines the XQuery expression for complex XML processing. Must be used within xquery element. Supports XQuery 1.0 syntax with Saxon engine, FLWOR expressions (For-Let-Where-Order-Return), XML transformation, aggregation, grouping, and external variable binding. Use CDATA for queries with special XML characters.";
        }
        /**
         * Returns the documented author of this processor.
         *
         * @return author name
         */
        @Override
        public String getAuthor() { return "Web-Harvest Team"; }
        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = XQExpressionPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }
        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "xq-expression", "xquery", "xml", "expression", "evaluation", "query", "flwor", "extraction"};
        }
        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() { return new String[]{"Saxon"}; }
        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() { return XQExpressionPlugin.class.getName(); }
        /**
         * Reports whether this processor belongs to the core schema.
         *
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() { return true; }
        /**
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() { return "xq-expression"; }
        /**
         * Returns the XML namespace URI for this core element.
         *
         * @return core schema namespace
         */
        @Override
        public String getNamespace() { return "http://org.webharvest/schema/2.1/core"; }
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
            return new XQExpressionPluginConfigurationSchema();
        }
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() { return "fas fa-code"; }
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() { return "#10B981"; }
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() { return "Extraction"; }
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() { return 240; }
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() { return 160; }
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("expression", "XQuery expression (from body content)", PortType.STRING, true)
            };
        }
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() { return new OutputPort[0]; }
        /**
         * Returns the primary port type for this processor node.
         *
         * @return port type constant
         */
        @Override
        public PortType getPortType() { return PortType.STRING; }
        /**
         * Returns hover text for design surfaces.
         *
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Defines the XQuery expression for complex XML processing. Supports FLWOR expressions, XML transformation, and aggregation.";
        }
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() { return new KeyboardShortcut[0]; }
        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "XQuery Expression Plugin",
                "Defines the XQuery expression for complex XML processing. Supports FLWOR expressions and XML transformation.",
                new String[]{"Tab", "Enter"}
            );
        }
        /**
         * Returns external service links for integration metadata.
         *
         * @return linked service entries (empty when none)
         */
        @Override
        public LinkedServiceMetadata[] getLinkedServices() { return new LinkedServiceMetadata[0]; }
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
        public String[] getAllowedChildPlugins() { return new String[0]; }
    }
    
    /**
     * Configuration schema for XQExpressionPlugin.
     */
    public static class XQExpressionPluginConfigurationSchema implements PluginConfigurationSchema {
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
                    public String getName() { return "id"; }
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
                    public boolean isRequired() { return false; }
                    /**
                     * Returns the default attribute value when omitted.
                     *
                     * @return default value or {@code null} when none
                     */
                    @Override
                    public String getDefaultValue() { return null; }
                    /**
                     * Returns human-readable documentation for this attribute.
                     *
                     * @return attribute description
                     */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the xq-expression element";
                    }
                    /**
                     * Returns enumerated allowed values when the attribute is restricted.
                     *
                     * @return allowed values or {@code null} when unrestricted
                     */
                    @Override
                    public String[] getAllowedValues() { return null; }
                    /**
                     * Returns the minimum numeric constraint, if applicable.
                     *
                     * @return min value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMinValue() { return null; }
                    /**
                     * Returns the maximum numeric constraint, if applicable.
                     *
                     * @return max value or {@code null} when not constrained
                     */
                    @Override
                    public Number getMaxValue() { return null; }
                    /**
                     * Returns a validation pattern for string attributes, if any.
                     *
                     * @return pattern or {@code null} when not used
                     */
                    @Override
                    public String getPattern() { return null; }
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
                if (attr.getName().equals(name)) return attr;
            }
            return null;
        }
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() { return "2.3.0"; }
        /**
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() { return true; }
        /**
         * Returns required nested element names, if any.
         *
         * @return required sub-element names (may be empty)
         */
        @Override
        public String[] getRequiredSubElements() { return new String[0]; }
        /**
         * Returns allowed nested element names from the configuration schema.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() { return new String[0]; }
        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() { return new String[]{"id"}; }
        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() { return new String[0]; }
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
        return new XQExpressionPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return schema from metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new XQExpressionPluginMetadata().getConfigurationSchema();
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
        LOGGER.debug("XQExpressionPlugin.doExecute: START");
        
        try {
            // Execute body content to get the XQuery expression text
            Variable bodyContent = executeBody(context);
            LOGGER.debug("XQExpressionPlugin.doExecute: bodyContent=" + bodyContent);
            
            if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                LOGGER.debug("XQExpressionPlugin.doExecute: Returning body content: " + bodyContent.toString());
                return bodyContent;
            }
            
            LOGGER.debug("XQExpressionPlugin.doExecute: No body content, returning EmptyVariable");
            return EmptyVariable.INSTANCE;
            
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.debug("XQExpressionPlugin.doExecute: ERROR: " + e.getMessage());
            return EmptyVariable.INSTANCE;
        }
    }
}

















