package org.webharvest.plugin.spi;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable named outputs returned by a plugin invocation.
 *
 * @param outputs immutable output values
 */
public record PluginResult(Map<String, PluginValue> outputs) {

    public PluginResult {
        Objects.requireNonNull(outputs, "outputs");
        outputs = Map.copyOf(outputs);
    }
}
