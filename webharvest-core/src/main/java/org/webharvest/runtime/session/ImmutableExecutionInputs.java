/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Explicit, immutable scalar inputs for a child execution.
 *
 * <p>v1 deliberately forbids implicit variable-frame inheritance and rejects
 * live {@code Variable} objects, collections, arrays, secrets and resource
 * references. Callers that need values across an executor hop must supply them
 * here at capture time.</p>
 */
public final class ImmutableExecutionInputs {

    private static final ImmutableExecutionInputs EMPTY = new ImmutableExecutionInputs(Collections.emptyMap());

    private final Map<String, Object> values;

    private ImmutableExecutionInputs(Map<String, Object> values) {
        this.values = values;
    }

    /** Returns an empty input set. */
    public static ImmutableExecutionInputs empty() {
        return EMPTY;
    }

    /** Starts a builder for an immutable input snapshot. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Copies the supplied map after validating every entry. The returned
     * snapshot is independent of later mutations to {@code values}.
     */
    public static ImmutableExecutionInputs of(Map<String, ?> values) {
        if (values == null || values.isEmpty()) {
            return EMPTY;
        }
        Builder builder = builder();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            builder.put(entry.getKey(), entry.getValue());
        }
        return builder.build();
    }

    /** Returns an unmodifiable view of the captured scalar values. */
    public Map<String, Object> asMap() {
        return values;
    }

    /** Returns whether any inputs were captured. */
    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** Builder for {@link ImmutableExecutionInputs}. */
    public static final class Builder {
        private final Map<String, Object> values = new LinkedHashMap<>();

        private Builder() {
        }

        /**
         * Adds one scalar input. Supported types are {@code null},
         * {@link String}, {@link Boolean}, {@link Character} and the standard
         * numeric wrappers including {@link BigInteger} and {@link BigDecimal}.
         */
        public Builder put(String name, Object value) {
            if (name == null || name.trim().isEmpty()) {
                throw new IllegalArgumentException("Input name cannot be null or empty");
            }
            values.put(name, validateValue(value));
            return this;
        }

        /** Builds an immutable snapshot of the accumulated inputs. */
        public ImmutableExecutionInputs build() {
            if (values.isEmpty()) {
                return EMPTY;
            }
            return new ImmutableExecutionInputs(Collections.unmodifiableMap(new LinkedHashMap<>(values)));
        }
    }

    private static Object validateValue(Object value) {
        if (value == null
            || value instanceof String
            || value instanceof Boolean
            || value instanceof Character
            || value instanceof Byte
            || value instanceof Short
            || value instanceof Integer
            || value instanceof Long
            || value instanceof Float
            || value instanceof Double
            || value instanceof BigInteger
            || value instanceof BigDecimal) {
            return value;
        }
        throw new IllegalArgumentException(
            "Immutable execution inputs accept only scalar values; rejected type: "
                + value.getClass().getName());
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ImmutableExecutionInputs)) {
            return false;
        }
        return values.equals(((ImmutableExecutionInputs) other).values);
    }

    @Override
    public int hashCode() {
        return Objects.hash(values);
    }
}
