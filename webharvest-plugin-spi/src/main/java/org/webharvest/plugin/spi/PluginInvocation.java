package org.webharvest.plugin.spi;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable inputs for one execution of one fresh plugin instance.
 *
 * @param inputs immutable named input values
 */
public record PluginInvocation(Map<String, PluginValue> inputs) {

    /**
     * Validates and defensively copies the supplied invocation inputs.
     *
     * @param inputs source invocation inputs
     */
    public PluginInvocation {
        Objects.requireNonNull(inputs, "inputs");
        inputs = Map.copyOf(inputs);
    }
}
