package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Composes built-in and external provider descriptors into one immutable registry generation.
 *
 * <p>Publication validates descriptors, detects XML and identity collisions, and preserves
 * the caller-supplied last-known-good snapshot on rejection. No provider classes are loaded,
 * constructed, or activated.</p>
 */
public final class PluginDescriptorRegistryComposer {

    private PluginDescriptorRegistryComposer() {
    }

    /**
     * Publishes a candidate generation containing only the authoritative built-in catalog.
     *
     * @param lastKnownGood previously published snapshot, or {@code null} when none exists
     * @param capabilities semantic capability declarations to attach
     * @param hostCompatibility optional explicit host compatibility policy; {@code null} skips version evaluation
     * @return composition result with the active snapshot and ordered diagnostics
     */
    public static CompositionResult composeBuiltInOnly(
            ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) {
        Objects.requireNonNull(capabilities, "capabilities");
        return toComposition(ImmutablePluginDescriptorRegistry.publish(
                lastKnownGood,
                List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                capabilities,
                hostCompatibility));
    }

    /**
     * Publishes a candidate generation combining the built-in catalog with explicit external descriptors.
     *
     * @param lastKnownGood previously published snapshot, or {@code null} when none exists
     * @param externalDescriptors validated external provider descriptors
     * @param capabilities semantic capability declarations to attach
     * @param hostCompatibility optional explicit host compatibility policy; {@code null} skips version evaluation
     * @return composition result with the active snapshot and ordered diagnostics
     */
    /**
     * Publishes built-in catalog plus in-repo optional modules discovered on the host classpath.
     *
     * @param lastKnownGood previously published snapshot, or {@code null} when none exists
     * @param hostClasspathDescriptors descriptors with {@link PluginDescriptorProvenance.SourceKind#HOST_CLASSPATH}
     * @param capabilities semantic capability declarations to attach
     * @param hostCompatibility optional explicit host compatibility policy; {@code null} skips version evaluation
     * @return composition result with the active snapshot and ordered diagnostics
     */
    public static CompositionResult composeWithHostClasspath(
            ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood,
            Collection<PluginProviderDescriptor> hostClasspathDescriptors,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) {
        Objects.requireNonNull(hostClasspathDescriptors, "hostClasspathDescriptors");
        Objects.requireNonNull(capabilities, "capabilities");
        List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics = new ArrayList<>();
        for (PluginProviderDescriptor descriptor : hostClasspathDescriptors) {
            if (descriptor == null) {
                diagnostics.add(new ImmutablePluginDescriptorRegistry.Diagnostic(
                        "NULL_DESCRIPTOR", "", "Host classpath provider descriptor must not be null"));
                continue;
            }
            if (descriptor.provenance().sourceKind()
                    != PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH) {
                diagnostics.add(new ImmutablePluginDescriptorRegistry.Diagnostic(
                        "HOST_CLASSPATH_PROVENANCE_REQUIRED",
                        descriptor.providerId(),
                        "Host classpath load input must declare HOST_CLASSPATH provenance"));
            }
        }
        if (!diagnostics.isEmpty()) {
            return new CompositionResult(
                    false,
                    lastKnownGood,
                    List.copyOf(diagnostics));
        }
        List<PluginProviderDescriptor> candidate = new ArrayList<>();
        candidate.add(CoreBuiltinDescriptorCatalog.descriptor());
        candidate.addAll(hostClasspathDescriptors);
        return toComposition(ImmutablePluginDescriptorRegistry.publish(
                lastKnownGood,
                candidate,
                capabilities,
                hostCompatibility));
    }

    /**
     * Publishes built-in catalog plus explicit external (managed) provider descriptors.
     */
    public static CompositionResult composeWithExternal(
            ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood,
            Collection<PluginProviderDescriptor> externalDescriptors,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) {
        Objects.requireNonNull(externalDescriptors, "externalDescriptors");
        Objects.requireNonNull(capabilities, "capabilities");
        ExternalPluginDescriptorLoader.LoadResult load = ExternalPluginDescriptorLoader.loadDescriptors(
                lastKnownGood,
                List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                externalDescriptors,
                capabilities,
                hostCompatibility);
        return new CompositionResult(
                load.accepted(), load.snapshot(), load.diagnostics());
    }

    private static CompositionResult toComposition(
            ImmutablePluginDescriptorRegistry.Publication publication) {
        return new CompositionResult(
                publication.accepted(), publication.snapshot(), publication.diagnostics());
    }

    /**
     * Result of one candidate registry composition.
     *
     * @param accepted whether the candidate snapshot was published
     * @param snapshot active snapshot after this attempt; may be the last-known-good value
     * @param diagnostics ordered diagnostics; empty when {@code accepted} is true
     */
    public record CompositionResult(
            boolean accepted,
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
        /**
         * Creates an immutable composition result.
         *
         * @throws IllegalArgumentException if the accepted flag and diagnostics disagree
         */
        public CompositionResult {
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
            if (accepted && !diagnostics.isEmpty()) {
                throw new IllegalArgumentException("accepted composition must not include diagnostics");
            }
            if (!accepted && diagnostics.isEmpty()) {
                throw new IllegalArgumentException("rejected composition must include diagnostics");
            }
        }
    }
}