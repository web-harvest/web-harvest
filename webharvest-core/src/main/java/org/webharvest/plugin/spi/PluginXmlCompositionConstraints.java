package org.webharvest.plugin.spi;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable XML parent, child and body constraints for one plugin component.
 *
 * <p>The constraints are descriptor data only. They do not load plugin
 * implementations or inspect a live configuration document.</p>
 *
 * @param requiredParents parent XML names that must contain this component
 * @param childPolicy declared child-element policy
 * @param allowedChildren closed child allow-list; required when {@code childPolicy}
 *        is {@link ChildPolicy#ALLOW_LIST}
 * @param requiredChildren child XML names that must be present
 * @param bodyPolicy declared body-content policy
 */
public record PluginXmlCompositionConstraints(
        List<PluginProviderDescriptor.XmlName> requiredParents,
        ChildPolicy childPolicy,
        List<PluginProviderDescriptor.XmlName> allowedChildren,
        List<PluginProviderDescriptor.XmlName> requiredChildren,
        BodyPolicy bodyPolicy) {

    /** Creates validated immutable composition constraints. */
    public PluginXmlCompositionConstraints {
        requiredParents = copyNames(requiredParents, "requiredParents");
        childPolicy = Objects.requireNonNull(childPolicy, "childPolicy");
        allowedChildren = copyNames(allowedChildren, "allowedChildren");
        requiredChildren = copyNames(requiredChildren, "requiredChildren");
        bodyPolicy = Objects.requireNonNull(bodyPolicy, "bodyPolicy");

        if (childPolicy == ChildPolicy.ALLOW_LIST && allowedChildren.isEmpty()) {
            throw new IllegalArgumentException("ALLOW_LIST requires a non-empty allowedChildren list");
        }
        if (childPolicy == ChildPolicy.FORBID_CHILDREN && !allowedChildren.isEmpty()) {
            throw new IllegalArgumentException("FORBID_CHILDREN must not declare allowedChildren");
        }
        if (childPolicy == ChildPolicy.ALLOW_LIST) {
            Set<PluginProviderDescriptor.XmlName> allowed = Set.copyOf(allowedChildren);
            for (PluginProviderDescriptor.XmlName requiredChild : requiredChildren) {
                if (!allowed.contains(requiredChild)) {
                    throw new IllegalArgumentException(
                            "requiredChildren must be a subset of allowedChildren: "
                                    + requiredChild.localName());
                }
            }
        }
        if (childPolicy == ChildPolicy.FORBID_CHILDREN && !requiredChildren.isEmpty()) {
            throw new IllegalArgumentException("FORBID_CHILDREN must not declare requiredChildren");
        }
    }

    /**
     * Returns unconstrained composition metadata for components that have not
     * yet declared parent, child or body rules.
     *
     * @return unknown child and body policy with empty relationship lists
     */
    public static PluginXmlCompositionConstraints unspecified() {
        return new PluginXmlCompositionConstraints(
                List.of(), ChildPolicy.UNKNOWN, List.of(), List.of(), BodyPolicy.UNKNOWN);
    }

    /** Declared policy for nested plugin child elements. */
    public enum ChildPolicy {
        /** Available metadata does not establish a safe child policy. */
        UNKNOWN,
        /** Any plugin child is accepted by an explicit declaration. */
        ANY_CHILD,
        /** Only the declared {@code allowedChildren} names are accepted. */
        ALLOW_LIST,
        /** No plugin children are accepted. */
        FORBID_CHILDREN
    }

    /** Declared policy for element body content. */
    public enum BodyPolicy {
        /** Available metadata does not establish a safe body policy. */
        UNKNOWN,
        /** The element must be empty. */
        FORBID_BODY,
        /** The element may contain text and no plugin children. */
        TEXT_ONLY,
        /** The element may contain plugin children and no mixed text. */
        ELEMENTS_ONLY,
        /** The element may contain mixed text and plugin children. */
        MIXED
    }

    private static List<PluginProviderDescriptor.XmlName> copyNames(
            List<PluginProviderDescriptor.XmlName> names, String field) {
        Objects.requireNonNull(names, field);
        Set<PluginProviderDescriptor.XmlName> unique = new HashSet<>();
        for (PluginProviderDescriptor.XmlName name : names) {
            Objects.requireNonNull(name, field + " must not contain null");
            if (!unique.add(name)) {
                throw new IllegalArgumentException(field + " must not contain duplicates");
            }
        }
        return List.copyOf(names);
    }
}
