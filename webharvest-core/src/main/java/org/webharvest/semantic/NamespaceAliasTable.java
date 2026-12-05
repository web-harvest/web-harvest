package org.webharvest.semantic;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.webharvest.WHConstants;

/**
 * Explicit namespace alias table used when building resolution keys.
 *
 * <p>{@link #coreDefaults()} maps {@link WHConstants#XMLNS_CORE_10_ALIASES} and
 * empty/null document namespaces to {@link WHConstants#XMLNS_CORE_10}.
 * {@link WHConstants#XMLNS_CORE} (2.1) is intentionally <strong>not</strong> an
 * alias of 1.0 and is returned unchanged.
 */
public final class NamespaceAliasTable {
    private final Map<String, String> aliasesToCanonical;

    /**
     * Creates an immutable snapshot of the supplied alias-to-canonical mappings.
     *
     * <p>Entries with null or empty alias keys are ignored. Canonical values for
     * retained entries must be non-null.</p>
     *
     * @param aliasesToCanonical namespace aliases mapped to canonical namespace URIs
     * @throws NullPointerException if the map or a retained entry's canonical value is null
     */
    public NamespaceAliasTable(Map<String, String> aliasesToCanonical) {
        Objects.requireNonNull(aliasesToCanonical, "aliasesToCanonical");
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : aliasesToCanonical.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isEmpty()) {
                continue;
            }
            copy.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "canonical"));
        }
        this.aliasesToCanonical = Collections.unmodifiableMap(copy);
    }

    /**
     * Returns the standard Core 1.0 namespace aliases.
     *
     * <p>Every URI in {@link WHConstants#XMLNS_CORE_10_ALIASES} maps to
     * {@link WHConstants#XMLNS_CORE_10}. The 2.1 namespace is not included.</p>
     *
     * @return namespace table containing the Core 1.0 compatibility aliases
     */
    public static NamespaceAliasTable coreDefaults() {
        Map<String, String> map = new LinkedHashMap<>();
        for (String alias : WHConstants.XMLNS_CORE_10_ALIASES) {
            map.put(alias, WHConstants.XMLNS_CORE_10);
        }
        return new NamespaceAliasTable(map);
    }

    /**
     * Returns a table with no explicit namespace aliases.
     *
     * <p>{@link #canonicalize(String)} still maps null and empty namespace URIs
     * to {@link WHConstants#XMLNS_CORE_10}.</p>
     *
     * @return namespace table with an empty alias map
     */
    public static NamespaceAliasTable empty() {
        return new NamespaceAliasTable(Map.of());
    }

    /**
     * Canonicalizes a document or catalog namespace URI for index keys.
     *
     * <ul>
     *   <li>null or empty → {@link WHConstants#XMLNS_CORE_10}</li>
     *   <li>known alias → its canonical target</li>
     *   <li>otherwise the URI is returned unchanged (including {@link WHConstants#XMLNS_CORE})</li>
     * </ul>
     *
     * @param namespaceUri document or catalog namespace URI; may be {@code null}
     * @return canonical namespace URI, using the Core 1.0 URI for null or empty input
     */
    public String canonicalize(String namespaceUri) {
        if (namespaceUri == null || namespaceUri.isEmpty()) {
            return WHConstants.XMLNS_CORE_10;
        }
        String mapped = aliasesToCanonical.get(namespaceUri);
        return mapped != null ? mapped : namespaceUri;
    }

    /**
     * Returns the immutable alias-to-canonical mapping snapshot.
     *
     * @return unmodifiable map of explicit namespace aliases
     */
    public Map<String, String> asMap() {
        return aliasesToCanonical;
    }
}
