package org.webharvest.plugin.metadata;

import java.util.Collections;
import java.util.List;

/**
 * Human-readable documentation metadata associated with a plugin.
 *
 * <p>The summary and URL are retained as supplied. Examples are stored in an
 * immutable defensive copy; a {@code null} examples list is normalized to empty.</p>
 */
public final class PluginDocumentation {

    private final String summary;
    private final String url;
    private final List<String> examples;

    /**
     * Creates plugin documentation metadata.
     *
     * @param summary short documentation summary, or {@code null} when not supplied
     * @param url documentation URL, or {@code null} when not supplied
     * @param examples example snippets to retain, or {@code null} for none
     * @throws NullPointerException if {@code examples} contains {@code null}
     */
    public PluginDocumentation(String summary, String url, List<String> examples) {
        this.summary = summary;
        this.url = url;
        this.examples = examples == null ? Collections.emptyList() : List.copyOf(examples);
    }

    /**
     * Returns the short documentation summary.
     *
     * @return summary text, or {@code null} when none was supplied
     */
    public String getSummary() {
        return summary;
    }

    /**
     * Returns the documentation URL.
     *
     * @return URL string, or {@code null} when none was supplied
     */
    public String getUrl() {
        return url;
    }

    /**
     * Returns the example snippets associated with the plugin.
     *
     * @return immutable list of examples, empty when none were supplied
     */
    public List<String> getExamples() {
        return examples;
    }
}
