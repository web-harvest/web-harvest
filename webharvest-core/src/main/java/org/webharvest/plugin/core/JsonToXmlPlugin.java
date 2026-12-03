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

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.webharvest.exception.PluginException;
import org.webharvest.utils.JsonXmlConverter;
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
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * JSON to XML converter - converts JSON API responses to XML for XPath processing.
 * 
 * <p>
 * The {@code <json-to-xml>} processor converts JSON data (from REST APIs, files, etc.)
 * into an XML text representation for XPath and XQuery processing. Object keys are normalized
 * in the converter, but a custom root tag and keys beginning with digits are not fully validated;
 * callers should use XML-compatible names.
 * </p>
 * 
 * <h2>Why Convert JSON to XML?</h2>
 * <ul>
 *   <li><strong>Unified querying:</strong> Use XPath for both HTML pages and JSON APIs</li>
 *   <li><strong>Complex extraction:</strong> XPath is more powerful than simple JSON path for nested data</li>
 *   <li><strong>Data transformation:</strong> XSLT and XQuery work on XML, not JSON</li>
 *   <li><strong>Consistent pipeline:</strong> Same processors ({@code <xpath>}) for all data sources</li>
 * </ul>
 * 
 * <h3>Bug #61 Fix (v2.2.0): "content" Key Preservation</h3>
 * <p>
 * <strong>Issue:</strong> The org.json.XML library treated the JSON key {@code "content"}
 * specially, stripping it from XML output and using its value as element text content.
 * This broke data extraction for APIs using {@code "content"} as a regular field name.
 * </p>
 * <p>
 * <strong>Before Fix:</strong><br>
 * Input JSON: {@code {"article": {"content": "hello world"}}}<br>
 * Output XML: {@code &lt;article&gt;hello world&lt;/article&gt;} (content key lost!)
 * </p>
 * <p>
 * <strong>After Fix (v2.2.0):</strong><br>
 * Input JSON: {@code {"article": {"content": "hello world"}}}<br>
 * Output XML: {@code &lt;article&gt;&lt;content&gt;hello world&lt;/content&gt;&lt;/article&gt;} (preserved!)
 * </p>
 * <p>
 * Fix implemented via custom {@link JsonXmlConverter} which treats all JSON keys
 * equally without special cases.
 * </p>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Parse JSON API response</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="userName"&gt;
 *   &lt;xpath expression="//user/name/text()"&gt;
 *     &lt;json-to-xml&gt;
 *       &lt;http url="https://api.example.com/user/123"&gt;
 *         &lt;http-header name="Accept"&gt;application/json&lt;/http-header&gt;
 *       &lt;/http&gt;
 *     &lt;/json-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Extract from nested JSON</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- JSON: {"data": {"users": [{"id": 1, "name": "John"}, {"id": 2, "name": "Jane"}]}} --&gt;
 * &lt;def var="userNames"&gt;
 *   &lt;xpath expression="//users/item/name/text()"&gt;
 *     &lt;json-to-xml&gt;
 *       &lt;http url="https://api.example.com/users"/&gt;
 *     &lt;/json-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Result: List of names --&gt;
 * &lt;loop item="name"&gt;
 *   ${userNames}
 *   
 *   &lt;file path="names.txt" action="append"&gt;${name}&amp;#10;&lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: JSON array processing</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- JSON: [{"id": 1, "title": "Post 1"}, {"id": 2, "title": "Post 2"}] --&gt;
 * &lt;loop item="post"&gt;
 *   &lt;xpath expression="//item"&gt;
 *     &lt;json-to-xml&gt;
 *       &lt;http url="https://api.example.com/posts"/&gt;
 *     &lt;/json-to-xml&gt;
 *   &lt;/xpath&gt;
 *   
 *   &lt;def var="postId"&gt;&lt;xpath expression="id/text()"&gt;${post}&lt;/xpath&gt;&lt;/def&gt;
 *   &lt;def var="postTitle"&gt;&lt;xpath expression="title/text()"&gt;${post}&lt;/xpath&gt;&lt;/def&gt;
 *   
 *   &lt;file path="posts/post-${postId}.txt" action="write"&gt;
 *     ${postTitle}
 *   &lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: Complex nested data extraction</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="addresses"&gt;
 *   &lt;xpath expression="//users/item[address/city/text()='London']/address/street/text()"&gt;
 *     &lt;json-to-xml&gt;
 *       &lt;http url="https://api.example.com/users"/&gt;
 *     &lt;/json-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 5: Custom root tag name</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;json-to-xml tag="root"&gt;
 *   &lt;http url="https://api.example.com/data"/&gt;
 * &lt;/json-to-xml&gt;
 * &lt;!-- Output: &lt;root&gt;... instead of default &lt;data&gt;... --&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>JSON to XML Mapping</h3>
  * 
 * <h3>Array Handling</h3>
 * <p>
 * Nested JSON arrays are converted to repeated {@code <item>} elements. A top-level JSON array
 * is converted to repeated elements named by the {@code tag} attribute (default {@code data}), without
 * an additional wrapper:
 * </p>
 * <pre>
 * JSON: [{"id": 1}, {"id": 2}]
 * XML:  &lt;item&gt;&lt;id&gt;1&lt;/id&gt;&lt;/item&gt;
 *       &lt;item&gt;&lt;id&gt;2&lt;/id&gt;&lt;/item&gt;
 * </pre>
 * <p>
 * Use XPath {@code //item} to iterate over array elements.
 * </p>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Object root:</strong> A JSON object is wrapped using the {@code tag} attribute (default {@code data})</li>
 *   <li><strong>Top-level arrays:</strong> Each array item uses the {@code tag} attribute as its element name; nested arrays use {@code <item>}</li>
 *   <li><strong>Key preservation:</strong> All JSON keys are preserved (Bug #61 fixed)</li>
 *   <li><strong>Primitive types:</strong> Numbers and booleans are serialized as text; no explicit JSON type annotations are added to XML</li>
 *   <li><strong>Nulls:</strong> JSON null values become empty elements, so null and empty-string values are not distinguished by the XML representation</li>
 *   <li><strong>Custom root tag:</strong> The configured {@code tag} is inserted as supplied and should be a valid XML element name</li>
 *   <li><strong>Element names:</strong> Characters outside ASCII letters, digits, underscore, and hyphen in JSON keys are replaced with underscores; names beginning with digits are not otherwise normalized</li>
 *   <li><strong>Invalid JSON:</strong> The current fallback returns an empty CDATA element using the configured root tag; it does not preserve the invalid input text</li>
 * </ul>
 * 
 * <h3>Performance</h3>
 * <ul>
 *   <li><strong>Conversion speed:</strong> Fast for typical API responses (&lt; 1MB)</li>
 *   <li><strong>Memory usage:</strong> Entire JSON is loaded into memory</li>
 *   <li><strong>Large files:</strong> For huge JSON files (&gt; 10MB), consider streaming JSON parsers</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <xml-to-json>} - Convert XML back to JSON</li>
 *   <li>{@code <xpath>} - Query the resulting XML</li>
 *   <li>{@code <http>} - Fetch JSON from APIs</li>
 *   <li>{@code <script>} - Alternative for JSON parsing with JSON.parse()</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 * @see JsonXmlConverter
 */
@CorePlugin(
    elementName = "json-to-xml",
    description = "Converts JSON to XML",
    version = "2.2.0",
    category = "Extraction"
)
public class JsonToXmlPlugin extends AbstractPlugin {

    private static final String TAG_ATT_NAME = "tag";

    /**
     * Metadata for JsonToXmlPlugin.
     * 
     * <p>Standalone plugin - converts JSON data to XML for XPath processing.</p>
     */
    public static class JsonToXmlPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "json-to-xml";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "JSON to XML";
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
            return "Converts JSON data (from REST APIs, files, etc.) into well-formed XML. Enables unified querying with XPath for both HTML pages and JSON APIs. Essential for processing JSON API responses and extracting nested data structures. All JSON keys are preserved, including 'content' key (Bug #61 fixed in v2.2.0).";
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
            CorePlugin annotation = JsonToXmlPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "json", "xml", "converter", "transformation", "api"};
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
            return JsonToXmlPlugin.class.getName();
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
            return "json-to-xml";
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
            return new JsonToXmlPluginConfigurationSchema();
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
                new InputPort("json", "JSON content to convert (from body content)", PortType.STRING, false),
                new InputPort("tag", "Output tag for an object wrapper or top-level array items (from tag attribute, default: data)", PortType.STRING, false)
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
                new OutputPort("output", "XML representation of JSON data", PortType.XML)
            };
        }
        
        /**
         * Returns the primary port type for this processor node.
         *
         * @return port type constant
         */
        @Override
        public PortType getPortType() {
            return PortType.XML;
        }
        
        /**
         * Returns hover text for design surfaces.
         *
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Converts JSON data into well-formed XML. Enables unified querying with XPath for both HTML pages and JSON APIs. Essential for processing JSON API responses and extracting nested data structures.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+J", "Add JSON to XML", false)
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
                "JSON to XML Plugin",
                "Converts JSON data into well-formed XML. Enables unified querying with XPath for both HTML pages and JSON APIs.",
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
     * Configuration schema for JsonToXmlPlugin.
     */
    public static class JsonToXmlPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return TAG_ATT_NAME;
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
                        return "data";
                    }

        /**
         * Returns human-readable documentation for this attribute.
         *
         * @return attribute description
         */
                    @Override
                    public String getDescription() {
                        return "Root tag name for XML output";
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
            return new String[0]; // Can contain any child plugins
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"tag"};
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
            // No validation needed - tag is optional
        }
    }

        /**
         * Returns visual and catalog metadata for this processor.
         *
         * @return plugin metadata instance
         */
    @Override
    public PluginMetadata getMetadata() {
        return new JsonToXmlPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor.
     *
     * @return schema from plugin metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new JsonToXmlPluginMetadata().getConfigurationSchema();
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
        // No validation needed - tag is optional
    }

    /**
     * Converts JSON from the body to XML via {@link JsonXmlConverter}; uses root tag {@code data}
     * by default, returns {@code &lt;empty/&gt;} for blank input, and wraps invalid JSON in CDATA.
     *
     * @param context active execution scope
     * @return {@link NodeVariable} with XML text
     * @throws InterruptedException when a nested processor is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        try {
            // Execute body content to get JSON string
            Variable bodyContent = executeBody(context);
            String jsonString = "";
            
            if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                jsonString = bodyContent.toString();
                LOGGER.debug("JsonToXmlPlugin: Retrieved JSON content: " + jsonString);
            }
            
            // Handle empty or invalid JSON
            if (jsonString.isEmpty()) {
                LOGGER.debug("JsonToXmlPlugin: No JSON content provided");
                return new NodeVariable("<empty/>");
            }
            
            String rootTag = getConfiguration().getProperty(TAG_ATT_NAME);
            if (rootTag == null || rootTag.isEmpty()) {
                rootTag = "data";
            }
            
            // Handle JSON array vs object
            if (jsonString.startsWith("[")) {
                // It's a JSON array
                JSONArray jsonArray = new JSONArray(jsonString);
                // Bug #61 Fix: Use JsonXmlConverter instead of org.json.XML
                return new NodeVariable(JsonXmlConverter.toXml(jsonArray, rootTag));
            } else if (!jsonString.startsWith("{")) {
                // If it doesn't start with { or [, wrap it in an object
                jsonString = "{\"data\": " + jsonString + "}";
            }
            
            // Bug #61 Fix: Use JsonXmlConverter which doesn't have "content" special case
            return new NodeVariable(JsonXmlConverter.toXml(
                    new JSONObject(jsonString),
                    rootTag));
        } catch (JSONException e) {
            // If JSON parsing still fails, create a simple XML with the raw content
            // TODO: Implement proper body execution
            String rawContent = "";
            String rootTag = getConfiguration().getProperty(TAG_ATT_NAME);
            if (rootTag == null || rootTag.isEmpty()) {
                rootTag = "data";
            }
            return new NodeVariable("<" + rootTag + "><![CDATA[" + rawContent + "]]></" + rootTag + ">");
        }
    }
}
