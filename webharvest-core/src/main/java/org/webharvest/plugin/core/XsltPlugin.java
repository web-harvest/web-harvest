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
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import javax.xml.transform.Result;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import javax.xml.transform.sax.SAXSource;
import java.io.IOException;
import java.util.List;
import org.webharvest.exception.XsltException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.StringReader;
import java.io.StringWriter;

/**
 * XSLT transformation processor - transforms XML using XSLT stylesheets.
 * 
 * <p>
 * The {@code <xslt>} processor applies a stylesheet to literal XML text supplied in its
 * {@code xml} child. It creates a JAXP {@code TransformerFactory} and {@code Transformer}
 * for each execution; supported XSLT versions depend on the provider selected by
 * {@code TransformerFactory.newInstance()}.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Transform XML to HTML</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="html"&gt;
 *   &lt;xslt&gt;
 *     &lt;stylesheet&gt;
 *       &lt;![CDATA[
 *       &lt;xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"&gt;
 *         &lt;xsl:template match="/products"&gt;
 *           &lt;html&gt;
 *             &lt;body&gt;
 *               &lt;xsl:for-each select="product"&gt;
 *                 &lt;p&gt;&lt;xsl:value-of select="name"/&gt;&lt;/p&gt;
 *               &lt;/xsl:for-each&gt;
 *             &lt;/body&gt;
 *           &lt;/html&gt;
 *         &lt;/xsl:template&gt;
 *       &lt;/xsl:stylesheet&gt;
 *       ]]&gt;
 *     &lt;/stylesheet&gt;
 *     &lt;xml&gt;&lt;![CDATA[&lt;products&gt;&lt;product&gt;&lt;name&gt;Widget&lt;/name&gt;&lt;/product&gt;&lt;/products&gt;]]&gt;&lt;/xml&gt;
 *   &lt;/xslt&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Input and stylesheet content</h3>
 * <p>The {@code xml} and {@code stylesheet} children must contain literal text (normally
 * CDATA). The implementation reads their {@code _textContent} properties directly; it does
 * not execute nested child processors, interpolate variables, load stylesheet files, or bind
 * {@code <param>} child elements.</p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>XSLT version:</strong> Depends on the JAXP provider selected at runtime</li>
 *   <li><strong>Performance:</strong> A new factory and transformer are created for each execution; stylesheet compilation is not cached</li>
 *   <li><strong>Security:</strong> External stylesheet and document resource resolution is disabled</li>
 *   <li><strong>Parameters:</strong> External WebHarvest parameter binding is not currently implemented</li>
 *   <li><strong>Alternative:</strong> Consider {@code <xquery>} for query-oriented transformations</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see StylesheetPlugin
 */
