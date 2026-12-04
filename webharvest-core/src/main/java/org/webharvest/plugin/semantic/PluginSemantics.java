package org.webharvest.plugin.semantic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable semantic descriptor describing how a plugin behaves in the
 * configuration tree.
 */
public final class PluginSemantics {

    /**
     * Default semantics for a plugin with no declared metadata: an executable
     * leaf with no child or parent constraints, text content or execution context.
     */
    public static final PluginSemantics DEFAULT = PluginSemantics.builder().build();

    private final Set<PluginNodeRole> roles;
    private final boolean allowsChildPlugins;
    private final boolean allowsTextContent;
    private final boolean providesExecutionContext;
    private final boolean executable;
    private final boolean allowsAnyChild;
    private final boolean explicitlyAcceptsAnyChild;
    private final Set<String> allowedChildElements;
    private final Set<String> requiredParentElements;

    private PluginSemantics(Builder builder) {
        this.roles = Collections.unmodifiableSet(EnumSet.copyOf(builder.roles));
        this.allowsChildPlugins = builder.allowsChildPlugins;
        this.allowsTextContent = builder.allowsTextContent;
        this.providesExecutionContext = builder.providesExecutionContext;
        this.executable = builder.executable;
        this.allowsAnyChild = builder.allowsAnyChild;
        this.explicitlyAcceptsAnyChild = builder.explicitlyAcceptsAnyChild;
        this.allowedChildElements = Collections.unmodifiableSet(
            new LinkedHashSet<>(builder.allowedChildElements));
        this.requiredParentElements = Collections.unmodifiableSet(
            new LinkedHashSet<>(builder.requiredParentElements));
    }

    /**
     * Creates a builder with the default semantic flags.
     *
     * @return new mutable builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns an immutable view of all semantic roles assigned to this plugin.
     *
     * @return unmodifiable set of assigned roles; never empty
     */
    public Set<PluginNodeRole> getRoles() {
        return roles;
    }

    /**
     * Returns the first role in the assigned role set.
     *
     * @return first assigned role
     * @deprecated Use {@link #getRoles()} or {@link #hasRole(PluginNodeRole)} instead.
     */
    @Deprecated
    public PluginNodeRole getRole() {
        return roles.iterator().next();
    }

    /**
     * Reports whether the descriptor contains the specified semantic role.
     *
     * @param role role to test
     * @return {@code true} when the role is assigned
     */
    public boolean hasRole(PluginNodeRole role) {
        return roles.contains(role);
    }

    /**
     * Reports whether child plugin elements are allowed.
     *
     * @return {@code true} when child plugins are allowed
     */
    public boolean allowsChildPlugins() {
        return allowsChildPlugins;
    }

    /**
     * Reports whether text content is allowed in the plugin element.
     *
     * @return {@code true} when text content is allowed
     */
    public boolean allowsTextContent() {
        return allowsTextContent;
    }

    /**
     * Reports whether the plugin establishes an execution context for nested processors.
     *
     * @return {@code true} when the plugin provides an execution context
     */
    public boolean providesExecutionContext() {
        return providesExecutionContext;
    }

    /**
     * Reports whether the plugin itself is an executable operation.
     *
     * @return {@code true} when the plugin is executable
     */
    public boolean isExecutable() {
        return executable;
    }

    /**
     * Reports whether arbitrary child plugin elements are allowed rather than only a declared allow-list.
     *
     * @return {@code true} when any child plugin is allowed
     */
    public boolean allowsAnyChild() {
        return allowsAnyChild;
    }

    /** True only for an explicit VisualPluginMetadata declaration, not a body-role heuristic. */
    /**
     * Reports whether arbitrary children were explicitly accepted by visual metadata rather than inferred from a body-evaluator role.
     *
     * @return {@code true} only for an explicit visual-metadata declaration
     */
    public boolean explicitlyAcceptsAnyChild() {
        return explicitlyAcceptsAnyChild;
    }

    /**
     * Returns the allowed child element local names.
     *
     * @return unmodifiable lower-case local-name set; empty when no allow-list is declared
     */
    public Set<String> getAllowedChildElements() {
        return allowedChildElements;
    }

    /**
     * Returns the required parent element local names.
     *
     * @return unmodifiable lower-case local-name set; empty when no concrete parent name is declared
     */
    public Set<String> getRequiredParentElements() {
        return requiredParentElements;
    }

    /**
     * Reports whether at least one concrete required parent element name is present.
     *
     * @return {@code true} when {@link #getRequiredParentElements()} is non-empty
     */
    public boolean requiresParent() {
        return !requiredParentElements.isEmpty();
    }

    /**
     * Projects this descriptor into the metadata map representation.
     *
     * @return new insertion-ordered map containing role, capability and relationship fields
     */
    public java.util.Map<String, Object> toMap() {
        java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("roles", new ArrayList<>(roles));
        map.put("role", roles.iterator().next().name());
        map.put("allowsChildPlugins", allowsChildPlugins);
        map.put("allowsTextContent", allowsTextContent);
        map.put("providesExecutionContext", providesExecutionContext);
        map.put("executable", executable);
        map.put("allowsAnyChild", allowsAnyChild);
        map.put("explicitlyAcceptsAnyChild", explicitlyAcceptsAnyChild);
        map.put("allowedChildElements", allowedChildElements);
        map.put("requiredParentElements", requiredParentElements);
        return map;
    }

    /**
     * Builder for {@link PluginSemantics}.
     */
    public static final class Builder {

