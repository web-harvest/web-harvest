package org.webharvest.plugin.spi;

import java.util.Objects;

/**
 * Immutable source metadata for one provider descriptor.
 *
 * <p>Provenance identifies where the descriptor came from. It does not grant
 * trust, enablement or authorization.</p>
 *
 * @param sourceKind declared origin of the descriptor
 * @param sourceId stable source identity such as a module or artifact path
 */
public record PluginDescriptorProvenance(SourceKind sourceKind, String sourceId) {

    /** Creates validated provenance metadata. */
    public PluginDescriptorProvenance {
        sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
        Objects.requireNonNull(sourceId, "sourceId");
        sourceId = sourceId.trim();
        if (sourceId.isEmpty()) {
            throw new IllegalArgumentException("sourceId must not be blank");
        }
    }

    /**
     * Returns provenance for descriptors that have not declared an origin.
     *
     * @param artifactId fallback source identity from the provider artifact
     * @return unknown provenance bound to the artifact identity
     */
    public static PluginDescriptorProvenance unspecified(String artifactId) {
        return new PluginDescriptorProvenance(SourceKind.UNKNOWN, artifactId);
    }

    /** Declared origin of a provider descriptor. */
    public enum SourceKind {
        /** Descriptor supplied by a Core or first-party built-in provider. */
        BUILT_IN,
        /** Descriptor supplied by an in-repo optional module on the host classpath. */
        HOST_CLASSPATH,
        /** Descriptor supplied by an external provider artifact. */
        EXTERNAL,
        /** Origin was not declared. */
        UNKNOWN
    }
}
