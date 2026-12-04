package org.webharvest.plugin.metadata;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Semantic constraints and capabilities for a plugin node.
 */
public final class PluginSemantics {

    private final Set<PluginSemanticRole> roles;
    private final boolean canAppearAtRoot;
    private final boolean allowsChildren;
    private final boolean acceptsAnyChild;
    private final boolean explicitlyAcceptsAnyChild;
    private final boolean allowBody;
    private final boolean allowTextContent;
    private final List<String> allowedChildTypes;
    private final List<String> requiredParentTypes;

    /**
     * Creates semantics with a single primary role.
     *
     * @param role plugin semantic role
     * @param canAppearAtRoot whether the plugin may appear at the document root
     * @param allowsChildren whether the plugin may contain child plugins
     * @param acceptsAnyChild whether any child plugin is accepted when children are allowed
     * @param allowBody whether body content is allowed
     * @param allowTextContent whether text content is allowed
     * @param allowedChildTypes explicitly allowed child plugin types, or {@code null} for none
     * @param requiredParentTypes required parent plugin types, or {@code null} for none
     * @throws NullPointerException if {@code role} is {@code null}
     */
    public PluginSemantics(PluginSemanticRole role,
            boolean canAppearAtRoot,
            boolean allowsChildren,
            boolean acceptsAnyChild,
            boolean allowBody,
            boolean allowTextContent,
            List<String> allowedChildTypes,
            List<String> requiredParentTypes) {
        this(EnumSet.of(role), canAppearAtRoot, allowsChildren, acceptsAnyChild, allowBody, allowTextContent, allowedChildTypes, requiredParentTypes);
    }

    /**
     * Creates semantics with one or more roles and inferred any-child acceptance disabled.
     * An empty role set defaults to {@link PluginSemanticRole#LEAF}.
     *
     * @param roles plugin semantic roles, or an empty set to use the leaf role
     * @param canAppearAtRoot whether the plugin may appear at the document root
     * @param allowsChildren whether the plugin may contain child plugins
     * @param acceptsAnyChild whether any child plugin is accepted when children are allowed
     * @param allowBody whether body content is allowed
     * @param allowTextContent whether text content is allowed
     * @param allowedChildTypes explicitly allowed child plugin types, or {@code null} for none
     * @param requiredParentTypes required parent plugin types, or {@code null} for none
     * @throws NullPointerException if {@code roles} is {@code null} or either type list contains {@code null}
     */
    public PluginSemantics(Set<PluginSemanticRole> roles,
            boolean canAppearAtRoot,
            boolean allowsChildren,
            boolean acceptsAnyChild,
            boolean allowBody,
            boolean allowTextContent,
            List<String> allowedChildTypes,
            List<String> requiredParentTypes) {
        this(roles, canAppearAtRoot, allowsChildren, acceptsAnyChild, allowBody, allowTextContent,
                allowedChildTypes, requiredParentTypes, false);
    }

    /**
     * Creates semantics with explicit any-child acceptance metadata.
     * An empty role set defaults to {@link PluginSemanticRole#LEAF}; type lists are defensively copied.
     *
     * @param roles plugin semantic roles, or an empty set to use the leaf role
     * @param canAppearAtRoot whether the plugin may appear at the document root
     * @param allowsChildren whether the plugin may contain child plugins
     * @param acceptsAnyChild whether any child plugin is accepted when children are allowed
     * @param allowBody whether body content is allowed
     * @param allowTextContent whether text content is allowed
     * @param allowedChildTypes explicitly allowed child plugin types, or {@code null} for none
     * @param requiredParentTypes required parent plugin types, or {@code null} for none
     * @param explicitlyAcceptsAnyChild whether arbitrary-child acceptance is explicitly declared;
     *                                   effective only when {@code allowsChildren} is {@code true}
     * @throws NullPointerException if {@code roles} is {@code null} or any supplied collection contains {@code null}
     */
    public PluginSemantics(Set<PluginSemanticRole> roles,
            boolean canAppearAtRoot,
            boolean allowsChildren,
            boolean acceptsAnyChild,
            boolean allowBody,
            boolean allowTextContent,
            List<String> allowedChildTypes,
            List<String> requiredParentTypes,
            boolean explicitlyAcceptsAnyChild) {
        EnumSet<PluginSemanticRole> roleSet = roles.isEmpty()
                ? EnumSet.of(PluginSemanticRole.LEAF)
                : EnumSet.copyOf(roles);
        this.roles = Collections.unmodifiableSet(roleSet);
        this.canAppearAtRoot = canAppearAtRoot;
        this.allowsChildren = allowsChildren;
        this.acceptsAnyChild = allowsChildren && acceptsAnyChild;
        this.explicitlyAcceptsAnyChild = allowsChildren && explicitlyAcceptsAnyChild;
        this.allowBody = allowBody;
        this.allowTextContent = allowTextContent;
        this.allowedChildTypes = allowedChildTypes == null
                ? Collections.emptyList()
                : List.copyOf(allowedChildTypes);
        this.requiredParentTypes = requiredParentTypes == null
                ? Collections.emptyList()
                : List.copyOf(requiredParentTypes);
    }

    /**
     * Returns the immutable set of semantic roles assigned to this plugin.
     *
     * @return plugin semantic roles
     */
    public Set<PluginSemanticRole> getRoles() {
        return roles;
    }

    /**
     * @return first role in the set's iteration order
     * @deprecated Use {@link #getRoles()} or {@link #hasRole(PluginSemanticRole)} instead.
     */
    @Deprecated
    public PluginSemanticRole getRole() {
        return roles.iterator().next();
    }

    /**
     * Reports whether this plugin has the specified semantic role.
     *
     * @param role role to check
     * @return {@code true} if the role is assigned
     */
    public boolean hasRole(PluginSemanticRole role) {
        return roles.contains(role);
    }

    /**
     * Reports whether this plugin may appear at the document root.
     *
     * @return {@code true} when root placement is allowed
     */
    public boolean canAppearAtRoot() {
        return canAppearAtRoot;
    }

    /**
     * Reports whether this plugin may contain child plugins.
     *
     * @return {@code true} when child elements are allowed
     */
    public boolean allowsChildren() {
        return allowsChildren;
    }

    /**
     * Reports whether any child plugin is accepted, subject to {@link #allowsChildren()}.
     *
     * @return {@code true} when arbitrary children are accepted
     */
    public boolean acceptsAnyChild() {
        return acceptsAnyChild;
    }

    /**
     * Reports explicit any-child acceptance, excluding legacy {@link PluginSemanticRole#BODY_EVALUATOR} inference.
     *
     * @return {@code true} only when arbitrary-child acceptance was explicitly declared and children are allowed
     */
    public boolean explicitlyAcceptsAnyChild() {
        return explicitlyAcceptsAnyChild;
    }

    /**
     * Reports whether body content is allowed for this plugin.
     *
     * @return {@code true} when body content is allowed
     */
    public boolean allowsBody() {
        return allowBody;
    }

    /**
     * Reports whether direct text content is allowed for this plugin.
     *
     * @return {@code true} when text content is allowed
     */
    public boolean allowsTextContent() {
        return allowTextContent;
    }

    /**
     * Returns the immutable list of explicitly allowed child plugin types.
     *
     * @return allowed child type names, or an empty list when none are specified
     */
    public List<String> getAllowedChildTypes() {
        return allowedChildTypes;
    }

    /**
     * Returns the immutable list of required parent plugin types.
     *
     * @return required parent type names, or an empty list when none are specified
     */
    public List<String> getRequiredParentTypes() {
        return requiredParentTypes;
    }
}

