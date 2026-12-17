package org.webharvest.semantic;

import java.util.Objects;

/**
 * Immutable namespace-aware XML name.
 *
 * <p>The namespace URI and local name define identity. The prefix is retained
 * as source information for display, but is excluded from {@link #equals(Object)}
 * and {@link #hashCode()}.</p>
 */
public final class QualifiedName {
    private final String namespaceUri;
    private final String localName;
    private final String prefix;

    /**
     * Creates a qualified XML name.
     *
     * @param namespaceUri namespace URI; {@code null} is normalized to an empty string
     * @param localName local part of the name; must not be {@code null}
     * @param prefix source prefix; {@code null} is normalized to an empty string
     * @throws NullPointerException if {@code localName} is {@code null}
     */
    public QualifiedName(String namespaceUri, String localName, String prefix) {
        this.namespaceUri = namespaceUri == null ? "" : namespaceUri;
        this.localName = Objects.requireNonNull(localName, "localName");
        this.prefix = prefix == null ? "" : prefix;
    }

    /**
     * Returns the namespace URI, normalized to an empty string when absent.
     *
     * @return namespace URI
     */
    public String getNamespaceUri() {
        return namespaceUri;
    }

    /**
     * Returns the local part of this XML name.
     *
     * @return local name
     */
    public String getLocalName() {
        return localName;
    }

    /**
     * Returns the source prefix, normalized to an empty string when absent.
     *
     * @return source prefix
     */
    public String getPrefix() {
        return prefix;
    }

    /**
     * Returns the expanded name in Clark notation.
     *
     * @return Clark-notation name with the namespace URI in braces followed by the local name
     */
    public String expandedName() {
        return "{" + namespaceUri + "}" + localName;
    }

    /**
     * Compares this name with another qualified name.
     *
     * <p>Only namespace URI and local name participate in equality; prefixes
     * do not affect identity.</p>
     *
     * @param other object to compare
     * @return {@code true} when the other qualified name has the same namespace URI
     *         and local name
     */
    @Override
    public boolean equals(Object other) {
        if (!(other instanceof QualifiedName)) return false;
        QualifiedName that = (QualifiedName) other;
        return namespaceUri.equals(that.namespaceUri) && localName.equals(that.localName);
    }

    /**
     * Returns a hash code consistent with namespace-aware equality.
     *
     * @return hash code derived from namespace URI and local name
     */
    @Override
    public int hashCode() {
        return Objects.hash(namespaceUri, localName);
    }

    /**
     * Returns the source-style name using its retained prefix.
     *
     * @return local name when the prefix is empty, otherwise {@code prefix:localName}
     */
    @Override
    public String toString() {
        return prefix.isEmpty() ? localName : prefix + ":" + localName;
    }
}
