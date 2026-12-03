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

import static org.webharvest.WHConstants.XMLNS_CORE;
import static org.webharvest.WHConstants.XMLNS_CORE_10;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.parser.Parser;
import org.jsoup.safety.Safelist;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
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
import org.webharvest.plugin.PluginConfigurationSchema.AttributeDefinition;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringWriter;
import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Additional HTML parsing libraries
// import net.htmlparser.jericho.Source; // Will use full class name to avoid conflict
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.IOException;
import java.io.StringReader;

/**
 * HTML to XML converter - normalizes common malformed HTML for XPath/XQuery processing.
 * 
 * <p>
 * The {@code <html-to-xml>} processor is one of the most critical processors in WebHarvest.
 * It converts potentially malformed HTML from web pages into best-effort XML output for
 * XPath and XQuery processing. This is necessary because most web pages contain
 * invalid HTML (unclosed tags, missing quotes, etc.) that XML parsers reject.
 * </p>
 * 
 * <h2>Why HTML to XML Conversion?</h2>
 * <p>
 * HTML from the web is often "tag soup" - syntactically invalid but rendered by browsers:
 * </p>
 * <ul>
 *   <li>Unclosed tags: {@code &lt;p&gt;Text&lt;p&gt;More text}</li>
 *   <li>Missing quotes: {@code &lt;div class=container&gt;}</li>
 *   <li>Invalid nesting: {@code &lt;b&gt;&lt;i&gt;Text&lt;/b&gt;&lt;/i&gt;}</li>
 *   <li>Missing closing tags: {@code &lt;li&gt;Item 1&lt;li&gt;Item 2}</li>
 * </ul>
 * <p>
 * XPath requires well-formed XML. The registered parsers normalize many common HTML errors;
 * the final regex fallback is best-effort and may still require inspection before XPath processing.
 * </p>
 * 
 * <h3>Multi-Strategy Parsing (Chain of Responsibility)</h3>
 * <p>
 * The plugin uses multiple parsing strategies in order of robustness. If one fails,
 * the next is tried automatically:
 * </p>
 * <ol>
 *   <li><strong>JSoup.parse():</strong> Primary parser - fast, handles most HTML correctly</li>
 *   <li><strong>JSoup.clean():</strong> Aggressive cleaning with Safelist - for broken structure</li>
 *   <li><strong>TagSoup:</strong> SAX-based fallback parser</li>
 * </ol>
 * <p>If all three registered parser strategies fail, a separate regex-based basic-cleaning fallback
 * is returned. That final fallback is best-effort and is not guaranteed to preserve structure or
 * produce well-formed XML.</p>
 * <p>The strategies are best-effort; the final regex fallback may return a fragment that is not well-formed XML.</p>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Convert HTTP response to XML for XPath</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="productName"&gt;
 *   &lt;xpath expression="//h1[@class='product-title']/text()"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com/product/123"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Extract multiple fields from page</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Fetch page once --&gt;
 * &lt;def var="htmlPage"&gt;
 *   &lt;http url="https://example.com/article/456"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Convert to XML once --&gt;
 * &lt;def var="xmlPage"&gt;
 *   &lt;html-to-xml&gt;${htmlPage}&lt;/html-to-xml&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Extract multiple fields --&gt;
 * &lt;def var="title"&gt;
 *   &lt;xpath expression="//h1/text()"&gt;
 *     ${xmlPage}
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;def var="author"&gt;
 *   &lt;xpath expression="//meta[@name='author']/@content"&gt;
 *     ${xmlPage}
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;def var="content"&gt;
 *   &lt;xpath expression="//div[@class='content']"&gt;
 *     ${xmlPage}
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Extract all links from page</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="links"&gt;
 *   &lt;xpath expression="//a/@href"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com/links"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Loop through all links --&gt;
 * &lt;loop item="link"&gt;
 *   ${links}
 *   
 *   &lt;http url="${link}"/&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: Extract table data</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="rows"&gt;
 *   &lt;xpath expression="//table[@id='products']/tr"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com/products"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;loop item="row"&gt;
 *   ${rows}
 *   
 *   &lt;def var="productName"&gt;
 *     &lt;xpath expression="td[1]/text()"&gt;${row}&lt;/xpath&gt;
 *   &lt;/def&gt;
 *   &lt;def var="productPrice"&gt;
 *     &lt;xpath expression="td[2]/text()"&gt;${row}&lt;/xpath&gt;
 *   &lt;/def&gt;
 *   
 *   &lt;!-- Save to file/database --&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 5: Complex selector with namespaces</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="articles"&gt;
 *   &lt;xpath expression="//article[contains(@class, 'news-item')]//h2/text()"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://news.example.com"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 6: Handling malformed HTML</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Even badly broken HTML works --&gt;
 * &lt;def var="brokenHtml" value="&lt;p&gt;Unclosed paragraph&lt;div&gt;No closing div&lt;b&gt;Bold"/&gt;
 * 
 * &lt;html-to-xml&gt;${brokenHtml}&lt;/html-to-xml&gt;
 * &lt;!-- Result: Well-formed XML with auto-closed tags --&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Common Patterns</h3>
 * 
 * <h3>Pattern 1: Fetch → Convert → Extract</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- 1. Fetch HTML --&gt;
 * &lt;def var="page"&gt;
 *   &lt;http url="https://example.com"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- 2. Convert to XML --&gt;
 * &lt;def var="xml"&gt;
 *   &lt;html-to-xml&gt;${page}&lt;/html-to-xml&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- 3. Extract data with XPath --&gt;
 * &lt;def var="data"&gt;
 *   &lt;xpath expression="//div[@class='content']/p"&gt;
 *     ${xml}
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Pattern 2: Inline conversion (compact)</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="title"&gt;
 *   &lt;xpath expression="//title/text()"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Technical Details</h3>
 * 
 * <p><strong>Parsing Strategies:</strong></p>
 * <ol>
 *   <li><strong>JSoup Parse:</strong> Primary strategy using JSoup library
 *     <ul>
 *       <li>Handles most modern HTML correctly</li>
 *       <li>Preserves document structure</li>
 *       <li>Auto-closes tags and fixes nesting</li>
 *       <li>Fast performance</li>
 *     </ul>
 *   </li>
 *   <li><strong>JSoup Clean:</strong> Aggressive cleaning with Safelist
 *     <ul>
 *       <li>Used when structure is severely broken</li>
 *       <li>Removes dangerous content</li>
 *       <li>Produces cleaned content for XML serialization; malformed input may still require fallback handling</li>
 *     </ul>
 *   </li>
 *   <li><strong>TagSoup:</strong> SAX-based parser fallback
 *     <ul>
 *       <li>Processes the supplied HTML string through a SAX parser</li>
 *       <li>Very lenient with broken HTML</li>
 *     </ul>
 *   </li>
 *   <li><strong>Basic cleaning:</strong> Regex-based fallback when parsers fail
 *     <ul>
 *       <li>Used when all registered parser strategies fail or return empty output</li>
 *       <li>Best-effort output; it is not guaranteed to be well-formed XML</li>
 *     </ul>
 *   </li>
 * </ol>
 * 
 * <p><strong>Automatic Fixes Applied:</strong></p>
 * <ul>
 *   <li>Invalid XML characters removed (control characters)</li>
 *   <li>Malformed DOCTYPE declarations fixed or removed</li>
 *   <li>Invalid element names are replaced with the generic name {@code element}</li>
 *   <li>Unclosed tags automatically closed</li>
 *   <li>Invalid nesting corrected</li>
 *   <li>Missing quotes added to attributes</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Input and options:</strong> HTML is supplied through body content; boolean attributes are declared in the schema for tooling but are not read by the current conversion implementation</li>
 *   <li><strong>Input source:</strong> Can be from {@code <http>}, {@code <file>}, {@code <def>}, or literal text</li>
 *   <li><strong>Output format:</strong> Parser strategies aim to produce XML-compatible output; the regex fallback is not XML-validated</li>
 *   <li><strong>Memory usage:</strong> The entire HTML input is held as a string in memory, including when the TagSoup fallback is used</li>
 *   <li><strong>Charset:</strong> Input is already a Java string; decoding is handled by the source processor</li>
 * </ul>
 * 
 * <h3>Troubleshooting</h3>
 * 
 * <p><strong>If XPath returns empty results:</strong></p>
 * <ul>
 *   <li>Save XML to file and inspect: {@code &lt;file path="debug.xml" action="write"&gt;${xmlPage}&lt;/file&gt;}</li>
 *   <li>Check if namespaces were added by parser</li>
 *   <li>Verify element names (may be lowercased)</li>
 *   <li>Try simpler XPath expression first</li>
 * </ul>
 * 
 * <p><strong>If content is missing:</strong></p>
 * <ul>
 *   <li>JSoup may have removed malformed elements</li>
 *   <li>Try TagSoup strategy (more lenient)</li>
 *   <li>Check if content is loaded via JavaScript (use web-browser plugin instead)</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <http>} - Fetch HTML from web</li>
 *   <li>{@code <xpath>} - Extract data from XML</li>
 *   <li>{@code <xquery>} - Complex XML querying</li>
 *   <li>{@code <json-to-xml>} - Convert JSON to XML</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    namespace = "http://org.webharvest/schema/2.1/core",
    elementName = "html-to-xml",
    description = "HTML to XML plugin that converts HTML content to well-formed XML",
    version = "2.1.0",
    category = "Extraction"
)
public class HtmlToXmlPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.HtmlToXmlPlugin");
    
    // Compiled regex patterns for better performance
    private static final Pattern INVALID_XML_CHARS = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Pattern MALFORMED_DOCTYPE = Pattern.compile("<!DOCTYPE[^>]*(?![^>]*>)[^>]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern ELEMENTS_WITH_DOTS = Pattern.compile("<([a-z][a-z0-9]*)\\.[^>]*>", Pattern.CASE_INSENSITIVE);
    
    // Chain of parsing strategies
    private final List<HtmlParsingStrategy> parsingStrategies = initializeParsingStrategies();

    /**
     * Metadata for HtmlToXmlPlugin.
     * 
     * <p>Standalone plugin - converts HTML content to well-formed XML.</p>
     */
    public static class HtmlToXmlPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "html-to-xml";
        }

        /**
         * Returns the human-readable strategy label for logging.
         *
         * @return strategy name
         */
        @Override
        public String getName() {
            return "HTML to XML";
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
            return "Converts potentially malformed HTML from web pages into well-formed XML that can be processed using XPath and XQuery. Essential for web scraping as most web pages contain invalid HTML that XML parsers reject. Uses multiple parsing strategies (JSoup and TagSoup) for maximum compatibility.";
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
            CorePlugin annotation = HtmlToXmlPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "html", "xml", "conversion", "parser", "data-transformation", "web-scraping"};
        }

        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[]{"Jsoup", "TagSoup"};
        }

        /**
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new HtmlToXmlPluginConfigurationSchema();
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
            return "html-to-xml";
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
            return HtmlToXmlPlugin.class.getName();
        }
        
        // VisualPluginMetadata implementation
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
            return "#F59E0B"; // Amber for data transformation
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Data Transformation";
        }
        
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 240;
        }
        
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 140;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("html", "HTML content to convert (from body content)", PortType.STRING, true)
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
                new OutputPort("xml", "Well-formed XML output", PortType.XML)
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
            return "Converts potentially malformed HTML from web pages into well-formed XML that can be processed using XPath and XQuery. Essential for web scraping as most web pages contain invalid HTML that XML parsers reject. Uses multiple parsing strategies for maximum compatibility.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+H", "Add HTML to XML", false)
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
                "HTML to XML Plugin",
                "Converts potentially malformed HTML from web pages into well-formed XML that can be processed using XPath and XQuery.",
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
            return new String[0]; // Can contain any child plugins for HTML content generation
        }
    }
    
    /**
     * Configuration schema for HtmlToXmlPlugin.
     */
    public static class HtmlToXmlPluginConfigurationSchema implements PluginConfigurationSchema {
        private static final Map<String, PluginConfigurationSchema.AttributeDefinition> ATTRIBUTE_DEFINITIONS =
                buildAttributeDefinitions();

        private static Map<String, PluginConfigurationSchema.AttributeDefinition> buildAttributeDefinitions() {
            Map<String, PluginConfigurationSchema.AttributeDefinition> definitions = new LinkedHashMap<>();
            registerBooleanAttribute(definitions, "advancedxmlescape", "Enable advanced XML character escaping logic");
            registerBooleanAttribute(definitions, "specialentities", "Support for special HTML entities during conversion");
            registerBooleanAttribute(definitions, "unicodechars", "Preserve Unicode characters instead of converting to entities");
            registerBooleanAttribute(definitions, "allowmultiwordattributes", "Allow HTML attributes that contain multiple words");
            registerBooleanAttribute(definitions, "omitunknowntags", "Remove unknown HTML tags from the output");
            registerBooleanAttribute(definitions, "treatunknowntagsascontent", "Treat unknown tags as raw content instead of markup");
            registerBooleanAttribute(definitions, "omitdeprtags", "Strip deprecated HTML tags");
            registerBooleanAttribute(definitions, "treatdeprtagsascontent", "Treat deprecated tags as plain text content");
            registerBooleanAttribute(definitions, "omitcomments", "Remove HTML comments");
            registerBooleanAttribute(definitions, "omittermlenvelope", "Strip the XML envelope generated during conversion");
            registerBooleanAttribute(definitions, "omitdoctypedeclaration", "Remove DOCTYPE declarations from the output");
            registerBooleanAttribute(definitions, "omitxmlns", "Remove xmlns declarations from the generated XML");
            registerBooleanAttribute(definitions, "omitxmlprocessinginstruction", "Remove XML processing instructions from the output");
            return Collections.unmodifiableMap(definitions);
        }

        private static void registerBooleanAttribute(
                Map<String, PluginConfigurationSchema.AttributeDefinition> definitions,
                String name,
                String description
        ) {
            definitions.put(name, new PluginConfigurationSchema.AttributeDefinition() {
        /**
         * Returns the attribute name.
         *
         * @return attribute local name
         */
                @Override
                public String getName() {
                    return name;
                }

        /**
         * Returns the attribute value type.
         *
         * @return attribute type
         */
                @Override
                public PluginConfigurationSchema.AttributeType getType() {
                    return PluginConfigurationSchema.AttributeType.BOOLEAN;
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
                    return "false";
                }

        /**
         * Returns human-readable documentation for this attribute.
         *
         * @return attribute description
         */
                @Override
                public String getDescription() {
                    return description;
                }

        /**
         * Returns enumerated allowed values when the attribute is restricted.
         *
         * @return allowed values or {@code null} when unrestricted
         */
                @Override
                public String[] getAllowedValues() {
                    return new String[]{"true", "false"};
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
            });
        }

        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return ATTRIBUTE_DEFINITIONS.values().toArray(new PluginConfigurationSchema.AttributeDefinition[0]);
        }

        /**
         * Looks up a single attribute definition by name.
         *
         * @param name attribute name
         * @return matching definition, or {@code null} when unknown
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
            if (name == null) {
                return null;
            }
            return ATTRIBUTE_DEFINITIONS.get(name.toLowerCase());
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
            return ATTRIBUTE_DEFINITIONS.keySet().toArray(new String[0]);
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins for HTML content generation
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
            // No specific validation needed
        }
    }
    
        /**
         * Returns visual and catalog metadata for this processor.
         *
         * @return plugin metadata instance
         */
    @Override
    public PluginMetadata getMetadata() {
        return new HtmlToXmlPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor.
     *
     * @return schema from plugin metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new HtmlToXmlPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; no plugin-specific initialization state is required.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // No specific initialization needed
    }

    /**
     * Validates configuration using the schema and plugin rules.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        // No specific validation needed
    }

    /**
     * Converts HTML from the body through JSoup, optional JSoup clean, TagSoup, then basic cleaning.
     *
     * @param context active execution scope
     * @return {@link NodeVariable} with XML text, or {@code &lt;empty/&gt;} when input is missing
     * @throws InterruptedException when a nested processor is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Execute body content to get HTML string
        Variable bodyContent = executeBody(context);
        String html = "";
        
        if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
            html = bodyContent.toString();
            LOGGER.debug("HtmlToXmlPlugin: Retrieved HTML content: " + html);
        } else {
            LOGGER.debug("HtmlToXmlPlugin: No body content available");
            return new NodeVariable("<empty/>");
        }
        
        if (html == null || html.trim().isEmpty()) {
            return new NodeVariable("<empty/>");
        }
        
        LOGGER.debug("Processing HTML content with length: {}", html.length());
        
        // Try each strategy in the chain
        for (HtmlParsingStrategy strategy : parsingStrategies) {
            try {
                String result = strategy.parse(html);
                if (result != null && !result.trim().isEmpty()) {
                    LOGGER.debug("Successfully processed with strategy: {}", strategy.getName());
                    return new NodeVariable(result);
                }
            } catch (Exception e) {
                LOGGER.debug("Strategy {} failed: {}", strategy.getName(), e.getMessage());
            }
        }
        
        // If all strategies fail, use basic cleaning as fallback
        LOGGER.warn("All parsing strategies failed, using basic HTML cleaning as fallback");
        String result = basicHtmlCleaning(html);
        return new NodeVariable(result);
    }

    /**
     * Initialize the chain of parsing strategies according to the proposed pipeline:
     * 1. JSoup.parse(...) - primary method
     * 2. JSoup.clean(...) with different Safelist - if content disappeared/structure broken
     * 3. HtmlCleaner + W3C DOM + XPath - if still bad
     * 4. TagSoup + SAX - for streaming/low memory
     * 5. Jericho - to preserve exact original HTML bits
     */
    private List<HtmlParsingStrategy> initializeParsingStrategies() {
        List<HtmlParsingStrategy> strategies = new ArrayList<>();
        
        // Strategy 1: JSoup.parse(...) - primary method
        strategies.add(new JSoupParseStrategy());
        
        // Strategy 2: JSoup.clean(...) with different Safelist - if content disappeared/structure broken
        strategies.add(new JSoupCleanStrategy());
        
        // Strategy 3: TagSoup + SAX - for streaming/low memory
        strategies.add(new TagSoupStrategy());
        
        
        return strategies;
    }

    /**
     * Interface for HTML parsing strategies
     */
    private interface HtmlParsingStrategy {
        String parse(String html) throws Exception;
        String getName();
    }

    /**
     * Strategy 1: JSoup.parse(...) - primary method
     * If everything OK → use CSS selectors
     */
    private class JSoupParseStrategy implements HtmlParsingStrategy {
        /**
         * Parses HTML using this strategy.
         *
         * @param html source HTML
         * @return converted XML fragment, or {@code null} when this strategy cannot proceed
         * @throws Exception when parsing fails unexpectedly
         */
        @Override
        public String parse(String html) throws Exception {
            LOGGER.debug("Trying JSoup.parse() strategy");
            
            // Clean common HTML issues first
            String cleanedHtml = cleanCommonHtmlIssues(html);
            
            // Parse with JSoup
            Document document = Jsoup.parse(cleanedHtml, "", Parser.htmlParser());
            
            // Check if content disappeared or structure is broken
            if (isContentDisappeared(document, html)) {
                LOGGER.debug("Content disappeared with JSoup.parse(), trying next strategy");
                return null;
            }
            
            // Clean document for XML compatibility
            document = cleanDocumentForXml(document);
            
            // Convert to XML string
            return documentToXmlString(document);
        }

        /**
         * Returns the human-readable strategy label for logging.
         *
         * @return strategy name
         */
        @Override
        public String getName() {
            return "JSoup.parse()";
        }
    }

    /**
     * Strategy 2: JSoup.clean(...) with different Safelist
     * If content disappeared / structure broken → try Jsoup.clean(...) with different Safelist
     */
    private class JSoupCleanStrategy implements HtmlParsingStrategy {
        /**
         * Parses HTML using this strategy.
         *
         * @param html source HTML
         * @return converted XML fragment, or {@code null} when this strategy cannot proceed
         * @throws Exception when parsing fails unexpectedly
         */
        @Override
        public String parse(String html) throws Exception {
            LOGGER.debug("Trying JSoup.clean() strategy");
            
            // Clean common HTML issues first
            String cleanedHtml = cleanCommonHtmlIssues(html);
            
            // Use JSoup.clean() with different safelists
            String[] safelistNames = {"relaxed", "basicWithImages", "basic", "simpleText", "none"};
            
            for (String safelistName : safelistNames) {
                try {
                    Safelist safelist = getSafelist(safelistName);
                    String cleaned = Jsoup.clean(cleanedHtml, safelist);
                    
                    if (cleaned != null && !cleaned.trim().isEmpty()) {
                        Document document = Jsoup.parse(cleaned, "", Parser.htmlParser());
                        
                        // Check if content is still meaningful
                        if (!isContentDisappeared(document, html)) {
                            document = cleanDocumentForXml(document);
                            return documentToXmlString(document);
                        }
                    }
                } catch (Exception e) {
                    LOGGER.debug("JSoup.clean() with {} failed: {}", safelistName, e.getMessage());
                }
            }
            
            return null;
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "JSoup.clean()";
        }
    }


    /**
     * Strategy 4: TagSoup + SAX
     * If you need streaming/low memory → TagSoup + SAX
     */
    private class TagSoupStrategy implements HtmlParsingStrategy {
        /**
         * Parses HTML using this strategy.
         *
         * @param html source HTML
         * @return converted XML fragment, or {@code null} when this strategy cannot proceed
         * @throws Exception when parsing fails unexpectedly
         */
        @Override
        public String parse(String html) throws Exception {
            LOGGER.debug("Trying TagSoup + SAX strategy");
            
            try {
                org.ccil.cowan.tagsoup.Parser parser = new org.ccil.cowan.tagsoup.Parser();
                StringWriter writer = new StringWriter();
                
                // Create a custom handler to capture the output
                DefaultHandler handler = new DefaultHandler() {
                    @Override
                    public void startElement(String uri, String localName, String qName, org.xml.sax.Attributes attributes) {
                        writer.write("<" + qName);
                        for (int i = 0; i < attributes.getLength(); i++) {
                            writer.write(" " + attributes.getQName(i) + "=\"" + attributes.getValue(i) + "\"");
                        }
                        writer.write(">");
                    }
                    
                    @Override
                    public void endElement(String uri, String localName, String qName) {
                        writer.write("</" + qName + ">");
                    }
                    
                    @Override
                    public void characters(char[] ch, int start, int length) {
                        writer.write(new String(ch, start, length));
                    }
                };
                
                parser.setContentHandler(handler);
                String cleanedHtml = cleanCommonHtmlIssues(html);
                parser.parse(new InputSource(new StringReader(cleanedHtml)));
                
                String result = writer.toString();
                return result.isEmpty() ? null : result;
            
        } catch (Exception e) {
                LOGGER.debug("TagSoup + SAX strategy failed: {}", e.getMessage());
                return null;
            }
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "TagSoup + SAX";
        }
    }
    
    /**
     * Clean common HTML issues that cause XML parsing problems
     */
    private String cleanCommonHtmlIssues(String html) {
        if (html == null) return "";
        
        String cleaned = html;
        
        // Fix unescaped ampersands
        cleaned = cleaned.replaceAll("&(?![a-zA-Z0-9#]+;)", "&amp;");
        
        // Fix malformed script tags
        cleaned = cleaned.replaceAll("(?i)<script[^>]*>(?![\\s\\S]*?</script>)", "<script></script>");
        
        // Fix malformed style tags
        cleaned = cleaned.replaceAll("(?i)<style[^>]*>(?![\\s\\S]*?</style>)", "<style></style>");
        
        // Fix single character tags
        cleaned = cleaned.replaceAll("<([a-zA-Z])(?![a-zA-Z0-9])(?![^>]*>)(?![^>]*/>)", "<$1>");
        
        // Fix tags with numbers
        cleaned = cleaned.replaceAll("<([a-zA-Z][0-9]+)(?![^>]*>)(?![^>]*/>)", "<$1>");
        
        // Fix common single letter tags
        cleaned = cleaned.replaceAll("<([ibpae])(?![^>]*>)(?![^>]*/>)", "<$1>");
        
        // Fix additional single letter tags
        cleaned = cleaned.replaceAll("<([cdfghjklmnopqrstuvwxyz])(?![^>]*>)(?![^>]*/>)", "<$1>");
        
        // Fix tags with attributes that are not properly closed
        cleaned = cleaned.replaceAll("<([a-zA-Z][a-zA-Z0-9]*?)\\s+([a-zA-Z][a-zA-Z0-9]*?)=(?![^>]*>)(?![^>]*/>)", "<$1 $2=\"\">");
        
        // Fix any remaining malformed tags
        cleaned = cleaned.replaceAll("<([a-zA-Z][a-zA-Z0-9]*?)(?![^>]*>)(?![^>]*/>)", "<$1>");
        
        // Remove xlink attributes that cause namespace issues - very aggressive approach
        cleaned = cleaned.replaceAll("\\s+xlink:[^\\s>]*", "");
        cleaned = cleaned.replaceAll("xlink:[^\\s>]*", "");
        // Remove any remaining xlink references with different patterns
        cleaned = cleaned.replaceAll("\\s+xlink:[^=]*=[\"'][^\"']*[\"']", "");
        cleaned = cleaned.replaceAll("xlink:[^=]*=[\"'][^\"']*[\"']", "");
        // Final cleanup
        cleaned = cleaned.replaceAll("\\s+xlink:[^\\s>]*", "");
        cleaned = cleaned.replaceAll("xlink:[^\\s>]*", "");
        
        // Remove problematic DTD declarations that cause external DTD loading issues
        // This regex handles both simple and complex DTD declarations
        cleaned = cleaned.replaceAll("(?s)<!DOCTYPE\\s+[^>]*(?:\\[[^\\]]*\\])?[^>]*>", "");
        
        // Remove any remaining DTD references and external entity declarations
        cleaned = cleaned.replaceAll("(?s)<!ENTITY[^>]*>", "");
        cleaned = cleaned.replaceAll("(?s)<!ATTLIST[^>]*>", "");
        cleaned = cleaned.replaceAll("(?s)<!ELEMENT[^>]*>", "");
        cleaned = cleaned.replaceAll("(?s)<!NOTATION[^>]*>", "");
        
        // Remove any remaining DOCTYPE references
        cleaned = cleaned.replaceAll("(?i)DOCTYPE", "");
        
        return cleaned;
    }
    
    /**
     * Clean the JSoup document to ensure it produces valid XML
     */
    private Document cleanDocumentForXml(Document document) {
        // Remove script and style elements that might contain invalid content
        document.select("script, style").remove();
        
        // Remove xlink attributes that cause namespace issues
        Elements allElements = document.select("*");
        int removedCount = 0;
        for (org.jsoup.nodes.Element element : allElements) {
            // Remove all xlink: prefixed attributes
            List<String> xlinkAttrs = new ArrayList<>();
            for (org.jsoup.nodes.Attribute attr : element.attributes()) {
                if (attr.getKey().startsWith("xlink:")) {
                    xlinkAttrs.add(attr.getKey());
                }
            }
            for (String xlinkAttr : xlinkAttrs) {
                element.removeAttr(xlinkAttr);
                removedCount++;
            }
        }
        if (removedCount > 0) {
            LOGGER.debug("Removed {} xlink attributes to prevent namespace issues", removedCount);
        }
        
        // Fix elements with invalid names (containing dots, etc.)
        Elements elementsWithDots = document.select("*");
        for (org.jsoup.nodes.Element element : elementsWithDots) {
            String tagName = element.tagName();
            if (tagName.contains(".") || !isValidXmlName(tagName)) {
                element.tagName("element");
            }
        }
        
        // Fix attributes with invalid names
        for (org.jsoup.nodes.Element element : allElements) {
            // Collect invalid attribute names first
            List<String> invalidAttrs = new ArrayList<>();
            for (org.jsoup.nodes.Attribute attr : element.attributes()) {
                if (!isValidXmlName(attr.getKey())) {
                    invalidAttrs.add(attr.getKey());
                }
            }
            // Remove invalid attributes
            for (String invalidAttr : invalidAttrs) {
                element.removeAttr(invalidAttr);
            }
        }
        
        // Clean invalid XML characters
        cleanInvalidXmlCharacters(document);
        
        return document;
    }
    
    /**
     * Clean invalid XML characters from the document
     */
    private void cleanInvalidXmlCharacters(Document document) {
        // Clean text nodes
        cleanTextNodes(document);
        
        // Clean comments
        cleanComments(document);
        
        // Clean attribute values
        Elements allElements = document.select("*");
        for (org.jsoup.nodes.Element element : allElements) {
            for (org.jsoup.nodes.Attribute attr : element.attributes()) {
                String cleanValue = cleanInvalidXmlChars(attr.getValue());
                element.attr(attr.getKey(), cleanValue);
            }
        }
    }
    
    /**
     * Clean text nodes recursively
     */
    private void cleanTextNodes(org.jsoup.nodes.Element element) {
        for (org.jsoup.nodes.Node node : element.childNodes()) {
            if (node instanceof org.jsoup.nodes.TextNode) {
                org.jsoup.nodes.TextNode textNode = (org.jsoup.nodes.TextNode) node;
                String cleanText = cleanInvalidXmlChars(textNode.text());
                textNode.text(cleanText);
            } else if (node instanceof org.jsoup.nodes.Element) {
                cleanTextNodes((org.jsoup.nodes.Element) node);
            }
        }
    }
    
    /**
     * Clean comments recursively
     */
    private void cleanComments(org.jsoup.nodes.Element element) {
        for (org.jsoup.nodes.Node node : element.childNodes()) {
            if (node instanceof org.jsoup.nodes.Comment) {
                org.jsoup.nodes.Comment comment = (org.jsoup.nodes.Comment) node;
                String cleanComment = cleanInvalidXmlChars(comment.getData());
                // Remove comments that contain "--" as they're invalid in XML
                if (cleanComment.contains("--")) {
                    comment.remove();
                } else {
                    comment.setData(cleanComment);
                }
            } else if (node instanceof org.jsoup.nodes.Element) {
                cleanComments((org.jsoup.nodes.Element) node);
            }
        }
    }
    
    /**
     * Clean invalid XML characters from a string
     */
    private String cleanInvalidXmlChars(String text) {
        if (text == null) {
            return null;
        }

        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length();) {
            int codePoint = text.codePointAt(i);
            if (isValidXmlChar(codePoint)) {
                result.appendCodePoint(codePoint);
            } else {
                // Replace invalid XML code points with space, preserving the existing policy.
                result.append(' ');
            }
            i += Character.charCount(codePoint);
        }

        return result.toString().trim();
    }

    /**
     * Check whether a Unicode code point is permitted by the XML 1.0 Char production.
     */
    private boolean isValidXmlChar(int codePoint) {
        return codePoint == 0x09 || codePoint == 0x0A || codePoint == 0x0D
                || (codePoint >= 0x20 && codePoint <= 0xD7FF)
                || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
                || (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
    }
    
    /**
     * Check if a string is a valid XML name
     */
    private boolean isValidXmlName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        
        char first = name.charAt(0);
        if (!Character.isLetter(first) && first != '_' && first != ':') {
            return false;
        }
        
        for (int i = 1; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-' && c != '.' && c != ':') {
                return false;
            }
        }
        
        return true;
    }
    
    /**
     * Convert JSoup Document to XML string
     */
    private String documentToXmlString(Document document) {
        try {
            // Remove XML declaration if present
                document.outputSettings().syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml);
            document.outputSettings().escapeMode(org.jsoup.nodes.Entities.EscapeMode.xhtml);
            document.outputSettings().charset("UTF-8");
            
            String xml = document.html();
            
            // Remove XML declaration
            xml = xml.replaceFirst("^<\\?xml[^>]*\\?>", "");
            
            return xml.trim();
            
        } catch (Exception e) {
            LOGGER.debug("Failed to convert document to XML string: {}", e.getMessage());
            return "<error>Failed to convert to XML</error>";
        }
    }

    /**
     * Get JSoup Safelist by name
     */
    private Safelist getSafelist(String name) {
        switch (name.toLowerCase()) {
            case "none":
                return Safelist.none();
            case "simpletext":
                return Safelist.simpleText();
            case "basic":
                return Safelist.basic();
            case "basicwithimages":
                return Safelist.basicWithImages();
            case "relaxed":
                return Safelist.relaxed();
            default:
                return Safelist.relaxed();
        }
    }

    /**
     * Basic HTML cleaning fallback
     */
    private String basicHtmlCleaning(String html) {
        String cleaned = cleanCommonHtmlIssues(html);
        
        // Remove invalid XML characters
        cleaned = INVALID_XML_CHARS.matcher(cleaned).replaceAll("");
        
        // Fix malformed DOCTYPE
        cleaned = MALFORMED_DOCTYPE.matcher(cleaned).replaceAll("");
        
        // Fix elements with dots in names
        cleaned = ELEMENTS_WITH_DOTS.matcher(cleaned).replaceAll("<$1>");
        
        // Basic tag balancing
        cleaned = balanceTags(cleaned);
        
        return cleaned;
    }

    /**
     * Basic tag balancing
     */
    private String balanceTags(String html) {
        // This is a very basic implementation
        // In a real scenario, you might want to use a more sophisticated approach
        
        // Remove unclosed tags that are commonly self-closing
        String[] selfClosingTags = {"br", "hr", "img", "input", "meta", "link", "area", "base", "col", "embed", "source", "track", "wbr"};
        for (String tag : selfClosingTags) {
            html = html.replaceAll("(?i)<" + tag + "([^>]*?)(?<!/)>", "<" + tag + "$1/>");
        }
        
        return html;
    }
    
    /**
     * Check if content disappeared or structure is broken after parsing
     */
    private boolean isContentDisappeared(Document document, String originalHtml) {
        // Simple heuristic: if the document is too small compared to original
        String documentText = document.text();
        String originalText = Jsoup.parse(originalHtml).text();
        
        // If document text is less than 10% of original text, content probably disappeared
        if (documentText.length() < originalText.length() * 0.1) {
            return true;
        }
        
        // If document has no meaningful content
        if (documentText.trim().isEmpty()) {
            return true;
        }
        
        return false;
    }

}