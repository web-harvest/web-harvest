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

import org.json.JSONException;
import org.json.JSONObject;
import org.json.XML;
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
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * XML to JSON converter - converts XML data to JSON format for APIs and JavaScript.
 * 
 * <p>
 * The {@code <xml-to-json>} processor converts XML data into JSON format. This is useful
 * when you need to send scraped data to REST APIs, JavaScript applications, or any system
 * that expects JSON input. It's the reverse operation of {@code <json-to-xml>}.
 * </p>
 * 
 * <h2>Common Use Cases</h2>
 * <ul>
 *   <li><strong>API integration:</strong> Send scraped data to REST APIs expecting JSON</li>
 *   <li><strong>JavaScript processing:</strong> Export data for client-side JavaScript</li>
 *   <li><strong>Data export:</strong> Save results in JSON format for other tools</li>
 *   <li><strong>Format transformation:</strong> HTML → XML → JSON pipeline</li>
 * </ul>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Convert extracted data to JSON</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Extract product data as XML --&gt;
 * &lt;def var="productXml"&gt;
 *   &lt;xpath expression="//div[@class='product']"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com/products"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Convert to JSON --&gt;
 * &lt;def var="productJson"&gt;
 *   &lt;xml-to-json&gt;${productXml}&lt;/xml-to-json&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Save as JSON file --&gt;
 * &lt;file path="products.json" action="write"&gt;
 *   ${productJson}
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: POST JSON to API</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Build XML structure --&gt;
 * &lt;def var="userData"&gt;
 *   &lt;template&gt;
 *     &lt;![CDATA[
 *     &lt;user&gt;
 *       &lt;name&gt;John Doe&lt;/name&gt;
 *       &lt;email&gt;john@example.com&lt;/email&gt;
 *       &lt;age&gt;30&lt;/age&gt;
 *     &lt;/user&gt;
 *     ]]&gt;
 *   &lt;/template&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Convert to JSON --&gt;
 * &lt;def var="userJson"&gt;
 *   &lt;xml-to-json&gt;${userData}&lt;/xml-to-json&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- POST to API --&gt;
 * &lt;http url="https://api.example.com/users" method="POST"&gt;
 *   &lt;http-header name="Content-Type"&gt;application/json&lt;/http-header&gt;
 *   &lt;template&gt;${userJson}&lt;/template&gt;
 * &lt;/http&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Scrape HTML → Export JSON</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Scrape product list --&gt;
 * &lt;def var="products"&gt;
 *   &lt;xpath expression="//div[@class='product']"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com/products"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Build XML structure --&gt;
 * &lt;def var="productsXml"&gt;
 *   &lt;template&gt;
 *     &lt;![CDATA[&lt;products&gt;]]&gt;
 *   &lt;/template&gt;
 * &lt;/def&gt;
 * 
 * &lt;loop item="product"&gt;
 *   ${products}
 *   
 *   &lt;def var="name"&gt;&lt;xpath expression=".//h3/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="price"&gt;&lt;xpath expression=".//span[@class='price']/text()"&gt;${product}&lt;/xpath&gt;&lt;/def&gt;
 *   
 *   &lt;def var="productsXml" value="${productsXml}"&gt;
 *     &lt;template&gt;
 *       &lt;![CDATA[
 *       &lt;product&gt;
 *         &lt;name&gt;${name}&lt;/name&gt;
 *         &lt;price&gt;${price}&lt;/price&gt;
 *       &lt;/product&gt;
 *       ]]&gt;
 *     &lt;/template&gt;
 *   &lt;/def&gt;
 * &lt;/loop&gt;
 * 
 * &lt;def var="productsXml" value="${productsXml}&lt;/products&gt;"/&gt;
 * 
 * &lt;!-- Convert entire structure to JSON --&gt;
 * &lt;def var="productsJson"&gt;
 *   &lt;xml-to-json&gt;${productsXml}&lt;/xml-to-json&gt;
 * &lt;/def&gt;
 * 
 * &lt;file path="products.json" action="write"&gt;
 *   ${productsJson}
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Type Conversion</h3>
 * <p>
 * The converter attempts to preserve data types:
 * </p>
 * <ul>
 *   <li><strong>Numbers:</strong> {@code &lt;count&gt;42&lt;/count&gt;} maps to numeric {@code 42}, not the string {@code "42"}</li>
 *   <li><strong>Booleans:</strong> {@code &lt;active&gt;true&lt;/active&gt;} maps to boolean {@code true}</li>
 *   <li><strong>Nulls:</strong> {@code &lt;value/&gt;} maps to {@code null}</li>
 *   <li><strong>Strings:</strong> All other content → string</li>
 * </ul>
 * 
 * <h3>Repeated Elements → Arrays</h3>
 * <p>
 * Multiple XML elements with the same name become JSON arrays:
 * </p>
 * <pre>
 * XML:  &lt;item&gt;A&lt;/item&gt;&lt;item&gt;B&lt;/item&gt;&lt;item&gt;C&lt;/item&gt;
 * JSON: {"item": ["A", "B", "C"]}
 * </pre>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Root element:</strong> XML root element name becomes top-level JSON key</li>
 *   <li><strong>Attributes:</strong> XML attributes are converted to JSON properties with @ prefix</li>
 *   <li><strong>Mixed content:</strong> XML with both text and elements may produce unexpected results</li>
 *   <li><strong>Namespaces:</strong> XML namespaces are stripped (only local names used)</li>
 *   <li><strong>CDATA:</strong> CDATA sections are treated as regular text content</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <json-to-xml>} - Convert JSON to XML (reverse operation)</li>
 *   <li>{@code <http>} - Send JSON to REST APIs</li>
 *   <li>{@code <file>} - Save JSON to files</li>
 *   <li>{@code <xpath>} - Build XML before conversion</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 */
