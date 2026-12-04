package org.webharvest.plugin.metadata;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Utility for extracting plugin metadata from XML Schema Definition (XSD) documents.
 *
 * <p>The parser reads named {@code xs:element} declarations found under the schema root and projects their inline
 * documentation, attribute declarations, child element names/references, and
 * body/mixed-content indicators into metadata value objects. It does not resolve
 * external schemas or expand external entities, and it does not fully resolve
 * named complex types or model-group references.</p>
 *
 * <p>This is a compatibility and inspection utility for schemas that supplement
 * incomplete {@link org.webharvest.plugin.PluginConfigurationSchema} metadata. Normal plugin metadata
 * is generated dynamically from plugin classes.</p>
 *
 * @author WebHarvest Team
 * @since 2.3.0
 */
public final class XSDMetadataParser {
    
    private static final Logger LOG = LoggerFactory.getLogger(XSDMetadataParser.class);
    
    private static final String XS_NAMESPACE = "http://www.w3.org/2001/XMLSchema";
    private static final String XS_PREFIX = "xs";
    
    private XSDMetadataParser() {
        // Utility class
    }
    
    /**
     * Parses a classpath XSD resource and extracts metadata for its named elements.
     *
     * <p>The resource stream is opened and closed by this method. A missing resource,
     * an invalid schema, or another parsing failure is logged and produces an empty
     * map rather than propagating the exception. A successfully parsed result is
     * unmodifiable.</p>
     *
     * @param xsdResourcePath classpath resource path, normally absolute (for example, {@code "/config.xsd"})
     * @return unmodifiable map of element names to metadata, or an empty map when the resource cannot be parsed
     */
    public static Map<String, XSDElementMetadata> parseXSD(String xsdResourcePath) {
        try (InputStream is = XSDMetadataParser.class.getResourceAsStream(xsdResourcePath)) {
            if (is == null) {
                LOG.warn("XSD resource not found: {}", xsdResourcePath);
                return Collections.emptyMap();
            }
            return parseXSD(is);
        } catch (Exception e) {
            LOG.warn("Failed to parse XSD file {}: {}", xsdResourcePath, e.getMessage());
            return Collections.emptyMap();
        }
    }
    
