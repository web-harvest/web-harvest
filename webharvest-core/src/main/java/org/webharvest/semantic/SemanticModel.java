package org.webharvest.semantic;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.semantic.internal.SemanticXmlAnalyzer;

/**
 * Core-owned, read-only semantic inspection façade. Stage 1 accepts XML only;
 * it does not execute, edit, normalize or export configurations.
 *
 * <p>A {@link PluginDescriptorIndex} may be supplied for structural validation.
 * The default constructor builds the index from
 * {@link PluginDescriptorIndex#fromCatalog()} <strong>lazily</strong> on first
 * {@link #getPluginDescriptorIndex()} access so load/inspect stay light when the
 * catalog is unused.
 */
public final class SemanticModel {
    private final SemanticXmlAnalyzer analyzer;
    private final PluginDescriptorIndex providedIndex;
    private volatile PluginDescriptorIndex lazyIndex;

    /**
     * Creates a model that lazily builds its descriptor index from the catalog.
     *
     * <p><strong>Not authoritative for runtime registry parity:</strong> the catalog index
     * may diverge from a live {@link org.webharvest.runtime.registry.RuntimePluginRegistryGeneration}.
     * Use {@link #validateStructuralBoundToRegistryGeneration} or
     * {@link org.webharvest.runtime.service.WebHarvestService#validateGenerationBoundXml(String)}
     * for headless validation and execution paths when a runtime generation exists.
     * The default constructor remains appropriate for offline tooling and the IDE editor.</p>
     */
    public SemanticModel() {
        this(new SemanticXmlAnalyzer(SemanticXmlAnalyzer.Limits.defaults()), null);
    }

    /**
     * Uses the given descriptor index; catalog is not loaded unless the caller
     * already built the index from it.
     *
     * @param index explicit descriptor index, or {@code null} for lazy catalog indexing
     */
    public SemanticModel(PluginDescriptorIndex index) {
        this(new SemanticXmlAnalyzer(SemanticXmlAnalyzer.Limits.defaults()), index);
    }

    /**
     * Package/test hook using a custom analyzer and lazy catalog indexing.
     *
     * @param analyzer XML analyzer implementation
     */
    SemanticModel(SemanticXmlAnalyzer analyzer) {
        this(analyzer, null);
    }

    /**
     * Package/test hook combining a custom analyzer with an explicit index
     * (or {@code null} for lazy catalog indexing).
     */
    SemanticModel(SemanticXmlAnalyzer analyzer, PluginDescriptorIndex index) {
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer");
        this.providedIndex = index;
    }

    /**
     * Parses {@code xml} into a semantic document without mutating the source.
     *
     * @param xml source XML
     * @param origin document provenance
     * @return load outcome including diagnostics on failure
     */
    public SemanticLoadResult load(String xml, SourceOrigin origin) {
        return analyzer.load(xml, origin == null ? SourceOrigin.unknown() : origin);
    }

    /**
     * Returns the plugin descriptor index held for later structural validation.
     *
     * <p>When constructed without an explicit index, builds
     * {@link PluginDescriptorIndex#fromCatalog()} once on first access (lazy).
     *
     * @return descriptor index used for structural validation
     */
    public PluginDescriptorIndex getPluginDescriptorIndex() {
        if (providedIndex != null) {
            return providedIndex;
        }
        PluginDescriptorIndex local = lazyIndex;
        if (local == null) {
            synchronized (this) {
                local = lazyIndex;
                if (local == null) {
                    lazyIndex = local = PluginDescriptorIndex.fromCatalog();
                }
            }
        }
        return local;
    }

    /**
     * Builds a read-only inspection projection over {@code document}.
     *
     * <p>{@link InspectionView#getTextNodeCount()} counts every {@link SemanticText}
     * in the entire document graph, including document-level text outside the root
     * element when present in {@link SemanticDocument#getContent()}. CDATA counts as
     * text; comments and processing instructions do not.</p>
     *
     * @param document parsed semantic document
     * @return read-only inspection counters over {@code document}
     */
    public InspectionView inspect(SemanticDocument document) {
        Objects.requireNonNull(document, "document");
        int elementCount = 0;
        int attributeCount = 0;
        int textNodeCount = 0;
        Deque<SemanticContent> pending = new ArrayDeque<>(document.getContent());
        while (!pending.isEmpty()) {
            SemanticContent item = pending.removeFirst();
            if (item instanceof SemanticText) {
                textNodeCount++;
            } else if (item instanceof SemanticElement) {
                SemanticElement element = (SemanticElement) item;
                elementCount++;
                attributeCount += element.getAttributes().size();
                for (SemanticContent child : element.getContent()) {
                    pending.addLast(child);
                }
            }
        }
        return new InspectionView(document, elementCount, attributeCount, textNodeCount);
    }

    /**
     * Validates structural constraints of {@code document} against
     * {@link #getPluginDescriptorIndex()}.
     *
     * <p>Returns a result that holds the <strong>same</strong> document instance
     * (suitable for {@code assertSame} with {@link #inspect}). Does not mutate the
     * document, invoke runtime dispatch, or consult the IDE schema validator.
     *
     * @param document parsed semantic document
     * @return structural validation outcome for {@code document}
     * @throws NullPointerException if {@code document} is null
     */
    public StructuralValidationResult validateStructural(SemanticDocument document) {
        Objects.requireNonNull(document, "document");
        return StructuralValidator.validate(document, getPluginDescriptorIndex());
    }

    /**
     * Loads and validates {@code xml} against one captured registry generation and
     * returns a token bound to the exact input and generation identities.
     *
     * @param xml source XML
     * @param origin document provenance
     * @param generation captured registry generation
     * @return immutable generation-bound validation token
     * @see GenerationBoundXmlValidationToken#create(String, SourceOrigin, RuntimePluginRegistryGeneration)
     */
    public GenerationBoundXmlValidationToken validateStructuralBoundToRegistryGeneration(
            String xml, SourceOrigin origin, RuntimePluginRegistryGeneration generation) {
        return GenerationBoundXmlValidationToken.create(xml, origin, generation);
    }
}
