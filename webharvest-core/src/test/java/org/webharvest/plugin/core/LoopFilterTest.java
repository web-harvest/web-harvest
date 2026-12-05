package org.webharvest.plugin.core;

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

}
