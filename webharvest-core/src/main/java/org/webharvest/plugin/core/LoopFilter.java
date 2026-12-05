/*
 * Copyright (c) 2006-2026 Web-Harvest contributors.
 */
package org.webharvest.plugin.core;

import net.sf.saxon.Configuration;
import net.sf.saxon.om.NodeInfo;
import net.sf.saxon.query.DynamicQueryContext;
import net.sf.saxon.query.StaticQueryContext;
import net.sf.saxon.query.XQueryExpression;
import net.sf.saxon.trans.XPathException;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.XmlNodeWrapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Applies explicit filters to an already-resolved Loop source.
 *
 * <p>Each retained item carries its original source position so filtering does not
 * renumber the public Loop index.</p>
 */
final class LoopFilter {

    private static final String UNIQUE = "unique";
    private static final String XPATH_PREFIX = "xpath:";

    private LoopFilter() {
    }

    /**
     * Validates the filter grammar and compiles XPath predicates before source execution.
     *
     * @param configuredFilter configured filter attribute, or blank for no filtering
     */
    static void validate(String configuredFilter) {
        String filter = configuredFilter == null ? "" : configuredFilter.trim();
        if (filter.isEmpty() || UNIQUE.equals(filter)) {
            return;
        }
        if (!filter.startsWith(XPATH_PREFIX)) {
            throw invalidFilter(configuredFilter, "supported values are unique and xpath:<predicate>");
        }
        String predicate = filter.substring(XPATH_PREFIX.length()).trim();
        if (predicate.isEmpty()) {
            throw invalidFilter(configuredFilter, "XPath predicate must not be empty");
        }
        compileXPath(predicate, new Configuration());
    }

    /**
     * Applies the validated filter without changing source order or source positions.
     *
     * @param configuredFilter configured filter attribute, or blank for no filtering
     * @param sourceItems source items resolved by LoopInputSourceResolver
     * @return retained items with their original source indexes
     * @throws InterruptedException when XPath filtering is interrupted
     */
    static List<FilteredItem> apply(String configuredFilter, List<Variable> sourceItems)
            throws InterruptedException {
        validate(configuredFilter);
        String filter = configuredFilter == null ? "" : configuredFilter.trim();
        if (filter.isEmpty()) {
            return indexed(sourceItems);
        }
        if (UNIQUE.equals(filter)) {
            return unique(sourceItems);
        }
        if (filter.startsWith(XPATH_PREFIX)) {
            return xpath(filter.substring(XPATH_PREFIX.length()).trim(), sourceItems);
        }
        throw invalidFilter(configuredFilter,
            "supported values are 'unique' and 'xpath:<predicate>'");
    }

    private static List<FilteredItem> indexed(List<Variable> sourceItems) {
        List<FilteredItem> result = new ArrayList<>();
        for (int i = 0; i < sourceItems.size(); i++) {
            result.add(new FilteredItem(sourceItems.get(i), i));
        }
        return result;
    }

