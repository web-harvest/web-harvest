/*
 * Copyright (c) 2006-2026 Web-Harvest contributors.
 */
package org.webharvest.plugin.core;

import net.sf.saxon.Configuration;
import net.sf.saxon.om.Item;
import net.sf.saxon.query.DynamicQueryContext;
import net.sf.saxon.query.StaticQueryContext;
import net.sf.saxon.query.XQueryExpression;
import net.sf.saxon.trans.XPathException;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.XmlNodeWrapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Applies the explicitly supported filters to an already-resolved Loop source.
 *
 * <p>Filtering is deliberately independent of source resolution so that item types,
 * source order and original indexes remain available to the iteration engine.</p>
 */
final class LoopFilter {

    private static final String UNIQUE = "unique";
    private static final String XPATH_PREFIX = "xpath:";

    private LoopFilter() {
    }

    /**
     * Validates and applies a configured filter to source items.
     *
     * @param configuredFilter configured filter attribute, or blank for no filtering
     * @param sourceItems source items in their original order
     * @return filtered items, preserving the original order
     * @throws InterruptedException when the current thread is interrupted
     */
    static List<Variable> apply(String configuredFilter, List<Variable> sourceItems)
            throws InterruptedException {
        if (configuredFilter == null || configuredFilter.isBlank()) {
            return sourceItems;
        }

        String filter = configuredFilter.trim();
        if (UNIQUE.equals(filter)) {
            return unique(sourceItems);
        }
        if (filter.startsWith(XPATH_PREFIX)) {
            String predicate = filter.substring(XPATH_PREFIX.length()).trim();
            if (predicate.isEmpty()) {
                throw invalidFilter(configuredFilter, "XPath predicate must not be empty");
            }
            return xpath(predicate, sourceItems);
        }
        throw invalidFilter(configuredFilter,
            "supported values are 'unique' and 'xpath:<predicate>'");
    }

    private static List<Variable> unique(List<Variable> sourceItems) {
        List<Variable> result = new ArrayList<>();
        for (Variable candidate : sourceItems) {
            boolean duplicate = false;
            for (Variable existing : result) {
                if (sameValue(existing, candidate)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                result.add(candidate);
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
            return leftValue instanceof XmlNodeWrapper && rightValue instanceof XmlNodeWrapper
                && ((XmlNodeWrapper) leftValue).getItem()
                    == ((XmlNodeWrapper) rightValue).getItem();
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

    private static List<Variable> xpath(String predicate, List<Variable> sourceItems)
            throws InterruptedException {
        List<Variable> result = new ArrayList<>();
        Configuration saxonConfiguration = new Configuration();
        StaticQueryContext staticContext = new StaticQueryContext(saxonConfiguration);
        final XQueryExpression expression;
        try {
            expression = staticContext.compileQuery(
                "boolean(self::node()[" + stripOuterBrackets(predicate) + "])");
        } catch (XPathException exception) {
            throw new IllegalArgumentException("Invalid Loop XPath filter predicate: "
                + predicate, exception);
        }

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

            Item contextItem = ((XmlNodeWrapper) ((NodeVariable) sourceItem)
                .getWrappedObject()).getItem();
            DynamicQueryContext dynamicContext = new DynamicQueryContext(saxonConfiguration);
            dynamicContext.setContextItem(contextItem);
            try {
                Item evaluated = expression.evaluateSingle(dynamicContext);
                if (evaluated != null && "true".equals(evaluated.getStringValue())) {
                    result.add(sourceItem);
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
}
