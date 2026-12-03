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
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import net.sf.saxon.Configuration;
import net.sf.saxon.query.DynamicQueryContext;
import net.sf.saxon.query.StaticQueryContext;
import net.sf.saxon.query.XQueryExpression;
import net.sf.saxon.trans.XPathException;
import org.webharvest.utils.XmlUtil;
import org.webharvest.exception.ScraperXPathException;

// Bug #13: jsoup for CSS selectors
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
// REMOVED in v2.2.x - RuntimeConfig no longer exists
// import org.webharvest.runtime.RuntimeConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.transform.stream.StreamSource;
import org.xml.sax.InputSource;

/**
 * XPath/CSS Selector plugin that provides expression evaluation functionality.
 * This is a core plugin migrated from the original XPathProcessor.
 * 
 * <p>
 * The {@code &lt;xpath&gt;} element requires an {@code expression} attribute and evaluates it
 * against XML/HTML produced by the nested body. Although configuration validation currently
 * accepts {@code v:...} attributes, the runtime does not yet evaluate them; they cannot replace
 * the required {@code expression} attribute.
 * </p>
 * 
 * <h2>Bug #13 Enhancement: CSS Selector Support (v2.2.0)</h2>
 * <p>
 * Added support for CSS selectors as a modern alternative to XPath for HTML querying.
 * Use the {@code type="css"} attribute to enable CSS selector mode.
 * </p>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>XPath Mode (default):</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Extract single element text --&gt;
 * &lt;xpath expression="//title/text()"&gt;
 *   &lt;html-to-xml&gt;
 *     &lt;http url="https://example.com"/&gt;
 *   &lt;/html-to-xml&gt;
 * &lt;/xpath&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>CSS Selector Mode (Bug #13 - NEW!):</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Extract links with class 'link' --&gt;
 * &lt;xpath type="css" expression="a.link"&gt;
 *   &lt;html-to-xml&gt;
 *     &lt;http url="https://example.com"/&gt;
 *   &lt;/html-to-xml&gt;
 * &lt;/xpath&gt;
 * 
 * &lt;!-- Extract product titles --&gt;
 * &lt;xpath type="css" expression=".product h3"&gt;
 *   &lt;html-to-xml&gt;${response}&lt;/html-to-xml&gt;
 * &lt;/xpath&gt;
 * 
 * &lt;!-- Use pseudo-selectors --&gt;
 * &lt;xpath type="css" expression="li:first-child"&gt;
 *   &lt;html-to-xml&gt;${content}&lt;/html-to-xml&gt;
 * &lt;/xpath&gt;
 * 
 * &lt;!-- Extract all links --&gt;
 * &lt;xpath expression="//a/@href"&gt;
 *   &lt;html-to-xml&gt;
 *     &lt;http url="https://example.com"/&gt;
 *   &lt;/html-to-xml&gt;
 * &lt;/xpath&gt;
 * 
 * &lt;!-- Extract specific div content --&gt;
 * &lt;xpath expression="//div[@class='content']//p"&gt;
 *   &lt;html-to-xml&gt;
 *     &lt;http url="https://example.com"/&gt;
 *   &lt;/html-to-xml&gt;
 * &lt;/xpath&gt;
 * 
 * &lt;!-- Store result in variable --&gt;
 * &lt;def var="title"&gt;
 *   &lt;xpath expression="//h1/text()"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>{@code expression}</strong> (required attribute): XPath or CSS selector expression</li>
 *   <li><strong>{@code type}</strong> (optional): {@code xpath} (default) or {@code css}</li>
 *   <li><strong>Body</strong>: Processors that yield the XML/HTML source to query</li>
 * </ul>
 * 
 * <h3>CSS Selector Syntax (type="css")</h3>
 * <ul>
 *   <li><code>a.link</code> - Links with class 'link'</li>
 *   <li><code>.product h3</code> - H3 elements inside elements with class 'product'</li>
 *   <li><code>tr:first-child</code> - First row in table</li>
 *   <li><code>li:nth-child(2)</code> - Second list item</li>
 *   <li><code>input[type='text']</code> - Text input fields</li>
 *   <li><code>div > p</code> - Direct child paragraphs</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>XML Input Required</strong>: The plugin requires valid XML content as input</li>
 *   <li><strong>Saxon</strong>: XPath mode compiles the expression through Saxon's XQuery/XPath engine against a document built from the body</li>
 *   <li><strong>Namespace Support</strong>: Supports XML namespaces in XPath expressions</li>
 *   <li><strong>Variable attributes</strong>: {@code v:...} attributes pass configuration validation but are not currently evaluated by the runtime; an {@code expression} attribute remains required</li>
 *   <li><strong>Errors</strong>: Invalid expressions throw {@link ScraperXPathException}; missing expression/body yields {@link EmptyVariable} with a warning</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;html-to-xml&gt;} - Convert HTML to XML for XPath processing</li>
 *   <li>{@code &lt;xq-expression&gt;} - XQuery expressions for complex XML processing</li>
 *   <li>{@code &lt;regexp-pattern&gt;} - Regular expressions for text extraction</li>
 *   <li>{@code &lt;xml&gt;} - XML manipulation and transformation</li>
 * </ul>
 * 
 * This class is marked as a core plugin with {@code @CorePlugin}.
 * @author WebHarvest Team
 * @since 2.1.0
 */