    /**
     * Parses XSD content from a caller-supplied input stream.
     *
     * <p>The stream is not closed by this method; ownership remains with the caller.
     * Parsing is namespace-aware and configured to reject DTD declarations and
     * external DTD/schema access. If the active JAXP provider cannot apply the
     * required security settings, or parsing otherwise fails, the failure is
     * logged and an empty map is returned. A successfully parsed result is
     * unmodifiable.</p>
     *
     * @param is input stream containing XSD content; the caller remains responsible for closing it
     * @return unmodifiable map of element names to metadata, or an empty map when parsing fails
     */
    public static Map<String, XSDElementMetadata> parseXSD(InputStream is) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);

            // XSD metadata is read-only input, not a reason to resolve external resources.
            // Fail closed if the active JAXP provider cannot enforce these restrictions.
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(is);
            
            return parseSchema(doc);
            
        } catch (Exception e) {
            LOG.warn("Failed to parse XSD from InputStream: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }
    
    /**
     * Parses schema document and extracts element metadata.
     */
    private static Map<String, XSDElementMetadata> parseSchema(Document doc) {
        Map<String, XSDElementMetadata> elements = new LinkedHashMap<>();
        
        Element schema = doc.getDocumentElement();
        if (!"schema".equals(schema.getLocalName())) {
            LOG.warn("Root element is not 'schema'");
            return Collections.emptyMap();
        }
        
        // Find all xs:element nodes
        NodeList elementNodes = schema.getElementsByTagNameNS(XS_NAMESPACE, "element");
        
        for (int i = 0; i < elementNodes.getLength(); i++) {
            Element elementNode = (Element) elementNodes.item(i);
            String elementName = elementNode.getAttribute("name");
            
            if (elementName == null || elementName.isEmpty()) {
                continue;
            }
            
            XSDElementMetadata metadata = parseElement(elementNode);
            if (metadata != null) {
                elements.put(elementName, metadata);
            }
        }
        
        LOG.debug("Parsed {} elements from XSD", elements.size());
        return Collections.unmodifiableMap(elements);
    }
    
    /**
     * Parses a single element definition.
     */
    private static XSDElementMetadata parseElement(Element elementNode) {
        String elementName = elementNode.getAttribute("name");
        
        // Extract documentation
        String documentation = extractDocumentation(elementNode);
        
        // Extract type reference
        String typeRef = elementNode.getAttribute("type");
        
        // Find complexType or get attributes from type
        List<XSDAttributeMetadata> attributes = new ArrayList<>();
        List<String> childElements = new ArrayList<>();
        boolean allowsBody = false;
        boolean mixedContent = false;
        
        // Check for complexType directly in element
        NodeList complexTypes = elementNode.getElementsByTagNameNS(XS_NAMESPACE, "complexType");
        if (complexTypes.getLength() > 0) {
            Element complexType = (Element) complexTypes.item(0);
            parseComplexType(complexType, attributes, childElements, allowsBody, mixedContent);
            mixedContent = complexType.hasAttribute("mixed") && 
                "true".equals(complexType.getAttribute("mixed"));
        }
        
        // Attributes nested in an inline complexType were already collected by parseComplexType.
        // Do not traverse the element subtree again: that would append every attribute twice.

        // Check for mixed content (allows text)
        if (mixedContent || hasMixedContent(elementNode)) {
            allowsBody = true;
        }
        
        // Check for child elements (groups, sequences, choices)
        if (hasChildElements(elementNode)) {
            allowsBody = true;
        }
        
        return new XSDElementMetadata(elementName, documentation, attributes, childElements, allowsBody, mixedContent);
    }
    
    /**
     * Parses complexType element.
     */
    private static void parseComplexType(Element complexType, 
                                         List<XSDAttributeMetadata> attributes,
                                         List<String> childElements,
                                         boolean allowsBody,
                                         boolean mixedContent) {
        // Extract attributes
        NodeList attrNodes = complexType.getElementsByTagNameNS(XS_NAMESPACE, "attribute");
        for (int i = 0; i < attrNodes.getLength(); i++) {
            Element attrNode = (Element) attrNodes.item(i);
            XSDAttributeMetadata attr = parseAttribute(attrNode);
            if (attr != null) {
                attributes.add(attr);
            }
        }
        
        // Check for mixed content
        if (complexType.hasAttribute("mixed") && "true".equals(complexType.getAttribute("mixed"))) {
            mixedContent = true;
            allowsBody = true;
        }
        
        // Extract child elements (from sequence, choice, group, etc.)
        extractChildElements(complexType, childElements);
        
        // If has child elements, allows body
        if (!childElements.isEmpty()) {
            allowsBody = true;
        }
    }
    
    /**
     * Extracts child element names from sequence, choice, group, etc.
     */
    private static void extractChildElements(Element parent, List<String> childElements) {
        // Check for sequence
        NodeList sequences = parent.getElementsByTagNameNS(XS_NAMESPACE, "sequence");
        for (int i = 0; i < sequences.getLength(); i++) {
            extractElementsFromContainer((Element) sequences.item(i), childElements);
        }
        
        // Check for choice
        NodeList choices = parent.getElementsByTagNameNS(XS_NAMESPACE, "choice");
        for (int i = 0; i < choices.getLength(); i++) {
            extractElementsFromContainer((Element) choices.item(i), childElements);
        }
        
        // Check for group reference
        NodeList groups = parent.getElementsByTagNameNS(XS_NAMESPACE, "group");
        for (int i = 0; i < groups.getLength(); i++) {
            Element group = (Element) groups.item(i);
            String ref = group.getAttribute("ref");
            if (ref != null && !ref.isEmpty()) {
                // Group reference - child elements determined by group definition
                // This is a simplified extraction
            }
        }
        
        // Direct element references
        extractElementsFromContainer(parent, childElements);
    }
    
    /**
     * Extracts element names from a container (sequence, choice, etc.).
     */
    private static void extractElementsFromContainer(Element container, List<String> childElements) {
        NodeList elementRefs = container.getElementsByTagNameNS(XS_NAMESPACE, "element");
        for (int i = 0; i < elementRefs.getLength(); i++) {
            Element elemRef = (Element) elementRefs.item(i);
            String name = elemRef.getAttribute("name");
            String ref = elemRef.getAttribute("ref");
            
            if (name != null && !name.isEmpty() && !childElements.contains(name)) {
                childElements.add(name);
            } else if (ref != null && !ref.isEmpty() && !childElements.contains(ref)) {
                childElements.add(ref);
            }
        }
    }
    
    /**
     * Parses an attribute definition.
     */
    private static XSDAttributeMetadata parseAttribute(Element attrNode) {
        String name = attrNode.getAttribute("name");
        if (name == null || name.isEmpty()) {
            return null;
        }
        
        String type = attrNode.getAttribute("type");
        String use = attrNode.getAttribute("use"); // "required", "optional", "prohibited"
        String defaultValue = attrNode.getAttribute("default");
        String documentation = extractDocumentation(attrNode);
        
        boolean required = "required".equals(use);
        
        return new XSDAttributeMetadata(name, type, required, defaultValue, documentation);
    }
    
    /**
     * Extracts documentation from xs:annotation/xs:documentation.
     */
    private static String extractDocumentation(Element element) {
        NodeList annotations = element.getElementsByTagNameNS(XS_NAMESPACE, "annotation");
        if (annotations.getLength() == 0) {
            return null;
        }
        
        Element annotation = (Element) annotations.item(0);
        NodeList docs = annotation.getElementsByTagNameNS(XS_NAMESPACE, "documentation");
        
        if (docs.getLength() > 0) {
            Element doc = (Element) docs.item(0);
            return getTextContent(doc).trim();
        }
        
        return null;
    }
    
    /**
     * Gets text content from an element, including all text nodes.
     */
    private static String getTextContent(Element element) {
        StringBuilder sb = new StringBuilder();
        NodeList children = element.getChildNodes();
        
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.TEXT_NODE) {
                sb.append(child.getNodeValue());
            }
        }
        
        return sb.toString();
    }
    
    /**
     * Checks if element has mixed content (allows text).
     */
    private static boolean hasMixedContent(Element element) {
        NodeList complexTypes = element.getElementsByTagNameNS(XS_NAMESPACE, "complexType");
        for (int i = 0; i < complexTypes.getLength(); i++) {
            Element ct = (Element) complexTypes.item(i);
            if (ct.hasAttribute("mixed") && "true".equals(ct.getAttribute("mixed"))) {
                return true;
            }
        }
        return false;
    }
    
    /**
     * Checks if element has child elements (allows body).
     */
    private static boolean hasChildElements(Element element) {
        NodeList sequences = element.getElementsByTagNameNS(XS_NAMESPACE, "sequence");
        NodeList choices = element.getElementsByTagNameNS(XS_NAMESPACE, "choice");
        NodeList groups = element.getElementsByTagNameNS(XS_NAMESPACE, "group");
        NodeList elements = element.getElementsByTagNameNS(XS_NAMESPACE, "element");
        
        return sequences.getLength() > 0 || 
               choices.getLength() > 0 || 
               groups.getLength() > 0 || 
               elements.getLength() > 0;
    }
    
    /**
     * Metadata value object for one XSD element declaration.
     *
     * <p>The parser records the element name and first available annotation
     * documentation, attribute metadata, extracted child element names/references,
     * and indicators for body and mixed-content support. Attribute and child lists
     * are immutable defensive copies; {@code null} lists are normalized to empty lists.</p>
     */
    public static class XSDElementMetadata {
        private final String elementName;
        private final String documentation;
        private final List<XSDAttributeMetadata> attributes;
        private final List<String> childElements;
        private final boolean allowsBody;
        private final boolean mixedContent;
        
        /**
         * Creates an element metadata snapshot.
         *
         * @param elementName XSD element name
         * @param documentation extracted documentation text, or {@code null} when absent
         * @param attributes attribute metadata to copy, or {@code null} for an empty list
         * @param childElements extracted child element names/references to copy, or {@code null} for an empty list
         * @param allowsBody whether the parser detected body-capable child or mixed-content structure
         * @param mixedContent whether the element's complex type declares mixed content
         * @throws NullPointerException if either supplied list contains {@code null}
         */
        public XSDElementMetadata(String elementName, String documentation,
                                   List<XSDAttributeMetadata> attributes,
                                   List<String> childElements,
                                   boolean allowsBody, boolean mixedContent) {
            this.elementName = elementName;
            this.documentation = documentation;
            this.attributes = attributes != null ? List.copyOf(attributes) : List.of();
            this.childElements = childElements != null ? List.copyOf(childElements) : List.of();
            this.allowsBody = allowsBody;
            this.mixedContent = mixedContent;
        }
        
        /**
         * Returns the element's XSD name.
         *
         * @return element name supplied to the constructor
         */
        public String getElementName() {
            return elementName;
        }
        
        /**
         * Returns the documentation extracted from the element's first XSD documentation annotation.
         *
         * @return trimmed documentation text, {@code null} when no documentation was found, or an empty string
         *         when the documentation element contains no direct text
         */
        public String getDocumentation() {
            return documentation;
        }
        
        /**
         * Returns the immutable attribute metadata list.
         *
         * @return immutable list of parsed attributes, empty when none were supplied
         */
        public List<XSDAttributeMetadata> getAttributes() {
            return attributes;
        }
        
        /**
         * Returns the immutable child element names and reference tokens extracted from the schema.
         *
         * <p>Named model-group references are not expanded into their member elements.</p>
         *
         * @return immutable list of extracted child names/references, empty when none were found
         */
        public List<String> getChildElements() {
            return childElements;
        }
        
        /**
         * Reports whether the parser detected a child-structure or mixed-content construct.
         *
         * @return {@code true} when the element is considered to allow a body
         */
        public boolean allowsBody() {
            return allowsBody;
        }
        
        /**
         * Reports whether the parsed complex type declares {@code mixed="true"}.
         *
         * @return {@code true} when mixed content is declared
         */
        public boolean isMixedContent() {
            return mixedContent;
        }
    }
    
    /**
     * Value object describing one XSD attribute declaration.
     *
     * <p>The values are retained as supplied by the parser; in particular, an
     * absent XSD {@code type}, {@code use}, or {@code default} attribute is represented
     * by the empty string or {@code false} according to the parser's extraction rules.</p>
     */
    public static class XSDAttributeMetadata {
        private final String name;
        private final String type;
        private final boolean required;
        private final String defaultValue;
        private final String documentation;
        
        /**
         * Creates metadata for an XSD attribute.
         *
         * @param name attribute name
         * @param type declared XSD type name, or an empty string when absent
         * @param required whether the XSD {@code use} attribute is {@code "required"}
         * @param defaultValue declared default value, or an empty string when absent
         * @param documentation extracted documentation text, or {@code null} when absent
         */
        public XSDAttributeMetadata(String name, String type, boolean required,
                                   String defaultValue, String documentation) {
            this.name = name;
            this.type = type;
            this.required = required;
            this.defaultValue = defaultValue;
            this.documentation = documentation;
        }
        
        /**
         * Returns the XSD attribute name.
         *
         * @return attribute name supplied to the constructor
         */
        public String getName() {
            return name;
        }
        
        /**
         * Returns the declared XSD type name.
         *
         * @return type name, or an empty string when the declaration has no {@code type} attribute
         */
        public String getType() {
            return type;
        }
        
        /**
         * Reports whether the attribute declaration has {@code use="required"}.
         *
         * @return {@code true} only when the XSD {@code use} value is {@code "required"}
         */
        public boolean isRequired() {
            return required;
        }
        
        /**
         * Returns the default value declared for the attribute.
         *
         * @return default value, or an empty string when the declaration has no {@code default} attribute
         */
        public String getDefaultValue() {
            return defaultValue;
        }
        
        /**
         * Returns the documentation extracted from the attribute's first XSD documentation annotation.
         *
         * @return trimmed documentation text, {@code null} when no documentation was found, or an empty string
         *         when the documentation element contains no direct text
         */
        public String getDocumentation() {
            return documentation;
        }
    }
}

