package org.webharvest.semantic;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.webharvest.runtime.registry.RegistryGenerationId;

/**
 * Immutable result of {@link SemanticModel#validateStructural(SemanticDocument)}.
 *
 * <p>Holds the same {@link SemanticDocument} instance that was validated (never a
 * copy). Success means no diagnostic has {@link SemanticDiagnostic.Severity#ERROR}.
 *
 * <p>Catalog-backed validation leaves registry generation fields absent. Generation-bound
 * structural validation (via {@link GenerationBoundXmlValidationToken}) records the
 * descriptor snapshot generation id and dispatch lifetime id active at validation time.
 * That identity describes the registry snapshot used for the check; execution admission
 * must still re-validate the token against the active publication (time-of-check /
 * time-of-use).</p>
 */
public final class StructuralValidationResult {
    private final SemanticDocument document;
    private final List<SemanticDiagnostic> diagnostics;
    private final int errorCount;
    private final int warningCount;
    private final int infoCount;
    private final String descriptorGenerationId;
    private final RegistryGenerationId dispatchLifetimeId;

    StructuralValidationResult(SemanticDocument document, List<SemanticDiagnostic> diagnostics) {
        this(document, diagnostics, null, null);
    }

    private StructuralValidationResult(
            SemanticDocument document,
            List<SemanticDiagnostic> diagnostics,
            String descriptorGenerationId,
            RegistryGenerationId dispatchLifetimeId) {
        this.document = Objects.requireNonNull(document, "document");
        this.diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        int errors = 0;
        int warnings = 0;
        int infos = 0;
        for (SemanticDiagnostic diagnostic : this.diagnostics) {
            switch (diagnostic.getSeverity()) {
                case ERROR:
                    errors++;
                    break;
                case WARNING:
                    warnings++;
                    break;
                case INFO:
                    infos++;
                    break;
                default:
                    break;
            }
        }
        this.errorCount = errors;
        this.warningCount = warnings;
        this.infoCount = infos;
        if (descriptorGenerationId == null ^ dispatchLifetimeId == null) {
            throw new IllegalArgumentException(
                    "descriptorGenerationId and dispatchLifetimeId must both be set or both absent");
        }
        this.descriptorGenerationId = descriptorGenerationId;
        this.dispatchLifetimeId = dispatchLifetimeId;
    }

    /**
     * Returns a copy of {@code base} with registry generation identity from validation.
     *
     * @param base validated outcome from structural validation
     * @param descriptorGenerationId descriptor snapshot generation id
     * @param dispatchLifetimeId dispatch generation lifetime id
     * @return generation-bound result sharing {@code base} document and diagnostics
     */
    static StructuralValidationResult boundToRegistryGeneration(
            StructuralValidationResult base,
            String descriptorGenerationId,
            RegistryGenerationId dispatchLifetimeId) {
        Objects.requireNonNull(base, "base");
        if (base.isRegistryGenerationBound()) {
            throw new IllegalStateException(
                    "Structural validation result is already bound to a registry generation");
        }
        return new StructuralValidationResult(
                base.document,
                base.diagnostics,
                Objects.requireNonNull(descriptorGenerationId, "descriptorGenerationId"),
                Objects.requireNonNull(dispatchLifetimeId, "dispatchLifetimeId"));
    }

    /**
     * @return the exact document instance supplied to {@code validateStructural}
     */
    public SemanticDocument getDocument() {
        return document;
    }

    /**
     * @return structural diagnostics in deterministic order
     */
    public List<SemanticDiagnostic> getDiagnostics() {
        return diagnostics;
    }

    /**
     * @return {@code true} when no diagnostic has severity {@code ERROR}
     */
    public boolean isSuccessful() {
        return errorCount == 0;
    }

    /**
     * @return count of diagnostics with severity {@code ERROR}
     */
    public int getErrorCount() {
        return errorCount;
    }

    /**
     * @return count of diagnostics with severity {@code WARNING}
     */
    public int getWarningCount() {
        return warningCount;
    }

    /**
     * @return count of diagnostics with severity {@code INFO}
     */
    public int getInfoCount() {
        return infoCount;
    }

    /**
     * @return {@code true} when this result records registry generation identity from
     *         generation-bound validation
     */
    public boolean isRegistryGenerationBound() {
        return descriptorGenerationId != null;
    }

    /**
     * @return descriptor snapshot generation id when {@link #isRegistryGenerationBound()};
     *         otherwise empty
     */
    public Optional<String> getDescriptorGenerationId() {
        return Optional.ofNullable(descriptorGenerationId);
    }

    /**
     * @return dispatch generation lifetime id when {@link #isRegistryGenerationBound()};
     *         otherwise empty
     */
    public Optional<RegistryGenerationId> getDispatchLifetimeId() {
        return Optional.ofNullable(dispatchLifetimeId);
    }
}
