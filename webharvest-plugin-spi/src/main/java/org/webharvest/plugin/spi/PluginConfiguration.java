package org.webharvest.plugin.spi;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable configuration values supplied to one plugin instance.
 *
 * <p>Schema validation and default application are host responsibilities and
 * happen before instance initialization.</p>
 *
 * @param values immutable named configuration values
 */
public record PluginConfiguration(Map<String, PluginValue> values) {

    /**
     * Validates and defensively copies the supplied configuration values.
     *
     * @param values source configuration values
     */
    public PluginConfiguration {
        Objects.requireNonNull(values, "values");
        values = Map.copyOf(values);
    }
}
