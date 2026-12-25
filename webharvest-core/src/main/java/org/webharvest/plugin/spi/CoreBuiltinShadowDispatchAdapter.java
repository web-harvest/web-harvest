package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Shadow-verification adapter between the built-in descriptor snapshot and
 * live Core XML dispatch.
 *
 * <p>The adapter publishes {@link CoreBuiltinDescriptorCatalog} into
 * {@link ImmutablePluginDescriptorRegistry} and compares every live dispatch
 * name, including aliases, with snapshot resolution. It does not load provider
 * classes and does not change the class returned by live lookup.</p>
 */
public final class CoreBuiltinShadowDispatchAdapter {

    private final CoreBuiltinShadowXmlNameResolver resolver;
    private final ImmutablePluginDescriptorRegistry.Snapshot snapshot;

    /**
     * Creates an adapter over an already published snapshot resolver.
     *
     * @param resolver shadow XML name resolver
     */
    public CoreBuiltinShadowDispatchAdapter(CoreBuiltinShadowXmlNameResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver, "resolver");
        this.snapshot = this.resolver.snapshot();
    }

    /**
     * Publishes the built-in catalog and returns a shadow adapter for that snapshot.
     *
     * @return adapter backed by the built-in catalog snapshot
     * @throws IllegalStateException if the built-in catalog cannot be published
     */
    public static CoreBuiltinShadowDispatchAdapter fromBuiltInCatalog() {
        return new CoreBuiltinShadowDispatchAdapter(
                CoreBuiltinShadowXmlNameResolver.fromBuiltInCatalog());
    }

    /**
     * Resolves an XML local name through the shadow snapshot.
     *
     * @param localName XML local element name used by processor lookup
     * @return matching shadow resolution when the snapshot declares the name
     */
    public Optional<CoreBuiltinShadowXmlNameResolver.Resolution> resolveProcessorLookup(
            String localName) {
        return resolver.resolve(localName);
    }

    /**
     * Verifies 1:1 name resolution between a live dispatch generation and the
     * descriptor snapshot.
     *
     * @param generation published Core dispatch generation
     * @return ordered diagnostics; empty when every dispatch name resolves and
     *         aliases of one component share one logical plugin
     */
    public List<CoreBuiltinDispatchParity.Diagnostic> verify(
            ImmutablePluginDispatchGeneration generation) {
        Objects.requireNonNull(generation, "generation");
        Set<String> dispatchNames = generation.getElementNames();
        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics = new ArrayList<>(
                CoreBuiltinDispatchParity.compare(snapshot, dispatchNames));
        for (String name : dispatchNames) {
            Optional<CoreBuiltinShadowXmlNameResolver.Resolution> resolution =
                    resolver.resolve(name);
            if (resolution.isEmpty()) {
                diagnostics.add(new CoreBuiltinDispatchParity.Diagnostic(
                        "SHADOW_LOOKUP_MISS",
                        name,
                        "Shadow snapshot did not resolve dispatch name " + name));
                continue;
            }
            String primary = resolution.get().primaryLocalName();
            if (generation.getPluginClass(name) != null
                    && generation.getPluginClass(primary) != null
                    && generation.getPluginClass(name) != generation.getPluginClass(primary)) {
                diagnostics.add(new CoreBuiltinDispatchParity.Diagnostic(
                        "ALIAS_CLASS_MISMATCH",
                        name,
                        "Dispatch class for " + name + " differs from primary name " + primary));
            }
        }
        diagnostics.sort(Comparator.comparing(CoreBuiltinDispatchParity.Diagnostic::code)
                .thenComparing(CoreBuiltinDispatchParity.Diagnostic::subject)
                .thenComparing(CoreBuiltinDispatchParity.Diagnostic::message));
        return List.copyOf(diagnostics);
    }

    /**
     * Verifies the generation and fails closed when shadow resolution diverges.
     *
     * @param generation published Core dispatch generation
     * @throws IllegalStateException if shadow verification reports diagnostics
     */
    public void verifyOrThrow(ImmutablePluginDispatchGeneration generation) {
        List<CoreBuiltinDispatchParity.Diagnostic> diagnostics = verify(generation);
        if (!diagnostics.isEmpty()) {
            throw new IllegalStateException(
                    "Built-in shadow dispatch verification failed: " + diagnostics);
        }
    }

    /**
     * Returns the descriptor snapshot generation identity used by this adapter.
     *
     * @return descriptor snapshot generation identity
     */
    public String generationId() {
        return resolver.generationId();
    }
}
