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

package org.webharvest.definition;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.definition.ConfigParser;
import org.webharvest.definition.ConfigSource;
// REMOVED in v2.2.x - IElementDef no longer exists
import org.webharvest.exception.ConfigurationException;
import org.webharvest.exception.ParserException;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.xml.sax.Attributes;
import org.xml.sax.ext.EntityResolver2;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.FilterReader;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Stack;

/**
 * New XML parser for WebHarvest v3.0 - parses XML directly to PluginConfiguration.
 * 
 * <h2>Architecture Revolution - No More *Def Classes!</h2>
 * <p>
 * This parser eliminates the intermediate *Def layer (HttpDef, XPathDef, FileDef, etc.)
 * and creates PluginConfiguration objects directly from XML.
 * </p>
 * 
 * <h3>Comparison with Old Architecture</h3>
 * <pre>
 * OLD (v2.x):
 *   XML → SAXConfigParser → XmlNode → DefinitionResolver → *Def → Plugin
 *   (6 layers, 30+ *Def classes)
 * 
 * NEW (v3.0):
 *   XML → StreamingXmlParser → PluginConfiguration → Plugin
 *   (3 layers, no *Def classes!)
 * </pre>
 * 
 * <h3>How It Works</h3>
 * <pre>{@code
 * // XML:
 * &lt;config&gt;
 *     &lt;http url="http://example.com" method="GET"/&gt;
 * &lt;/config&gt;
 * 
 * // OLD way creates:
 * XmlNode("http") → HttpDef → HttpPlugin
 * 
 * // NEW way creates:
 * PluginConfiguration("http", {url: "...", method: "GET"}) → HttpPlugin directly!
 * }</pre>
 * 
 * <h3>Usage</h3>
 * <pre>{@code
 * PluginRegistry registry = ...;  // injected
 * StreamingXmlParser parser = new StreamingXmlParser(registry);
 * PluginConfigurationTree tree = parser.parseToTree(configSource);
 * 
 * // Execute:
 * PluginConfiguration rootConfig = tree.getConfiguration();
 * Plugin rootPlugin = createPlugin(rootConfig);
 * rootPlugin.execute(context);
 * }</pre>
 * 
 * @author WebHarvest Team
 * @since 3.0.0
 * @see PluginConfigurationTree
 */
public class StreamingXmlParser implements ConfigParser {

    private static final Logger LOG = LoggerFactory.getLogger(StreamingXmlParser.class);
    
    private static final String CORE_NAMESPACE_21 = "http://org.webharvest/schema/2.1/core";
    private static final String CORE_NAMESPACE_10 = "http://org.webharvest/schema/1.0/config";

    /*
     * Runtime configuration XML is untrusted input. Keep limits explicit and
     * independent of provider defaults so a provider/JDK upgrade cannot silently
     * weaken the parser's resource bounds.
     */
    private static final int MAX_CONFIGURATION_CHARACTERS = 5 * 1024 * 1024;
    private static final String JAXP_PROPERTY_PREFIX =
        "http://www.oracle.com/xml/jaxp/properties/";
    

    /**
     * Creates a new streaming XML parser.
     * v2.2.x ULTRA-LEAN: No dependencies needed (ConfigurableResolver removed).
     */
    @com.google.inject.Inject
    public StreamingXmlParser() {
        // v2.2.x ULTRA-LEAN: No dependencies needed
        // this.resolver = resolver;
        LOG.info("StreamingXmlParser initialized");
    }

    /**
     * Parses XML configuration into PluginConfigurationTree.
     * 
     * @param source the configuration source
     * @return the parsed configuration tree
     * @throws ParserException if parsing fails
     */
    public PluginConfigurationTree parseToTree(ConfigSource source) throws ParserException {
        LOG.info("Parsing XML configuration from source type: {}", source.getClass().getName());
        
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setValidating(false);
            factory.setXIncludeAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

            SAXParser parser = factory.newSAXParser();
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            setLimit(parser, "entityExpansionLimit", "1000");
            setLimit(parser, "totalEntitySizeLimit", "1000000");
            setLimit(parser, "maxGeneralEntitySizeLimit", "1000000");
            setLimit(parser, "maxParameterEntitySizeLimit", "1000000");
            setLimit(parser, "maxElementDepth", "256");
            setLimit(parser, "elementAttributeLimit", "256");
            setLimit(parser, "maxXMLNameLimit", "1000");

            XMLReader reader = parser.getXMLReader();
            reader.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
            reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            reader.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            reader.setEntityResolver(new RejectingEntityResolver());

            ConfigurationTreeHandler handler = new ConfigurationTreeHandler();
            try (Reader sourceReader = source.getReader()) {
                InputSource inputSource = new InputSource(
                    new BoundedReader(sourceReader, MAX_CONFIGURATION_CHARACTERS));
                parser.parse(inputSource, handler);
            }

            PluginConfigurationTree tree = handler.getConfigurationTree();
            if (tree == null) {
                throw new SAXException("XML configuration did not produce a root element");
            }
            LOG.info("Parsing completed successfully. Root: {}", tree);

            return tree;

        } catch (SAXException e) {
            throw new ParserException("SAX parsing error: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new ParserException("IO error reading configuration: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new ParserException("Unexpected error during parsing: " + e.getMessage(), e);
        }
    }