@CorePlugin(
    elementName = "xml-to-json",
    description = "Converts XML to JSON",
    version = "2.2.0",
    category = "Extraction"
)
public class XmlToJsonPlugin extends AbstractPlugin {

    /**
     * Metadata for XmlToJsonPlugin.
     * 
     * <p>Standalone plugin - converts XML data to JSON format for APIs and JavaScript.</p>
     */
    public static class XmlToJsonPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "xml-to-json";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "XML to JSON";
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
            return "Converts XML data into JSON format. Useful when sending scraped data to REST APIs, JavaScript applications, or any system expecting JSON input. It's the reverse operation of json-to-xml. Preserves data types (numbers, booleans, nulls) and converts repeated XML elements to JSON arrays.";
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
            CorePlugin annotation = XmlToJsonPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "xml", "json", "converter", "transformation", "api"};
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
            return XmlToJsonPlugin.class.getName();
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
            return "xml-to-json";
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
            return new XmlToJsonPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-exchange-alt";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#60A5FA"; // Light blue for XML/JSON
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "XML & JSON";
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
                new InputPort("xml", "XML content to convert (from body content)", PortType.XML, false)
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
                new OutputPort("output", "JSON representation of XML data", PortType.STRING)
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
            return "Converts XML data into JSON format. Useful when sending scraped data to REST APIs, JavaScript applications, or any system expecting JSON input.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+X", "Add XML to JSON", false)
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
                "XML to JSON Plugin",
                "Converts XML data into JSON format. Useful when sending scraped data to REST APIs, JavaScript applications, or any system expecting JSON input.",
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
         * This implementation returns an empty array; nested body processors are
         * governed by {@link PluginConfigurationSchema#getAllowedSubElements()}.
         *
         * @return allowed child plugin ids (empty array here)
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // Can contain any child plugins
        }
    }
    
    /**
     * Configuration schema for XmlToJsonPlugin.
     */
    public static class XmlToJsonPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[0]; // No attributes
        }
        
        /**
         * Looks up a single attribute definition by name.
         *
         * @param name attribute name
         * @return matching definition, or {@code null} when unknown
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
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
            return new String[0]; // Can contain any child plugins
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
            // No validation needed - no attributes required
        }
    }

        /**
         * Returns visual and catalog metadata for this processor.
         *
         * @return plugin metadata instance
         */
    @Override
    public PluginMetadata getMetadata() {
        return new XmlToJsonPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor.
     *
     * @return schema from plugin metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new XmlToJsonPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; no plugin-specific initialization state is required.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    /**
     * Validates configuration using the schema and plugin rules.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        // No validation needed - no attributes required
    }

    /**
     * Converts XML from the body into a JSON string using {@link org.json.XML#toJSONObject(String)}.
     *
     * @param context active execution scope
     * @return {@link NodeVariable} holding JSON text
     * @throws InterruptedException when a nested processor is interrupted
     * @throws PluginException when XML cannot be converted to JSON
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        try {
            Variable body = super.executeBody(context);
            JSONObject jsonObject = XML.toJSONObject(body.toString());
            return new NodeVariable(jsonObject.toString());
        } catch (JSONException e) {
            throw new PluginException("Error converting XML to JSON: " + e.getMessage(), e);
        }
    }
}
