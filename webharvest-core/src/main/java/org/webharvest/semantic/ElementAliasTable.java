package org.webharvest.semantic;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Maps explicitly configured document element local names to catalog local names.
 *
 * <p>The Stage-1 default is empty: no implicit element aliases are applied.
 * For example, {@code database} and {@code db} remain distinct unless a mapping
 * is explicitly supplied. Unmapped local names are preserved unchanged.</p>
 */
public final class ElementAliasTable {
    private final Map<String, String> aliasesToCanonical;

    /**
     * Creates an immutable alias table from document names to catalog names.
     * The supplied mappings are copied in their iteration order.
     *
     * @param aliasesToCanonical explicit document-local-name to catalog-local-name mappings
     * @throws NullPointerException if the map, a key or a value is {@code null}
     * @throws IllegalArgumentException if any key or value is empty
     */
    public ElementAliasTable(Map<String, String> aliasesToCanonical) {
        Objects.requireNonNull(aliasesToCanonical, "aliasesToCanonical");
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : aliasesToCanonical.entrySet()) {
            Objects.requireNonNull(entry.getKey(), "alias");
            Objects.requireNonNull(entry.getValue(), "canonical");
            if (entry.getKey().isEmpty() || entry.getValue().isEmpty()) {
                throw new IllegalArgumentException("element alias keys and values must be non-empty");
            }
            copy.put(entry.getKey(), entry.getValue());
        }
        this.aliasesToCanonical = Collections.unmodifiableMap(copy);
    }

    /**
     * Creates the default Stage-1 alias table, which contains no aliases.
     *
     * @return an empty immutable alias table
     */
    public static ElementAliasTable empty() {
        return new ElementAliasTable(Map.of());
    }

    /**
     * Returns the catalog local name corresponding to a document local name.
     * Unmapped names are returned unchanged.
     *
     * @param localName document element local name to resolve
     * @return mapped catalog local name, or {@code localName} when no alias exists
     * @throws NullPointerException if {@code localName} is {@code null}
     */
    public String canonicalize(String localName) {
        Objects.requireNonNull(localName, "localName");
        String mapped = aliasesToCanonical.get(localName);
        return mapped != null ? mapped : localName;
    }

    /**
     * Returns the immutable document-name to catalog-name mappings.
     *
     * @return unmodifiable alias mappings in their configured iteration order
     */
    public Map<String, String> asMap() {
        return aliasesToCanonical;
    }
}
