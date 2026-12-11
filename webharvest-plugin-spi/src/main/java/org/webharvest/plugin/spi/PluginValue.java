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

    /** Immutable text value. */
    record Text(String value) implements PluginValue {
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    /** Immutable arbitrary-precision decimal value. */
    record Decimal(BigDecimal value) implements PluginValue {
        public Decimal {
            Objects.requireNonNull(value, "value");
        }
    }

    /** Immutable boolean value. */
    record Flag(boolean value) implements PluginValue {
    }

    /** Binary value with defensive copies at both boundaries. */
    final class Binary implements PluginValue {
        private final byte[] value;

        public Binary(byte[] value) {
            this.value = Objects.requireNonNull(value, "value").clone();
        }

        public byte[] value() {
            return value.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Binary binary
                    && java.util.Arrays.equals(value, binary.value);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(value);
        }

        @Override
        public String toString() {
            return "Binary[length=" + value.length + "]";
        }
    }

    /** Immutable ordered sequence of values. */
    record Sequence(List<PluginValue> values) implements PluginValue {
        public Sequence {
            Objects.requireNonNull(values, "values");
            values = List.copyOf(values);
        }
    }

    /** Immutable named structure of values. */
    record Structure(Map<String, PluginValue> fields) implements PluginValue {
        public Structure {
            Objects.requireNonNull(fields, "fields");
            fields = Map.copyOf(fields);
        }
    }
}
