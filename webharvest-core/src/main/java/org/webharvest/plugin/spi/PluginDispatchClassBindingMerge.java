package org.webharvest.plugin.spi;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.Plugin;

/**
 * Merges plugin-id class bindings without silently overriding built-in or prior bindings.
 */
public final class PluginDispatchClassBindingMerge {

    private PluginDispatchClassBindingMerge() {
    }

    /**
     * Copies {@code base} and merges {@code overlay} entries.
     *
     * @param base existing bindings
     * @param overlay new bindings
     * @return merged immutable map
     * @throws IllegalStateException when an overlay plugin id is already bound to a different class
     */
    public static Map<String, Class<? extends Plugin>> mergeCopy(
            Map<String, Class<? extends Plugin>> base,
            Map<String, Class<? extends Plugin>> overlay) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(overlay, "overlay");
        Map<String, Class<? extends Plugin>> merged = new HashMap<>(base);
        mergeInto(merged, overlay);
        return Map.copyOf(merged);
    }

    /**
     * Adds all overlay bindings into {@code target}.
     *
     * @param target mutable binding map
     * @param overlay new bindings
     * @throws IllegalStateException when a plugin id is already bound to a different class
     */
    public static void mergeInto(
            Map<String, Class<? extends Plugin>> target,
            Map<String, Class<? extends Plugin>> overlay) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(overlay, "overlay");
        for (Map.Entry<String, Class<? extends Plugin>> entry : overlay.entrySet()) {
            Class<? extends Plugin> existing = target.get(entry.getKey());
            if (existing != null && !existing.equals(entry.getValue())) {
                throw new IllegalStateException(
                        "Plugin id binding collision for '"
                                + entry.getKey()
                                + "': "
                                + existing.getName()
                                + " vs "
                                + entry.getValue().getName());
            }
            target.put(entry.getKey(), entry.getValue());
        }
    }
}