package org.webharvest.semantic;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Result of resolving a document element against {@link PluginDescriptorIndex}.
 *
 * <p>Document path / source location are left to the caller. Message fields are
 * diagnostics-friendly summaries only.
 */
public final class PluginResolution {
    private final PluginResolutionStatus status;
    private final Stage1PluginDescriptor descriptor;
    private final RuntimeAvailabilityStatus runtimeAvailabilityStatus;
    private final List<Stage1PluginDescriptor> namespaceMismatchCandidates;
    private final String message;
    private final String detail;

    private PluginResolution(PluginResolutionStatus status,
            Stage1PluginDescriptor descriptor,
            RuntimeAvailabilityStatus runtimeAvailabilityStatus,
            List<Stage1PluginDescriptor> namespaceMismatchCandidates,
            String message,
            String detail) {
        this.status = Objects.requireNonNull(status, "status");
        this.descriptor = descriptor;
        this.runtimeAvailabilityStatus = Objects.requireNonNull(runtimeAvailabilityStatus, "runtimeAvailabilityStatus");
        this.namespaceMismatchCandidates = namespaceMismatchCandidates == null
                ? List.of()
                : List.copyOf(namespaceMismatchCandidates);
        this.message = message == null ? "" : message;
        this.detail = detail == null ? "" : detail;
    }

    /**
     * Creates a resolved result using the legacy boolean availability signal.
     *
     * @param descriptor plugin descriptor selected by catalog resolution
     * @param runtimeExecutable whether the legacy local-name registry contains the plugin
     * @return resolved result with the corresponding legacy availability status
     * @throws NullPointerException if {@code descriptor} is {@code null}
     * @deprecated use the enum overload to preserve the {@link RuntimeAvailabilityStatus#UNKNOWN} state
     */
    @Deprecated
    public static PluginResolution resolved(Stage1PluginDescriptor descriptor, boolean runtimeExecutable) {
        return resolved(descriptor, runtimeExecutable
                ? RuntimeAvailabilityStatus.LEGACY_LOCAL_NAME_REGISTERED
                : RuntimeAvailabilityStatus.NOT_REGISTERED_IN_CORE_REGISTRY);
    }

    /**
     * Creates a resolved result with an explicit runtime-availability status.
     *
     * @param descriptor plugin descriptor selected by catalog resolution
     * @param runtimeAvailabilityStatus runtime-availability status from the legacy local-name registry probe, or {@link RuntimeAvailabilityStatus#UNKNOWN} when it was not established
     * @return resolved result containing the descriptor and supplied availability status
     * @throws NullPointerException if either argument is {@code null}
     */
    public static PluginResolution resolved(Stage1PluginDescriptor descriptor,
            RuntimeAvailabilityStatus runtimeAvailabilityStatus) {
        Objects.requireNonNull(descriptor, "descriptor");
        Objects.requireNonNull(runtimeAvailabilityStatus, "runtimeAvailabilityStatus");
        String detail;
        switch (runtimeAvailabilityStatus) {
            case LEGACY_LOCAL_NAME_REGISTERED:
                detail = "CorePluginRegistry contains this local name; namespace is not part of the probe";
                break;
            case NOT_REGISTERED_IN_CORE_REGISTRY:
                detail = "CorePluginRegistry does not contain this local name in the current registry snapshot";
                break;
            case QUALIFIED_DISPATCH_ADMITTED:
                detail = "Qualified dispatch admits this plugin identity for the captured generation";
                break;
            case QUALIFIED_DISPATCH_REJECTED:
                detail = "Catalog descriptor does not match qualified dispatch binding for this namespace and name";
                break;
            default:
                detail = "runtime availability was not established";
                break;
        }
        return new PluginResolution(PluginResolutionStatus.RESOLVED, descriptor, runtimeAvailabilityStatus,
                List.of(), "Resolved plugin {" + descriptor.getNamespaceUri() + "}" + descriptor.getLocalName(), detail);
    }

    /**
     * Creates an unknown-element result when no catalog descriptor matches the canonical key.
     *
     * @param canonicalNamespaceUri canonical namespace URI; {@code null} is treated as empty
     * @param localName local element name from the document
     * @return unknown-element result with runtime availability marked as unknown
     */
    public static PluginResolution unknown(String canonicalNamespaceUri, String localName) {
        return new PluginResolution(
                PluginResolutionStatus.UNKNOWN_ELEMENT,
                null,
                RuntimeAvailabilityStatus.UNKNOWN,
                List.of(),
                "Unknown element {" + nullToEmpty(canonicalNamespaceUri) + "}" + localName,
                "No catalog descriptor for this canonical key");
    }

