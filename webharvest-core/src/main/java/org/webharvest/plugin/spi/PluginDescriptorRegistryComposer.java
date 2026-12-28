package org.webharvest.plugin.spi;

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

    public record CompositionResult(
            boolean accepted,
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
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
