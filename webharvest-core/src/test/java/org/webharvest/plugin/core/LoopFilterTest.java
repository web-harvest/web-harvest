package org.webharvest.plugin.core;

import net.sf.saxon.Configuration;
import net.sf.saxon.om.Item;
import net.sf.saxon.query.DynamicQueryContext;
import net.sf.saxon.query.StaticQueryContext;
import net.sf.saxon.query.XQueryExpression;
import net.sf.saxon.trans.XPathException;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.utils.XmlUtil;

import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Properties;

import org.testng.annotations.Test;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.Arrays;
import java.util.List;

import static org.testng.Assert.*;

/**
 * Tests the supported Loop filter grammar, equality rules and source-index preservation.
 */
public class LoopFilterTest {

    @Test
    public void uniquePreservesFirstOccurrenceAndSourceIndex() throws Exception {
        List<LoopFilter.FilteredItem> filtered = LoopFilter.apply(" unique ",
            Arrays.<Variable>asList(
                new NodeVariable("first"),
                new NodeVariable("second"),
                new NodeVariable("first"),
                new NodeVariable("third")));

        assertEquals(filtered.size(), 3);
        assertEquals(filtered.get(0).getItem().toString(), "first");
        assertEquals(filtered.get(0).getSourceIndex(), 0);
        assertEquals(filtered.get(1).getItem().toString(), "second");
        assertEquals(filtered.get(1).getSourceIndex(), 1);
        assertEquals(filtered.get(2).getItem().toString(), "third");
        assertEquals(filtered.get(2).getSourceIndex(), 3);
    }

    @Test
    public void uniqueUsesExactStringEquality() throws Exception {
        List<LoopFilter.FilteredItem> filtered = LoopFilter.apply("unique",
            Arrays.<Variable>asList(
                new NodeVariable("value"),
                new NodeVariable("Value"),
                new NodeVariable(" value "),
                new NodeVariable("value")));

        assertEquals(filtered.size(), 3);
    }

    @Test
    public void uniqueComparesNumericValuesWithoutStringCoercion() throws Exception {
        List<LoopFilter.FilteredItem> filtered = LoopFilter.apply("unique",
            Arrays.<Variable>asList(
                new NodeVariable(Integer.valueOf(1)),
                new NodeVariable(Long.valueOf(1)),
                new NodeVariable("1")));

        assertEquals(filtered.size(), 2);
        assertEquals(filtered.get(0).getSourceIndex(), 0);
        assertEquals(filtered.get(1).getSourceIndex(), 2);
    }

    @Test
    public void unknownFilterIsRejected() {
        try {
            LoopFilter.apply("distinct", Arrays.<Variable>asList(new NodeVariable("a")));
            fail("Unknown Loop filter must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("unique"));
            assertTrue(expected.getMessage().contains("xpath:"));
        }
    }

    @Test
    public void xpathFilterRejectsNonXmlItems() throws Exception {
        try {
            LoopFilter.apply("xpath:@active",
                Arrays.<Variable>asList(new NodeVariable("plain text")));
            fail("XPath filtering must reject non-XML items");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("requires XML node items"));
            assertTrue(expected.getMessage().contains("source index 0"));
        }
    }

    @Test
    public void emptyFilterPreservesAllItemsAndIndexes() throws Exception {
        List<LoopFilter.FilteredItem> filtered = LoopFilter.apply("  ",
            Arrays.<Variable>asList(new NodeVariable("a"), new NodeVariable("b")));

        assertEquals(filtered.size(), 2);
        assertEquals(filtered.get(0).getSourceIndex(), 0);
        assertEquals(filtered.get(1).getSourceIndex(), 1);
    }
    @Test
    public void invalidFilterIsRejectedDuringConfigurationValidation() {
        try {
            LoopFilter.validate("not-a-filter");
            fail("Unknown Loop filter must fail validation before iteration begins");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Invalid Loop filter"));
        }
    }

    @Test
    public void malformedXPathPredicateIsRejectedBeforeSourceResolution() {
        try {
            LoopFilter.validate("xpath:[");
            fail("Malformed XPath filter must fail before source resolution");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Invalid Loop XPath filter predicate"));
        }
    }

    @Test
    public void xpathPredicateFiltersXmlNodesAndPreservesSourceIndexes() throws Exception {
        ListVariable source = createXmlItems(
            "<root><item active='false'/><item active='true'/><item active='true'/></root>");
        List<Variable> items = new ArrayList<>(source.getList());

        List<LoopFilter.FilteredItem> filtered = LoopFilter.apply("xpath:@active = 'true'", items);

        assertEquals(filtered.size(), 2);
        assertEquals(filtered.get(0).getSourceIndex(), 1);
        assertEquals(filtered.get(1).getSourceIndex(), 2);
        assertSame(filtered.get(0).getItem(), items.get(1));
        assertSame(filtered.get(1).getItem(), items.get(2));
    }

    private ListVariable createXmlItems(String xml) throws XPathException {
        Configuration configuration = new Configuration();
        StaticQueryContext staticContext = new StaticQueryContext(configuration);
        DynamicQueryContext dynamicContext = new DynamicQueryContext(configuration);
        dynamicContext.setContextItem(staticContext.buildDocument(
            new StreamSource(new StringReader(xml))));
        XQueryExpression expression = staticContext.compileQuery("/root/item");
        return XmlUtil.createListOfXmlNodes(expression, dynamicContext);
    }

}