    private static void setLimit(final SAXParser parser, final String name,
                                 final String value) throws SAXException {
        parser.setProperty(JAXP_PROPERTY_PREFIX + name, value);
    }

    /**
     * Rejects every external entity resolution request even if a future parser
     * provider regresses one of the feature-level protections.
     */
    private static final class RejectingEntityResolver implements EntityResolver2 {
        @Override
        public InputSource getExternalSubset(final String name, final String baseURI) {
            return null;
        }

        @Override
        public InputSource resolveEntity(final String name, final String publicId,
                                         final String baseURI, final String systemId)
                throws SAXException {
            throw new SAXException("External XML entity resolution is disabled");
        }

        @Override
        public InputSource resolveEntity(final String publicId, final String systemId)
                throws SAXException {
            throw new SAXException("External XML entity resolution is disabled");
        }
    }

    /**
     * Bounds the amount of configuration text accepted by this parser. The
     * extra character read at the boundary distinguishes an exactly-at-limit
     * document from a larger document without buffering the complete input.
     */
    static final class BoundedReader extends FilterReader {
        private final long maximumCharacters;
        private long charactersRead;

        BoundedReader(final Reader reader, final long maximumCharacters) {
            super(reader);
            this.maximumCharacters = maximumCharacters;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) {
                recordCharacters(1);
            }
            return value;
        }

        @Override
        public int read(final char[] buffer, final int offset, final int length)
                throws IOException {
            if (length == 0) {
                return 0;
            }
            long remainingWithProbe = maximumCharacters - charactersRead + 1;
            int permitted = (int) Math.min((long) length, remainingWithProbe);
            int count = super.read(buffer, offset, permitted);
            if (count > 0) {
                recordCharacters(count);
            }
            return count;
        }

        @Override
        public long skip(final long requested) throws IOException {
            if (requested <= 0) {
                return 0;
            }
            char[] buffer = new char[(int) Math.min(8192L, requested)];
            long skipped = 0;
            while (skipped < requested) {
                int count = read(buffer, 0, (int) Math.min((long) buffer.length, requested - skipped));
                if (count < 0) {
                    break;
                }
                if (count == 0) {
                    break;
                }
                skipped += count;
            }
            return skipped;
        }