@CorePlugin(
    elementName = "xpath",
    description = "XPath plugin that provides XPath processing functionality",
    version = "2.1.0",
    category = "Extraction"
)
public class XPathPlugin extends AbstractPlugin {

    /**
     * Metadata for XPathPlugin.
     * 
     * <p>Standalone plugin - evaluates XPath or CSS selector expressions against XML/HTML content.</p>
     */
    public static class XPathPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "xpath";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "XPath";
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
            return "Evaluates XPath expressions or CSS selectors against XML/HTML content. Supports both XPath 2.0 and CSS selector syntax. Essential for extracting data from structured documents.";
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
            CorePlugin annotation = XPathPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "xpath", "xml", "expression", "evaluation", "query", "css", "selector"};
        }

        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[]{"Saxon", "Jsoup"};
        }

        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return XPathPlugin.class.getName();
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
            return "xpath";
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
            return new XPathPluginConfigurationSchema();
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
            return "#8B5CF6"; // Purple for XML/JSON processing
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
            return 220;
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
                new InputPort("source", "XML/HTML content to query (from body content)", PortType.XML, true),
                new InputPort("expression", "XPath or CSS selector expression (from expression attribute)", PortType.STRING, false)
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
                new OutputPort("output", "Query results (nodes, text, or list)", PortType.MIXED)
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
            return "Evaluates XPath expressions or CSS selectors against XML/HTML content. Supports both XPath 2.0 and CSS selector syntax. Essential for extracting data from structured documents.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+X", "Add XPath", false)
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
                "XPath Plugin",
                "Evaluates XPath expressions or CSS selectors against XML/HTML content. Supports both XPath 2.0 and CSS selector syntax.",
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
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // Can contain any child plugins (for source content)
        }
    }
    
    /**
     * Configuration schema for XPathPlugin.
     */
    public static class XPathPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the xpath element";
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
                        return "expression";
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
                        return "XPath expression to evaluate";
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
            return new String[0]; // Can contain any child plugins (for source content)
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id", "expression", "type"};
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
            
            // Check if expression is provided
            String expression = configuration.getProperty("expression");
            if (expression != null && !expression.trim().isEmpty()) {
                return; // Valid - has expression
            }
            
            // Check if any variable-based attributes are provided
            for (String key : configuration.getAllProperties().keySet()) {
                if (key.startsWith("v:")) {
                    return; // Valid - has variable-based attribute
                }
            }
            
            // Invalid - no expression and no variables
            throw new PluginValidationException("XPath requires \"expression\" or at least one variable-based attribute!");
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new XPathPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return schema from metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new XPathPluginMetadata().getConfigurationSchema();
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
        // Validate using schema
        getConfigurationSchema().validate(configuration);
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.XPathPlugin");

    /**
     * Evaluates the XPath/CSS expression against body content via Saxon (XPath mode) or Jsoup (CSS mode).
     *
     * @param context execution scope
     * @return matched nodes or text; {@link EmptyVariable} when expression or source is absent
     * @throws InterruptedException when evaluation is interrupted
     * @throws ScraperXPathException when Saxon reports an expression or parse error
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        String expression = config.getProperty("expression");
        String type = config.getProperty("type");  // Bug #13: CSS selector support
        
        if (expression == null || expression.trim().isEmpty()) {
            LOGGER.warn("No XPath expression provided");
            return EmptyVariable.INSTANCE;
        }
        
        // Bug #13: Route to CSS selector if type="css"
        if ("css".equalsIgnoreCase(type)) {
            Variable html = getXmlContent(context);
            if (html == null || html instanceof EmptyVariable) {
                LOGGER.warn("No HTML content for CSS selector");
                return EmptyVariable.INSTANCE;
            }
            try {
                Variable result = evaluateCssSelector(html.toString(), expression);
                checkInterrupted();
                return result;
            } catch (XPathInterruptionException interrupted) {
                throw interrupted.getInterruptedException();
            }
        }
        
        // Get XML content from context - using the same logic as original XPathProcessor
        Variable xml = getXmlContent(context);
        if (xml == null || xml instanceof EmptyVariable) {
            LOGGER.warn("No XML content provided for XPath evaluation");
            return EmptyVariable.INSTANCE;
        }
        
        LOGGER.debug("Evaluating XPath expression: {} on XML content", expression);
        
        try {
            // v2.2.x ULTRA-LEAN: Create StaticQueryContext directly (RuntimeConfig removed)
            Configuration saxonConfig = new Configuration();
            StaticQueryContext sqc = new StaticQueryContext(saxonConfig);
            
            DynamicQueryContext dynamicContext = new DynamicQueryContext(saxonConfig);
            StringReader reader = new StringReader(xml.toString());
            
            dynamicContext.setContextItem(sqc.buildDocument(new StreamSource(reader)));
            
            // Process XPath variables if any  
            Map<String, String> varMap = getVariableMap(getConfiguration());
            Map<String, String> evaluatedVarMap = new HashMap<String, String>();
            for (Map.Entry<String, String> attEntry : varMap.entrySet()) {
                String varName = attEntry.getKey();
                String varValue = attEntry.getValue();
                evaluatedVarMap.put(varName, varValue);
                // Log debug information instead of setting properties
                LOGGER.debug("XPathPlugin: variable {} = {}", varName, varValue);
            }
            
            // Process XPath variables
            String xpathExpression = null;
            for (Map.Entry<String, String> attEntry : evaluatedVarMap.entrySet()) {
                String varName = attEntry.getKey();
                xpathExpression = attEntry.getValue();
                // v2.2.x ULTRA-LEAN: Compile XQuery directly (XQueryExpressionPool removed)
                XQueryExpression exp = sqc.compileQuery(xpathExpression);
                ListVariable xpathResult = XmlUtil.createListOfXmlNodesInterruptibly(exp, dynamicContext);
                context.setLocalVar(varName, xpathResult);
            }
            
            // Evaluate main XPath expression
            if (expression != null) {
                xpathExpression = expression;
                // v2.2.x ULTRA-LEAN: Compile XQuery directly (XQueryExpressionPool removed)
                XQueryExpression exp = sqc.compileQuery(xpathExpression);
                return XmlUtil.createListOfXmlNodesInterruptibly(exp, dynamicContext);
            } else {
                return EmptyVariable.INSTANCE;
            }
            
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (XPathException e) {
            LOGGER.error("Failed to evaluate XPath expression: {}", e.getMessage(), e);
            throw new ScraperXPathException("Error parsing XPath expression (XPath = [" + expression + "])!", e);
        } catch (Exception e) {
            LOGGER.error("Failed to evaluate XPath expression: {}", e.getMessage(), e);
            throw new ScraperXPathException("Error parsing XPath expression (XPath = [" + expression + "])!", e);
        }
    }
    
    /**
     * Executes the element body and returns XML/HTML source for querying.
     *
     * @param context execution scope
     * @return body result or {@link EmptyVariable} when absent or body execution fails
     * @throws InterruptedException when body execution is interrupted
     */
    protected Variable getXmlContent(DynamicScopeContext context) throws InterruptedException {
        try {
            // Execute body content to get XML
            Variable bodyContent = executeBody(context);
            
            if (bodyContent == null || bodyContent instanceof EmptyVariable) {
                LOGGER.warn("No body content available for XPath evaluation");
                return EmptyVariable.INSTANCE;
            }
            
            LOGGER.debug("Retrieved XML content for XPath evaluation");
            return bodyContent;
            
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.error("Error getting body content for XPath evaluation", e);
            return EmptyVariable.INSTANCE;
        }
    }
    
    // StaticQueryContext is now created directly in doExecute()
    // private RuntimeConfig getRuntimeConfig(DynamicScopeContext context) {
    //     return new RuntimeConfig();
    // }
    
    /**
     * Get variable map from configuration - placeholder for now
     * TODO: Implement proper variable map handling in new plugin architecture
     */
    private Map<String, String> getVariableMap(PluginConfiguration config) {
        // For now, return empty map
        // In a real implementation, this would extract variables from configuration
        return new HashMap<String, String>();
    }
    
    /**
     * Evaluates a CSS selector against HTML text using Jsoup.
     *
     * @param htmlContent HTML source
     * @param cssSelector CSS selector expression
     * @return matched text as {@link ListVariable} or an empty text node when no matches
     * @throws XPathInterruptionException when cooperative interruption is signaled from the interruptible helper
     */
    protected Variable evaluateCssSelector(String htmlContent, String cssSelector) {
        try {
            return evaluateCssSelectorInterruptibly(htmlContent, cssSelector);
        } catch (InterruptedException interrupted) {
            throw new XPathInterruptionException(interrupted);
        }
    }

    private Variable evaluateCssSelectorInterruptibly(String htmlContent, String cssSelector)
            throws InterruptedException {
        // TDD GREEN Cycle 3: Real implementation with jsoup
        LOGGER.info("Bug #13: CSS Selector '{}' on HTML content", cssSelector);
        
        try {
            // Parse HTML with jsoup (use fully qualified name to avoid conflict with org.w3c.dom.Document)
            org.jsoup.nodes.Document document = Jsoup.parse(htmlContent);
            checkInterrupted();
            
            // Apply CSS selector
            Elements elements = document.select(cssSelector);
            checkInterrupted();
            
            if (elements.isEmpty()) {
                checkInterrupted();
                LOGGER.debug("No elements matched CSS selector: {}", cssSelector);
                return new NodeVariable("");
            }
            
            // Collect text from all matched elements
            List<Variable> results = new ArrayList<>();
            for (Element element : elements) {
                checkInterrupted();
                String text = element.text().trim();
                if (!text.isEmpty()) {
                    results.add(new NodeVariable(text));
                }
            }
            
            checkInterrupted();
            LOGGER.debug("CSS Selector matched {} elements", results.size());
            return new ListVariable(results);
            
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (Exception e) {
            LOGGER.error("Error applying CSS selector: " + cssSelector, e);
            throw new RuntimeException("CSS Selector error: " + e.getMessage(), e);
        }
    }
    
    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("XPath execution interrupted");
        }
    }

    /**
     * Carries cooperative CSS cancellation through the legacy protected helper signature.
     * The plugin execution boundary unwraps this marker back to InterruptedException.
     */
    private static final class XPathInterruptionException extends RuntimeException {
        private final InterruptedException interruptedException;

        private XPathInterruptionException(InterruptedException interruptedException) {
            super(interruptedException);
            this.interruptedException = interruptedException;
        }

        private InterruptedException getInterruptedException() {
            return interruptedException;
        }
    }

}
