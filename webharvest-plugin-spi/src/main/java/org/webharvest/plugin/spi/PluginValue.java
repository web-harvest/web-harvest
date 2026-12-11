package org.webharvest.plugin.spi;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Closed set of immutable, JDK-only values exchanged through the SPI.
 *
 * <p>Container values are copied on construction. Binary values are copied
 * both on input and output, so a caller cannot mutate a value after it has
 * entered a configuration, invocation or result.</p>
 */
public sealed interface PluginValue
        permits PluginValue.Text, PluginValue.Decimal, PluginValue.Flag,
                PluginValue.Binary, PluginValue.Sequence, PluginValue.Structure {

    /**
     * Immutable text value.
     *
     * @param value non-null text
     */
    record Text(String value) implements PluginValue {
        /**
         * Validates the text value.
         *
         * @param value text content
         */
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * Immutable arbitrary-precision decimal value.
     *
     * @param value non-null decimal
     */
    record Decimal(BigDecimal value) implements PluginValue {
        /**
         * Validates the decimal value.
         *
         * @param value decimal content
         */
        public Decimal {
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * Immutable boolean value.
     *
     * @param value boolean content
     */
    record Flag(boolean value) implements PluginValue {
    }

    /** Binary value with defensive copies at both boundaries. */
    final class Binary implements PluginValue {
        private final byte[] value;

        /**
         * Creates a binary value from a defensive copy.
         *
         * @param value source bytes
         */
        public Binary(byte[] value) {
            this.value = Objects.requireNonNull(value, "value").clone();
        }

        /**
         * Returns a defensive copy of the binary content.
         *
         * @return copied bytes
         */
        public byte[] value() {
            return value.clone();
        }

        /**
         * Compares binary content.
         *
         * @param other object to compare
         * @return true when the other value has identical bytes
         */
        @Override
        public boolean equals(Object other) {
            return other instanceof Binary binary
                    && java.util.Arrays.equals(value, binary.value);
        }

        /**
         * Returns the content-based hash code.
         *
         * @return content hash code
         */
        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(value);
        }

        /**
         * Returns a representation that does not expose binary content.
         *
         * @return binary length description
         */
        @Override
        public String toString() {
            return "Binary[length=" + value.length + "]";
        }
    }

    /**
     * Immutable ordered sequence of values.
     *
     * @param values sequence elements
     */
    record Sequence(List<PluginValue> values) implements PluginValue {
        /**
         * Validates and copies the sequence elements.
         *
         * @param values source elements
         */
        public Sequence {
            Objects.requireNonNull(values, "values");
            values = List.copyOf(values);
        }
    }

    /**
     * Immutable named structure of values.
     *
     * @param fields named fields
     */
    record Structure(Map<String, PluginValue> fields) implements PluginValue {
        /**
         * Validates and copies the named fields.
         *
         * @param fields source fields
         */
        public Structure {
            Objects.requireNonNull(fields, "fields");
            fields = Map.copyOf(fields);
        }
    }
}