        private void recordCharacters(final int count) throws IOException {
            charactersRead += count;
            if (charactersRead > maximumCharacters) {
                throw new IOException("XML configuration exceeds the "
                    + maximumCharacters + " character limit");
            }
        }
    }

    /**
     * Legacy method - returns IElementDef for backward compatibility.
     * 
     * @param source the configuration source
     * @return the root element definition
     * @throws ParserException if parsing fails
     * @deprecated Use {@link #parseToTree(ConfigSource)} instead
     */
    // @Override
    // @Deprecated
    // public IElementDef parse(ConfigSource source) throws ParserException {
    //     // v2.2.x ULTRA-LEAN: Use parseToTree() instead
    //     PluginConfigurationTree tree = parseToTree(source);
    //     return new PluginConfigurationTreeElementDefAdapter(tree);
    // }

    /**
     * SAX handler that builds PluginConfigurationTree from XML events.
     */
    private static class ConfigurationTreeHandler extends DefaultHandler {
        
        // REMOVED in v2.2.x - ConfigurableResolver no longer exists
        // private final org.webharvest.definition.ConfigurableResolver resolver;
        private final Stack<PluginConfigurationTree> treeStack;
        private final Stack<StringBuilder> textStack;
        private PluginConfigurationTree rootTree;
        private Locator locator;

        public ConfigurationTreeHandler() {
            // v2.2.x ULTRA-LEAN: resolver removed
            // this.resolver = resolver;
            this.treeStack = new Stack<>();
            this.textStack = new Stack<>();
        }

        @Override
        public void setDocumentLocator(Locator locator) {
            this.locator = locator;
        }

        @Override
        public void startElement(String uri, String localName, String qName, 
                                Attributes attributes) throws SAXException {
            
            LOG.debug("Start element: {} ({})", localName, uri);
            
            // Normalize namespace (handle old 1.0 schema)
            String namespace = normalizeNamespace(uri);
            
            // v2.2.x ULTRA-LEAN: resolver removed, skip ElementInfo lookup
            // Look up element in resolver (for now, using old system)
            // TODO v3.0: Replace with direct PluginRegistry lookup
            // org.webharvest.definition.ElementInfo elementInfo = 
            //     resolver.getElementInfo(localName, namespace);
            org.webharvest.definition.ElementInfo elementInfo = null;
            
            // POC FALLBACK: If element not found in resolver (old *Def system),
            // still create PluginConfiguration (new @CorePlugin system doesn't use resolver)
            if (elementInfo == null && !"config".equals(localName)) {
                LOG.info("Element '{}' not found in resolver (old *Def system) - using fallback for POC", localName);
                // This is OK for POC - we're proving we can parse without *Def!
                // In full v3.0, we'll use PluginRegistry which has all @CorePlugin elements
            }
            
            // Extract attributes into map
            Map<String, String> attributesMap = extractAttributes(attributes, namespace, localName);
            
            // Create plugin configuration directly!
            String configId = generateConfigId(localName);
            PluginConfiguration config = new DefaultPluginConfiguration(
                configId,
                namespace,
                localName,
                attributesMap
            );
            
            // Create tree node
            Class<?> pluginClass = elementInfo != null ? elementInfo.getProcessorClass() : null;
            PluginConfigurationTree tree = new PluginConfigurationTree(
                config,
                localName,
                pluginClass
            );
            
            // Set location for error reporting
            if (locator != null) {
                tree.setLocation(locator.getLineNumber(), locator.getColumnNumber());
            }
            
            // Add to parent or set as root
            if (treeStack.isEmpty()) {
                rootTree = tree;
            } else {
                PluginConfigurationTree parent = treeStack.peek();
                parent.addChild(tree);
            }
            
            treeStack.push(tree);
            textStack.push(new StringBuilder());
        }

        @Override
        public void characters(char[] ch, int start, int length) throws SAXException {
            if (!textStack.isEmpty()) {
                textStack.peek().append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            LOG.debug("End element: {}", localName);
            
            // Get accumulated text content
            String textContent = textStack.pop().toString().trim();
            
            // Get current element
            if (!treeStack.isEmpty()) {
                PluginConfigurationTree current = treeStack.peek();
                PluginConfiguration config = current.getConfiguration();
                
                // If element had text content, add it as a property
                if (!textContent.isEmpty() && config instanceof DefaultPluginConfiguration) {
                    ((DefaultPluginConfiguration) config).setProperty("_textContent", textContent);
                }
                
                // IMPORTANT: Populate children in PluginConfiguration (NEW v2.2.x)
                // This allows PluginBodyExecutor to iterate through config.getChildren()
                if (current.hasChildren() && config instanceof DefaultPluginConfiguration) {
                    java.util.List<PluginConfiguration> childConfigs = new java.util.ArrayList<>();
                    for (PluginConfigurationTree child : current.getChildren()) {
                        childConfigs.add(child.getConfiguration());
                    }
                    ((DefaultPluginConfiguration) config).setChildren(childConfigs);
                    LOG.debug("Populated {} children in PluginConfiguration for element: {}", childConfigs.size(), localName);
                }
            }
            
            treeStack.pop();
        }

        /**
         * Normalizes namespace URI (handles old 1.0 schema aliases).
         */
        private String normalizeNamespace(String uri) {
            if (uri == null || uri.isEmpty()) {
                return CORE_NAMESPACE_10;  // Default to 1.0 for backward compatibility
            }
            if (CORE_NAMESPACE_10.equals(uri) || 
                "http://web-harvest.sourceforge.net/schema/1.0/config".equals(uri)) {
                return CORE_NAMESPACE_10;
            }
            return uri;
        }

        /**
         * Extracts XML attributes and adapts the 1.0 variable-name spelling.
         *
         * @param attributes SAX attributes
         * @param namespace normalized element namespace
         * @param elementName local XML element name
         * @return extracted attributes, including the canonical {@code var} name when applicable
         * @throws SAXException when legacy and canonical variable names conflict
         */
        private Map<String, String> extractAttributes(Attributes attributes, String namespace,
                                                      String elementName) throws SAXException {
            Map<String, String> map = new HashMap<>();
            
            for (int i = 0; i < attributes.getLength(); i++) {
                String attrName = attributes.getLocalName(i);
                String attrValue = attributes.getValue(i);
                
                if (attrName != null && !attrName.isEmpty()) {
                    map.put(attrName, attrValue != null ? attrValue : "");
                }
            }
            
            if (CORE_NAMESPACE_10.equals(namespace)
                    && ("var-def".equals(elementName) || "var".equals(elementName))) {
                String legacyName = map.get("name");
                String canonicalName = map.get("var");
                if (legacyName != null && canonicalName != null
                        && !legacyName.trim().isEmpty() && !canonicalName.trim().isEmpty()
                        && !legacyName.equals(canonicalName)) {
                    throw new SAXException("Conflicting name and var attributes on legacy <"
                        + elementName + "> element");
                }
                if (legacyName != null && !legacyName.trim().isEmpty()
                        && (canonicalName == null || canonicalName.trim().isEmpty())) {
                    map.put("var", legacyName);
                }
            }

            return map;
        }

        /**
         * Generates unique configuration ID.
         */
        private String generateConfigId(String elementName) {
            return elementName + "_" + System.nanoTime();
        }

        /**
         * Gets the parsed configuration tree.
         */
        public PluginConfigurationTree getConfigurationTree() {
            return rootTree;
        }
    }
}

