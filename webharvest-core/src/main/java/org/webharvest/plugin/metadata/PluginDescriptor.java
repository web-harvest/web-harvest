package org.webharvest.plugin.metadata;

import java.util.List;
import java.util.Map;

/**
 * Immutable descriptor that combines a plugin's catalog identity and descriptive metadata
 * with its semantic constraints, UI hints, dependencies, and extension data.
 *
 * <p>Scalar and object fields are retained as supplied. Dependency and extension
 * collections are shallow defensive copies exposed as immutable collections;
 * a {@code null} collection is normalized to an empty one.</p>
 */
public final class PluginDescriptor {

    private final String id;
    private final String elementName;
    private final String displayName;
    private final String origin;
    private final String className;
    private final String category;
    private final String description;
    private final PluginDocumentation documentation;
    private final PluginSemantics semantics;
    private final PluginUIHints uiHints;
    private final List<String> dependencies;
    private final Map<String, Object> extensions;

    /**
     * Creates a plugin descriptor from the supplied catalog metadata.
     *
     * <p>All scalar and object values are stored as supplied, including {@code null}
     * values. Dependencies and extensions are copied; {@code null} collections
     * become empty immutable collections.</p>
     *
     * @param id stable identifier used for this plugin descriptor
     * @param elementName XML element local name used to identify the plugin in configuration
     * @param displayName user-facing plugin name
     * @param origin plugin origin or source label
     * @param className fully qualified plugin implementation class name
     * @param category catalog category for the plugin
     * @param description short plugin description
     * @param documentation detailed plugin documentation, or {@code null} when not supplied
     * @param semantics structural and behavioral semantics, or {@code null} when not supplied
     * @param uiHints user-interface hints, or {@code null} when not supplied
     * @param dependencies plugin dependency identifiers, or {@code null} for none
     * @param extensions additional schema and plugin metadata, or {@code null} for none
     * @throws NullPointerException if {@code dependencies} contains {@code null}, or {@code extensions}
     *         contains a {@code null} key or value
     */
    public PluginDescriptor(String id,
            String elementName,
            String displayName,
            String origin,
            String className,
            String category,
            String description,
            PluginDocumentation documentation,
            PluginSemantics semantics,
            PluginUIHints uiHints,
            List<String> dependencies,
            Map<String, Object> extensions) {
        this.id = id;
        this.elementName = elementName;
        this.displayName = displayName;
        this.origin = origin;
        this.className = className;
        this.category = category;
        this.description = description;
        this.documentation = documentation;
        this.semantics = semantics;
        this.uiHints = uiHints;
        this.dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        this.extensions = extensions == null ? Map.of() : Map.copyOf(extensions);
    }

    /**
     * Returns the stable catalog identifier for this plugin.
     *
     * @return plugin descriptor identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the XML element local name associated with this plugin.
     *
     * @return configuration element name
     */
    public String getElementName() {
        return elementName;
    }

    /**
     * Returns the user-facing name of this plugin.
     *
     * @return display name
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Returns the origin or source label assigned to this plugin.
     *
     * @return plugin origin label
     */
    public String getOrigin() {
        return origin;
    }

    /**
     * Returns the fully qualified implementation class name.
     *
     * @return plugin implementation class name
     */
    public String getClassName() {
        return className;
    }

    /**
     * Returns the catalog category assigned to this plugin.
     *
     * @return plugin category
     */
    public String getCategory() {
        return category;
    }

    /**
     * Returns the short descriptive text associated with this plugin.
     *
     * @return plugin description
     */
    public String getDescription() {
        return description;
    }

    /**
     * Returns the detailed documentation associated with this plugin.
     *
     * @return plugin documentation, or {@code null} when none was supplied
     */
    public PluginDocumentation getDocumentation() {
        return documentation;
    }

    /**
     * Returns the semantic constraints and capabilities associated with this plugin.
     *
     * @return plugin semantics, or {@code null} when none were supplied
     */
    public PluginSemantics getSemantics() {
        return semantics;
    }

    /**
     * Returns the user-interface hints associated with this plugin.
     *
     * @return UI hints, or {@code null} when none were supplied
     */
    public PluginUIHints getUiHints() {
        return uiHints;
    }

    /**
     * Returns the plugin dependency identifiers.
     *
     * @return immutable dependency list, empty when no dependencies were supplied
     */
    public List<String> getDependencies() {
        return dependencies;
    }

    /**
     * Returns additional metadata not represented by the descriptor's dedicated fields.
     *
     * <p>The map is an immutable shallow copy; objects stored as values are not
     * recursively copied or made immutable by this descriptor.</p>
     *
     * @return immutable extension map, empty when no extensions were supplied
     */
    public Map<String, Object> getExtensions() {
        return extensions;
    }
}
