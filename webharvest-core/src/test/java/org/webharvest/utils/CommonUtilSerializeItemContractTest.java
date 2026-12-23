package org.webharvest.utils;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.io.StringReader;
import java.util.Properties;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.stream.StreamSource;

import org.testng.annotations.Test;

import net.sf.saxon.Configuration;
import net.sf.saxon.om.Item;
import net.sf.saxon.om.NodeInfo;
import net.sf.saxon.query.DynamicQueryContext;
import net.sf.saxon.query.StaticQueryContext;
import net.sf.saxon.query.XQueryExpression;
import net.sf.saxon.trans.XPathException;
import net.sf.saxon.value.StringValue;

/**
 * Public compatibility contracts for {@link CommonUtil#serializeItem(Item, Properties)}.
 *
 * <p>These tests characterize existing behavior. They do not change production
 * serialization semantics.</p>
 */
public class CommonUtilSerializeItemContractTest {

    @Test
    public void atomicItemsSerializeToTheirStringValue() throws XPathException {
        Properties properties = new Properties();
        properties.setProperty(OutputKeys.OMIT_XML_DECLARATION, "no");

        assertEquals(CommonUtil.serializeItem(new StringValue("plain-text"), properties), "plain-text");
        assertEquals(CommonUtil.serializeItem(new StringValue(""), properties), "");
    }

    @Test
    public void elementAndDocumentNodesUseDefaultSerializationProperties() throws XPathException {
        NodeInfo document = document("<root><child>value</child></root>");
        NodeInfo element = firstNode(document, "/root");

        String elementXml = CommonUtil.serializeItem(element, new Properties());
        String documentXml = CommonUtil.serializeItem(document, new Properties());

        assertTrue(elementXml.contains("<root>"), "Element serialization must retain the element markup");
        assertTrue(elementXml.contains("<child>value</child>"),
                "Element serialization must retain descendant content");
        assertFalse(elementXml.contains("<?xml"),
                "Default serializeItem properties omit the XML declaration");

        assertTrue(documentXml.contains("<root>"), "Document serialization must retain the document element");
        assertTrue(documentXml.contains("<child>value</child>"),
                "Document serialization must retain descendant content");
        assertFalse(documentXml.contains("<?xml"),
                "Default serializeItem properties omit the XML declaration");
    }

    @Test
    public void callerPropertiesOverrideSerializeItemDefaults() throws XPathException {
        NodeInfo element = firstNode(document("<root><child>value</child></root>"), "/root");
        Properties properties = new Properties();
        properties.setProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        properties.setProperty(OutputKeys.INDENT, "no");

        String xml = CommonUtil.serializeItem(element, properties);

        assertTrue(xml.contains("<?xml"),
                "Caller omit-xml-declaration=no must override the serializeItem default");
        assertTrue(xml.contains("<root>"));
        assertTrue(xml.contains("<child>value</child>"));
    }

    @Test
    public void nonElementNodesSerializeToTheirStringValue() throws XPathException {
        NodeInfo document = document("<root id=\"alpha\"><child>value</child></root>");
        NodeInfo attribute = firstNode(document, "/root/@id");
        NodeInfo text = firstNode(document, "/root/child/text()");

        assertEquals(CommonUtil.serializeItem(attribute, new Properties()), "alpha");
        assertEquals(CommonUtil.serializeItem(text, new Properties()), "value");
    }

    @Test
    public void serializedNodesStripDefaultXhtmlNamespaceDeclarations() throws XPathException {
        NodeInfo element = firstNode(
                document("<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>page</body></html>"),
                "/*");

        String xml = CommonUtil.serializeItem(element, new Properties());

        assertTrue(xml.contains("<html"), "XHTML element serialization must retain the element markup");
        assertTrue(xml.contains("<body>page</body>"), "XHTML element serialization must retain content");
        assertFalse(xml.contains("xmlns=\"http://www.w3.org/1999/xhtml\""),
                "serializeItem currently strips the default XHTML namespace declaration");
    }

    @Test
    public void nullItemIsRejected() throws XPathException {
        try {
            CommonUtil.serializeItem(null, new Properties());
            fail("serializeItem currently rejects a null item");
        } catch (NullPointerException expected) {
            // Existing public behavior: non-node serialization reads item.getStringValue().
        }
    }

    @Test
    public void atomicItemsIgnoreNullOutputProperties() throws XPathException {
        assertEquals(CommonUtil.serializeItem(new StringValue("plain-text"), null), "plain-text");
    }

    @Test
    public void commentAndProcessingInstructionNodesSerializeToTheirStringValue() throws XPathException {
        NodeInfo document = document("<root><!--note--><?target data?></root>");
        NodeInfo comment = firstNode(document, "/root/comment()");
        NodeInfo processingInstruction = firstNode(document, "/root/processing-instruction()");

        assertEquals(CommonUtil.serializeItem(comment, new Properties()), "note");
        assertEquals(CommonUtil.serializeItem(processingInstruction, new Properties()), "data");
    }

    @Test
    public void prefixedXhtmlNamespaceDeclarationsAreRetained() throws XPathException {
        NodeInfo element = firstNode(
                document("<html xmlns:h=\"http://www.w3.org/1999/xhtml\"><h:body>page</h:body></html>"),
                "/*");

        String xml = CommonUtil.serializeItem(element, new Properties());

        assertTrue(xml.contains("xmlns:h=\"http://www.w3.org/1999/xhtml\""),
                "serializeItem currently strips only the default XHTML namespace declaration");
        assertTrue(xml.contains("<h:body>page</h:body>"),
                "Prefixed XHTML serialization must retain the prefixed element markup");
    }

    @Test
    public void nullPropertiesAreRejectedForElementAndDocumentNodes() throws XPathException {
        NodeInfo document = document("<root><child>value</child></root>");
        NodeInfo element = firstNode(document, "/root");

        try {
            CommonUtil.serializeItem(element, null);
            fail("serializeItem currently rejects null properties for element nodes");
        } catch (NullPointerException expected) {
            // Existing public behavior: node serialization copies caller properties into the defaults.
        }

        try {
            CommonUtil.serializeItem(document, null);
            fail("serializeItem currently rejects null properties for document nodes");
        } catch (NullPointerException expected) {
            // Existing public behavior: node serialization copies caller properties into the defaults.
        }
    }

    private static NodeInfo document(String xml) throws XPathException {
        Configuration configuration = new Configuration();
        StaticQueryContext staticContext = new StaticQueryContext(configuration);
        return (NodeInfo) staticContext.buildDocument(new StreamSource(new StringReader(xml)));
    }

    private static NodeInfo firstNode(NodeInfo document, String query) throws XPathException {
        Configuration configuration = document.getConfiguration();
        StaticQueryContext staticContext = new StaticQueryContext(configuration);
        DynamicQueryContext dynamicContext = new DynamicQueryContext(configuration);
        dynamicContext.setContextItem(document);
        XQueryExpression expression = staticContext.compileQuery(query);
        Item item = expression.iterator(dynamicContext).next();
        if (!(item instanceof NodeInfo)) {
            throw new AssertionError("Query did not return a node: " + query);
        }
        return (NodeInfo) item;
    }
}
