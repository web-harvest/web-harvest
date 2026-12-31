package org.webharvest.semantic;

/** Scope-limited result of the runtime dispatch availability probe. */
public enum RuntimeAvailabilityStatus {
    /** The legacy registry contains the local name; namespace is not part of the probe. */
    LEGACY_LOCAL_NAME_REGISTERED,
    /** The local name is absent from the current CorePluginRegistry snapshot. */
    NOT_REGISTERED_IN_CORE_REGISTRY,
    /** Qualified dispatch admits this plugin identity for the captured generation. */
    QUALIFIED_DISPATCH_ADMITTED,
    /** Catalog match exists but qualified dispatch does not admit this namespace/name. */
    QUALIFIED_DISPATCH_REJECTED,
    /** No reliable result is available. */
    UNKNOWN
}