    private static List<FilteredItem> unique(List<Variable> sourceItems) {
        List<FilteredItem> result = new ArrayList<>();
        for (int i = 0; i < sourceItems.size(); i++) {
            Variable candidate = sourceItems.get(i);
            boolean duplicate = false;
            for (FilteredItem existing : result) {
                if (sameValue(existing.getItem(), candidate)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                result.add(new FilteredItem(candidate, i));
            }
        }
        return result;
    }

    private static boolean sameValue(Variable left, Variable right) {
        if (left == right) {
            return true;
        }
        if (!(left instanceof NodeVariable) || !(right instanceof NodeVariable)) {
            return left != null && left.equals(right);
        }

        Object leftValue = ((NodeVariable) left).getWrappedObject();
        Object rightValue = ((NodeVariable) right).getWrappedObject();
        if (leftValue == rightValue) {
            return true;
        }
        if (leftValue instanceof XmlNodeWrapper || rightValue instanceof XmlNodeWrapper) {
            if (!(leftValue instanceof XmlNodeWrapper) || !(rightValue instanceof XmlNodeWrapper)) {
                return false;
            }
            Object leftItem = ((XmlNodeWrapper) leftValue).getItem();
            Object rightItem = ((XmlNodeWrapper) rightValue).getItem();
            return leftItem instanceof NodeInfo && rightItem instanceof NodeInfo
                && ((NodeInfo) leftItem).isSameNodeInfo((NodeInfo) rightItem);
        }
        if (leftValue instanceof Number && rightValue instanceof Number) {
            try {
                return new BigDecimal(leftValue.toString())
                    .compareTo(new BigDecimal(rightValue.toString())) == 0;
            } catch (NumberFormatException ignored) {
                return leftValue.getClass().equals(rightValue.getClass())
                    && Objects.equals(leftValue, rightValue);
            }
        }
        if (leftValue == null || rightValue == null
                || !leftValue.getClass().equals(rightValue.getClass())) {
            return false;
        }
        return Objects.equals(leftValue, rightValue);
    }

    private static XQueryExpression compileXPath(String predicate, Configuration saxonConfiguration) {
        StaticQueryContext staticContext = new StaticQueryContext(saxonConfiguration);
        try {
            return staticContext.compileQuery(
                "boolean(self::node()[" + stripOuterBrackets(predicate) + "])");
        } catch (XPathException exception) {
            throw new IllegalArgumentException("Invalid Loop XPath filter predicate: "
                + predicate, exception);
        }
    }

    private static List<FilteredItem> xpath(String predicate, List<Variable> sourceItems)
            throws InterruptedException {
        List<FilteredItem> result = new ArrayList<>();
        Map<Configuration, XQueryExpression> expressionsByConfiguration = new HashMap<>();

        for (int i = 0; i < sourceItems.size(); i++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Loop XPath filtering interrupted");
            }
            Variable sourceItem = sourceItems.get(i);
            if (!(sourceItem instanceof NodeVariable)
                    || !(((NodeVariable) sourceItem).getWrappedObject() instanceof XmlNodeWrapper)) {
                throw new IllegalArgumentException("Loop filter '" + XPATH_PREFIX + predicate
                    + "' requires XML node items; item at source index " + i
                    + " is not an XML node");
            }

            Object wrappedItem = ((XmlNodeWrapper) ((NodeVariable) sourceItem)
                .getWrappedObject()).getItem();
            if (!(wrappedItem instanceof NodeInfo)) {
                throw new IllegalArgumentException("Loop filter '" + XPATH_PREFIX + predicate
                    + "' requires Saxon XML nodes; item at source index " + i
                    + " is not a Saxon node");
            }
            NodeInfo contextItem = (NodeInfo) wrappedItem;
            Configuration saxonConfiguration = contextItem.getConfiguration();
            XQueryExpression expression = expressionsByConfiguration.get(saxonConfiguration);
            if (expression == null) {
                expression = compileXPath(predicate, saxonConfiguration);
                expressionsByConfiguration.put(saxonConfiguration, expression);
            }

            DynamicQueryContext dynamicContext = new DynamicQueryContext(saxonConfiguration);
            dynamicContext.setContextItem(contextItem);
            try {
                Object evaluated = expression.evaluateSingle(dynamicContext);
                if (evaluated != null && Boolean.parseBoolean(evaluated.toString())) {
                    result.add(new FilteredItem(sourceItem, i));
                }
            } catch (XPathException exception) {
                throw new IllegalArgumentException("Could not evaluate Loop XPath filter predicate: "
                    + predicate, exception);
            }
        }
        return result;
    }

    private static String stripOuterBrackets(String predicate) {
        String trimmed = predicate.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static IllegalArgumentException invalidFilter(String filter, String reason) {
        return new IllegalArgumentException("Invalid Loop filter '" + filter + "': " + reason);
    }

    /** One retained source item and its pre-filter position. */
    static final class FilteredItem {
        private final Variable item;
        private final int sourceIndex;

        private FilteredItem(Variable item, int sourceIndex) {
            this.item = item;
            this.sourceIndex = sourceIndex;
        }

        Variable getItem() {
            return item;
        }

        int getSourceIndex() {
            return sourceIndex;
        }
    }
}