    /**
     * Creates an unknown-element result with descriptors sharing the local name under other namespaces.
     *
     * @param canonicalNamespaceUri canonical namespace URI; {@code null} is treated as empty
     * @param localName local element name from the document
     * @param candidates descriptors that match the local name under a different namespace
     * @return unknown-element result containing the namespace-mismatch candidates
     * @throws NullPointerException if {@code candidates} or any candidate is {@code null}
     */
    public static PluginResolution unknownWithMismatch(String canonicalNamespaceUri, String localName,
            List<Stage1PluginDescriptor> candidates) {
        Objects.requireNonNull(candidates, "candidates");
        StringBuilder detail = new StringBuilder("Local name matches under other namespace(s):");
        for (Stage1PluginDescriptor candidate : candidates) {
            detail.append(' ')
                    .append('{').append(candidate.getNamespaceUri()).append('}')
                    .append(candidate.getLocalName());
        }
        return new PluginResolution(
                PluginResolutionStatus.UNKNOWN_ELEMENT,
                null,
                RuntimeAvailabilityStatus.UNKNOWN,
                candidates,
                "Unknown element {" + nullToEmpty(canonicalNamespaceUri) + "}" + localName
                        + " (namespace mismatch candidates present)",
                detail.toString());
    }

    /**
     * Creates an ambiguous result when multiple descriptors share the canonical key.
     *
     * @param canonicalNamespaceUri canonical namespace URI; {@code null} is treated as empty
     * @param localName local element name from the document
     * @param colliding descriptors that collide on the canonical key
     * @return ambiguous result describing the number of colliding descriptors
     * @throws NullPointerException if {@code colliding} is {@code null}
     */
    public static PluginResolution ambiguous(String canonicalNamespaceUri, String localName,
            List<Stage1PluginDescriptor> colliding) {
        Objects.requireNonNull(colliding, "colliding");
        return new PluginResolution(
                PluginResolutionStatus.AMBIGUOUS,
                null,
                RuntimeAvailabilityStatus.UNKNOWN,
                List.of(),
                "Ambiguous element {" + nullToEmpty(canonicalNamespaceUri) + "}" + localName,
                "Catalog contains " + colliding.size() + " descriptors for this canonical key");
    }

    /**
     * Creates a result for a matching optional-profile entry whose implementation class is unavailable.
     *
     * @param entry optional-profile entry whose class is absent from the classpath
     * @return unavailable-optional result with the entry's namespace, local name and class name
     * @throws NullPointerException if {@code entry} is {@code null}
     */
    public static PluginResolution unavailableOptional(OptionalPluginProfile.Entry entry) {
        Objects.requireNonNull(entry, "entry");
        return new PluginResolution(
                PluginResolutionStatus.UNAVAILABLE_OPTIONAL,
                null,
                RuntimeAvailabilityStatus.UNKNOWN,
                List.of(),
                "Optional plugin {" + entry.getNamespaceUri() + "}" + entry.getLocalName()
                        + " is not available",
                "Class not present on classpath: " + entry.getClassName());
    }

    /**
     * Returns the catalog-resolution outcome.
     *
     * @return resolution status
     */
    public PluginResolutionStatus getStatus() {
        return status;
    }

    /**
     * Returns the descriptor selected by resolution, when one was found.
     *
     * @return optional containing the descriptor for a resolved result, or empty otherwise
     */
    public Optional<Stage1PluginDescriptor> getDescriptor() {
        return Optional.ofNullable(descriptor);
    }

    /**
     * Scoped availability signal. It describes the legacy local-name registry probe,
     * not namespace-qualified executability or guaranteed successful execution.
     *
     * @return scope-limited runtime-availability status
     */
    public RuntimeAvailabilityStatus getRuntimeAvailabilityStatus() {
        return runtimeAvailabilityStatus;
    }

    /**
     * Compatibility bridge for the former boolean runtime probe. False also covers UNKNOWN.
     *
     * @return {@code true} only when the legacy local-name registry probe reports the plugin registered
     * @deprecated use {@link #getRuntimeAvailabilityStatus()}.
     */
    @Deprecated
    public boolean isRuntimeExecutable() {
        return runtimeAvailabilityStatus == RuntimeAvailabilityStatus.LEGACY_LOCAL_NAME_REGISTERED;
    }

    /**
     * Descriptors that share the requested local name under a different namespace.
     * Populated for {@link PluginResolutionStatus#UNKNOWN_ELEMENT} mismatch cases.
     *
     * @return immutable list of namespace-mismatch candidates, or an empty list when there are none
     */
    public List<Stage1PluginDescriptor> getNamespaceMismatchCandidates() {
        return namespaceMismatchCandidates;
    }

    /**
     * Returns the short diagnostic summary for this resolution.
     *
     * @return resolution message
     */
    public String getMessage() {
        return message;
    }

    /**
     * Returns additional diagnostic detail for this resolution.
     *
     * @return resolution detail
     */
    public String getDetail() {
        return detail;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
