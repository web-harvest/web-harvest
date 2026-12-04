package org.webharvest.plugin.metadata;

import java.util.Collections;
import java.util.List;

/**
 * Presentation hints for grouping a plugin in the UI, selecting its icon, and
 * describing it with searchable tags.
 *
 * <p>The palette group and icon are retained as supplied. Tags are stored in an
 * immutable defensive copy; a {@code null} tags list is normalized to empty.</p>
 */
public final class PluginUIHints {

    private final String paletteGroup;
    private final String icon;
    private final List<String> tags;

    /**
     * Creates UI hints for a plugin.
     *
     * @param paletteGroup palette group label, or {@code null} when not supplied
     * @param icon icon identifier, or {@code null} when not supplied
     * @param tags searchable or descriptive tags, or {@code null} for none
     * @throws NullPointerException if {@code tags} contains {@code null}
     */
    public PluginUIHints(String paletteGroup, String icon, List<String> tags) {
        this.paletteGroup = paletteGroup;
        this.icon = icon;
        this.tags = tags == null ? Collections.emptyList() : List.copyOf(tags);
    }

    /**
     * Returns the palette group assigned to the plugin.
     *
     * @return palette group label, or {@code null} when none was supplied
     */
    public String getPaletteGroup() {
        return paletteGroup;
    }

    /**
     * Returns the icon identifier assigned to the plugin.
     *
     * @return icon identifier, or {@code null} when none was supplied
     */
    public String getIcon() {
        return icon;
    }

    /**
     * Returns the tags associated with the plugin.
     *
     * @return immutable list of tags, empty when none were supplied
     */
    public List<String> getTags() {
        return tags;
    }
}
