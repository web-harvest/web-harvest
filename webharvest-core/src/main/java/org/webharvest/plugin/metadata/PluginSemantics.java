package org.webharvest.plugin.metadata;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable semantic constraints and capabilities associated with a plugin node.
 *
 * <p>The value combines role classifications with root-placement, child, body and
 * text-content constraints. Child and parent type names are retained as supplied
 * by the metadata source; this class does not resolve them to plugin descriptors.</p>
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
     * Creates semantic metadata with one role classification.
     *
     * @param role semantic role assigned to the plugin
     * @param canAppearAtRoot whether the plugin may appear at the document root
     * @param allowsChildren whether the plugin may contain child plugins
     * @param acceptsAnyChild whether any child type is accepted when children are allowed
     * @param allowBody whether the plugin accepts a body
     * @param allowTextContent whether the plugin accepts text content
     * @param allowedChildTypes child type identifiers allowed by the metadata
     * @param requiredParentTypes parent type identifiers required by the metadata
     * @throws NullPointerException if {@code role} is {@code null}, or either supplied list contains {@code null}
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
     * Creates semantic metadata with multiple role classifications.
     *
     * <p>This overload preserves the earlier constructor contract: unrestricted child
     * acceptance is not marked as an explicit declaration. Use the overload that
     * accepts {@code explicitlyAcceptsAnyChild} when that distinction is available.</p>
     *
     * @param roles semantic roles assigned to the plugin; an empty set defaults to {@link PluginSemanticRole#LEAF}
     * @param canAppearAtRoot whether the plugin may appear at the document root
     * @param allowsChildren whether the plugin may contain child plugins
     * @param acceptsAnyChild whether any child type is accepted when children are allowed
     * @param allowBody whether the plugin accepts a body
     * @param allowTextContent whether the plugin accepts text content
     * @param allowedChildTypes child type identifiers allowed by the metadata, or {@code null} for none
     * @param requiredParentTypes parent type identifiers required by the metadata, or {@code null} for none
     * @throws NullPointerException if {@code roles} is {@code null} or contains {@code null}, or either supplied list contains {@code null}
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
     * Creates semantic metadata with role classifications and explicit child-acceptance provenance.
     *
     * <p>An empty role set defaults to {@link PluginSemanticRole#LEAF}. Child acceptance
     * flags are constrained by {@code allowsChildren}: both {@code acceptsAnyChild}
     * and {@code explicitlyAcceptsAnyChild} are stored as {@code false} when children
     * are not allowed. The supplied child and parent type lists are defensively copied.</p>
     *
     * @param roles semantic roles assigned to the plugin; an empty set defaults to {@link PluginSemanticRole#LEAF}
     * @param canAppearAtRoot whether the plugin may appear at the document root
     * @param allowsChildren whether the plugin may contain child plugins
     * @param acceptsAnyChild whether any child type is accepted when children are allowed
     * @param allowBody whether the plugin accepts a body
     * @param allowTextContent whether the plugin accepts text content
     * @param allowedChildTypes child type identifiers allowed by the metadata, or {@code null} for none
     * @param requiredParentTypes parent type identifiers required by the metadata, or {@code null} for none
     * @param explicitlyAcceptsAnyChild whether unrestricted child acceptance is explicitly declared rather than inferred
     * @throws NullPointerException if {@code roles} is {@code null} or contains {@code null}, or either supplied list contains {@code null}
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
     * Returns all semantic roles assigned to this plugin.
     *
     * @return an immutable, non-empty set of semantic roles
     */
    public Set<PluginSemanticRole> getRoles() {
        return roles;
    }

    /**
     * Returns the legacy single-role view of this plugin's semantic classifications.
     *
     * <p>When multiple roles are present, this returns the first role in the set's
     * iteration order. Prefer {@link #getRoles()} or {@link #hasRole(PluginSemanticRole)}
     * when all classifications matter.</p>
     *
     * @return the first semantic role in the set
     * @deprecated Use {@link #getRoles()} or {@link #hasRole(PluginSemanticRole)} instead.
     */
    @Deprecated
    public PluginSemanticRole getRole() {
        return roles.iterator().next();
    }

    /**
     * Checks whether this plugin has the supplied semantic role.
     *
     * @param role role to look for
     * @return {@code true} if the role is assigned to this plugin
     */
    public boolean hasRole(PluginSemanticRole role) {
        return roles.contains(role);
    }

    /**
     * Reports whether this plugin may appear at the document root.
     *
     * @return {@code true} if root placement is allowed
     */
    public boolean canAppearAtRoot() {
        return canAppearAtRoot;
    }

    /**
     * Reports whether this plugin may contain child plugins.
     *
     * @return {@code true} if child plugins are allowed
     */
    public boolean allowsChildren() {
        return allowsChildren;
    }

    /**
     * Reports whether any child type is accepted, subject to {@link #allowsChildren()}.
     *
     * @return {@code true} if children are allowed without restricting them to the listed types
     */
    public boolean acceptsAnyChild() {
        return acceptsAnyChild;
    }

    /**
     * Reports whether acceptance of any child type was explicitly declared.
     *
     * <p>This flag excludes legacy {@link PluginSemanticRole#BODY_EVALUATOR} inference
     * and is {@code false} when {@link #allowsChildren()} is {@code false}.</p>
     *
     * @return {@code true} if unrestricted child acceptance is explicit
     */
    public boolean explicitlyAcceptsAnyChild() {
        return explicitlyAcceptsAnyChild;
    }

    /**
     * Reports whether this plugin accepts a body.
     *
     * @return {@code true} if a body is allowed
     */
    public boolean allowsBody() {
        return allowBody;
    }

    /**
     * Reports whether this plugin accepts text content.
     *
     * @return {@code true} if text content is allowed
     */
    public boolean allowsTextContent() {
        return allowTextContent;
    }

    /**
     * Returns the child type identifiers allowed by this plugin's metadata.
     *
     * @return an immutable list of allowed child type identifiers, empty when none are listed
     */
    public List<String> getAllowedChildTypes() {
        return allowedChildTypes;
    }

    /**
     * Returns the parent type identifiers required by this plugin's metadata.
     *
     * @return an immutable list of required parent type identifiers, empty when none are listed
     */
    public List<String> getRequiredParentTypes() {
        return requiredParentTypes;
    }
}
