package org.webharvest.semantic;

/**
 * Identifies the evidence source used to determine a workflow element's Stage-1 child policy.
 */
public enum ChildPolicyProvenance {
    /** The child policy was supplied by explicit visual-flow metadata. */
    EXPLICIT_VISUAL_METADATA,

    /** The child policy was derived from the registered plugin catalog semantics. */
    CATALOG_SEMANTICS,

    /** The child policy was derived from the schema's explicit child allow-list. */
    SCHEMA_ALLOW_LIST,

    /** The child policy was inferred using the legacy body-content heuristic. */
    LEGACY_BODY_HEURISTIC,

    /** The metadata explicitly declares that the element has a closed child policy. */
    EXPLICIT_CLOSED_POLICY,

    /** No metadata source was available to determine the child policy. */
    MISSING_METADATA
}