@CorePlugin(
    elementName = "xslt",
    description = "XSLT plugin that provides XSLT transformation functionality",
    version = "2.1.0",
    category = "Processing"
)
public class XsltPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.XsltPlugin");

    /**
     * Metadata for XsltPlugin.
     * 
     * <p>Master plugin - requires xml and stylesheet as children. Applies XSLT transformations to XML content using XSLT stylesheets. Supports XSLT 1.0 and 2.0 for complex XML transformations.</p>
     */
    public static class XsltPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "xslt";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "XSLT Transformation";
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
            return "XSLT transformation processor that applies XSLT transformations to XML content. Supports XSLT 1.0 and 2.0 for complex XML transformations, XML to HTML conversion, XML restructuring, and data format conversion. XSLT parsing and compilation is cached for performance.";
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
            CorePlugin annotation = XsltPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Processing";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "xslt", "xml", "transformation", "stylesheet", "processing", "xml-processing"};
        }

        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[]{"TransformerFactory"};
        }

        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return XsltPlugin.class.getName();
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
            return "xslt";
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
            return new XsltPluginConfigurationSchema();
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
            return "#8B5CF6"; // Purple for processing/transformation
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Processing";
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
            return 160;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("xml", "XML content to transform", PortType.XML, true),
                new InputPort("stylesheet", "XSLT stylesheet", PortType.XML, true)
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
                new OutputPort("result", "Transformed XML/HTML output", PortType.XML)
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
            return "XSLT transformation processor. Applies XSLT transformations to XML content. Supports XSLT 1.0 and 2.0 for complex transformations.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+X", "Add XSLT", false)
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
                "XSLT Transformation Plugin",
                "Applies XSLT transformations to XML content. Supports XSLT 1.0 and 2.0 for complex XML transformations.",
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
         * Returns the child plugin identifiers exposed by visual metadata.
         * The XML body schema independently declares the required {@code xml} and
         * {@code stylesheet} child elements.
         *
         * @return allowed child plugin identifiers
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"xml", "stylesheet"};
        }
    }
    
    /**
     * Configuration schema for XsltPlugin.
     */
    public static class XsltPluginConfigurationSchema implements PluginConfigurationSchema {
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
                        return "Optional identifier for the xslt element";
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
            return new String[]{"xml", "stylesheet"};
        }

        /**
         * Returns the nested element names accepted by this configuration schema.
         *
         * @return allowed sub-element names ({@code xml} and {@code stylesheet})
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"xml", "stylesheet"};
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
        return new XsltPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor.
     *
     * @return schema from plugin metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new XsltPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; no plugin-specific initialization state is required.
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
     * Validates configuration using the schema and plugin rules.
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

    /**
     * Applies the required {@code xml} and {@code stylesheet} child payloads with external
     * entities and XSLT imports disabled.
     *
     * @param context active execution scope
     * @return transformed XML or HTML text
     * @throws InterruptedException when a nested processor is interrupted
     * @throws XsltException when required children are missing or transformation fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        final String xmlContent = getRequiredChildContent("xml");
        final String stylesheetContent = getRequiredChildContent("stylesheet");

        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setURIResolver((href, base) -> {
                throw new TransformerException("External XSLT resources are disabled: " + href);
            });

            Source stylesheetSource = createSecureSource(stylesheetContent);
            Transformer transformer = factory.newTransformer(stylesheetSource);
            transformer.setURIResolver((href, base) -> {
                throw new TransformerException("External XSLT resources are disabled: " + href);
            });
            Source xmlSource = createSecureSource(xmlContent);
            StringWriter writer = new StringWriter();
            Result result = new StreamResult(writer);
            transformer.transform(xmlSource, result);

            return new NodeVariable(writer.toString());
        } catch (TransformerException | ParserConfigurationException | SAXException | IOException e) {
            LOGGER.error("Failed to perform XSLT transformation: {}", e.getMessage(), e);
            throw new XsltException("Error during XSLT transformation", e);
        }
    }

    /**
     * Reads the literal text content of a required child configuration.
     *
     * @param elementName child element name (xml or stylesheet)
     * @return non-blank child text
     * @throws XsltException when the child is missing or blank
     */
    private String getRequiredChildContent(String elementName) {
        final List<PluginConfiguration> children = getConfiguration().getChildren();
        for (PluginConfiguration child : children) {
            if (elementName.equals(child.getElementName())) {
                String content = child.getProperty("_textContent");
                if (content != null && !content.trim().isEmpty()) {
                    return content;
                }
                throw new XsltException("XSLT requires non-empty <" + elementName + "> content");
            }
        }
        throw new XsltException("XSLT requires a <" + elementName + "> child");
    }
    /**
     * Parses XML with external entities and DTD processing disabled.
     */
    private Source createSecureSource(String content)
            throws ParserConfigurationException, SAXException, IOException {
        SAXParserFactory parserFactory = SAXParserFactory.newInstance();
        parserFactory.setNamespaceAware(true);
        parserFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        SAXParser parser = parserFactory.newSAXParser();
        XMLReader reader = parser.getXMLReader();
        reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
        reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        reader.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        reader.setEntityResolver((publicId, systemId) -> {
            throw new SAXException("External XML entities are disabled");
        });
        return new SAXSource(reader, new InputSource(new StringReader(content)));
    }

}

