        private final EnumSet<PluginNodeRole> roles = EnumSet.noneOf(PluginNodeRole.class);
        private boolean allowsChildPlugins = false;
        private boolean allowsTextContent = false;
        private boolean providesExecutionContext = false;
        private boolean executable = true;
        private boolean allowsAnyChild = false;
        private boolean explicitlyAcceptsAnyChild = false;
        private final Set<String> allowedChildElements = new LinkedHashSet<>();
        private final Set<String> requiredParentElements = new LinkedHashSet<>();

        private Builder() {
        }

        /**
         * Replaces the current role set with the specified role.
         *
         * @param role role to assign; must not be {@code null}
         * @return this builder
         */
        public Builder role(PluginNodeRole role) {
            Objects.requireNonNull(role, "role");
            this.roles.clear();
            this.roles.add(role);
            return this;
        }

        /**
         * Adds a role without removing roles already assigned.
         *
         * @param role role to add; must not be {@code null}
         * @return this builder
         */
        public Builder addRole(PluginNodeRole role) {
            Objects.requireNonNull(role, "role");
            this.roles.add(role);
            return this;
        }

        /**
         * Adds every role in the supplied set.
         *
         * <p>A {@code null} or empty set is ignored.
         *
         * @param roles roles to add
         * @return this builder
         */
        public Builder addRoles(Set<PluginNodeRole> roles) {
            if (roles != null && !roles.isEmpty()) {
                roles.forEach(this::addRole);
            }
            return this;
        }

        /**
         * Sets whether child plugin elements are allowed.
         *
         * <p>Disabling children also clears the arbitrary-child flag and allow-list.
         *
         * @param allowsChildPlugins whether child plugins are allowed
         * @return this builder
         */
        public Builder allowsChildPlugins(boolean allowsChildPlugins) {
            this.allowsChildPlugins = allowsChildPlugins;
            if (!allowsChildPlugins) {
                this.allowsAnyChild = false;
                this.allowedChildElements.clear();
            }
            return this;
        }

        /**
         * Sets whether text content is allowed in the plugin element.
         *
         * @param allowsTextContent whether text content is allowed
         * @return this builder
         */
        public Builder allowsTextContent(boolean allowsTextContent) {
            this.allowsTextContent = allowsTextContent;
            return this;
        }

        /**
         * Sets whether the plugin establishes an execution context for nested processors.
         *
         * @param providesExecutionContext whether the plugin provides an execution context
         * @return this builder
         */
        public Builder providesExecutionContext(boolean providesExecutionContext) {
            this.providesExecutionContext = providesExecutionContext;
            return this;
        }

        /**
         * Sets whether the plugin itself is executable.
         *
         * @param executable whether the plugin is executable
         * @return this builder
         */
        public Builder executable(boolean executable) {
            this.executable = executable;
            return this;
        }

        /**
         * Sets whether visual metadata explicitly accepts arbitrary child plugins.
         *
         * @param explicitlyAcceptsAnyChild whether arbitrary children are explicitly accepted
         * @return this builder
         */
        public Builder explicitlyAcceptsAnyChild(boolean explicitlyAcceptsAnyChild) {
            this.explicitlyAcceptsAnyChild = explicitlyAcceptsAnyChild;
            return this;
        }

        /**
         * Sets whether any child plugin is allowed.
         *
         * <p>Enabling this flag also enables child plugins and clears the allow-list.
         *
         * @param allowsAnyChild whether arbitrary child plugins are allowed
         * @return this builder
         */
        public Builder allowsAnyChild(boolean allowsAnyChild) {
            this.allowsAnyChild = allowsAnyChild;
            if (allowsAnyChild) {
                this.allowsChildPlugins = true;
                this.allowedChildElements.clear();
            }
            return this;
        }

        /**
         * Adds an allowed child element local name.
         *
         * <p>Non-empty names are normalized with {@link Locale#ROOT} and enable
         * child plugins. Null and empty names are ignored.
         *
         * @param elementName child element local name
         * @return this builder
         */
        public Builder addAllowedChild(String elementName) {
            if (elementName != null && !elementName.isEmpty()) {
                this.allowedChildElements.add(elementName.toLowerCase(Locale.ROOT));
                this.allowsChildPlugins = true;
            }
            return this;
        }

        /**
         * Adds all supplied allowed child element names.
         *
         * @param elementNames child element local names; {@code null} is ignored
         * @return this builder
         */
        public Builder allowedChildElements(String[] elementNames) {
            if (elementNames != null) {
                for (String name : elementNames) {
                    addAllowedChild(name);
                }
            }
            return this;
        }

        /**
         * Adds a required parent element local name.
         *
         * <p>Non-empty names are normalized with {@link Locale#ROOT}; null and
         * empty names are ignored.
         *
         * @param elementName required parent local name
         * @return this builder
         */
        public Builder addRequiredParent(String elementName) {
            if (elementName != null && !elementName.isEmpty()) {
                this.requiredParentElements.add(elementName.toLowerCase(Locale.ROOT));
            }
            return this;
        }

        /**
         * Adds all supplied required parent element names.
         *
         * @param elementNames required parent local names; {@code null} is ignored
         * @return this builder
         */
        public Builder requiredParentElements(String[] elementNames) {
            if (elementNames != null) {
                for (String name : elementNames) {
                    addRequiredParent(name);
                }
            }
            return this;
        }

        /**
         * Builds an immutable semantic descriptor.
         *
         * <p>If no role was assigned, {@link PluginNodeRole#LEAF} is added. When
         * child plugins are disabled, the allow-list and arbitrary-child flag are
         * cleared before the descriptor is created.
         *
         * @return immutable plugin semantics
         */
        public PluginSemantics build() {
            if (roles.isEmpty()) {
                roles.add(PluginNodeRole.LEAF);
            }
            if (!allowsChildPlugins) {
                allowedChildElements.clear();
                allowsAnyChild = false;
            }
            return new PluginSemantics(this);
        }
    }
}

