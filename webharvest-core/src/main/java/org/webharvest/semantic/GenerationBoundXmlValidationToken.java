package org.webharvest.semantic;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Immutable structural-validation outcome bound to one exact XML input and one
 * captured {@link RuntimePluginRegistryGeneration}.
 *
 * <p>Carries the runtime instance identity, descriptor snapshot generation id and
 * dispatch lifetime id used during validation. A token is invalid for reuse against
 * different XML input ({@link #matchesXmlInput(String)}) or, at admission time, a
 * different published dispatch lifetime (PR2).
 */
public final class GenerationBoundXmlValidationToken {

    private final String runtimeId;
    private final String descriptorGenerationId;
    private final RegistryGenerationId dispatchLifetimeId;
    private final String xmlInputDigest;
    private final StructuralValidationResult validationResult;
    private final RuntimePluginRegistryGeneration validatedGeneration;

    private GenerationBoundXmlValidationToken(
            String runtimeId,
            String descriptorGenerationId,
            RegistryGenerationId dispatchLifetimeId,
            String xmlInputDigest,
            StructuralValidationResult validationResult,
            RuntimePluginRegistryGeneration validatedGeneration) {
        this.runtimeId = Objects.requireNonNull(runtimeId, "runtimeId");
        this.descriptorGenerationId = Objects.requireNonNull(
                descriptorGenerationId, "descriptorGenerationId");
        this.dispatchLifetimeId = Objects.requireNonNull(dispatchLifetimeId, "dispatchLifetimeId");
        this.xmlInputDigest = Objects.requireNonNull(xmlInputDigest, "xmlInputDigest");
        this.validationResult = Objects.requireNonNull(validationResult, "validationResult");
        this.validatedGeneration = Objects.requireNonNull(validatedGeneration, "validatedGeneration");
    }

    /**
     * Loads and validates {@code xml} structurally against {@code generation} only.
     *
     * @param xml source XML
     * @param origin document provenance
     * @param generation captured registry generation
     * @return immutable validation token bound to this input and generation
     * @throws IllegalArgumentException when semantic load fails
     * @throws NullPointerException when {@code xml} or {@code generation} is {@code null}
     */
    public static GenerationBoundXmlValidationToken create(
            String xml, SourceOrigin origin, RuntimePluginRegistryGeneration generation) {
        Objects.requireNonNull(xml, "xml");
        Objects.requireNonNull(generation, "generation");
        PluginDescriptorIndex index = PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);
        SemanticModel model = new SemanticModel(index);
        SemanticLoadResult load = model.load(xml, origin == null ? SourceOrigin.unknown() : origin);
        if (!load.isSuccessful()) {
            throw new IllegalArgumentException(
                    "Semantic XML load failed: " + load.getDiagnostics());
        }
        SemanticDocument document = load.getDocument().orElseThrow();
        StructuralValidationResult validation = StructuralValidationResult.boundToRegistryGeneration(
                model.validateStructural(document),
                generation.getSnapshot().generationId(),
                generation.getDispatchGeneration().getGenerationId());
        RegistryGenerationId dispatchLifetime =
                generation.getDispatchGeneration().getGenerationId();
        return new GenerationBoundXmlValidationToken(
                dispatchLifetime.getRuntimeId(),
                generation.getSnapshot().generationId(),
                dispatchLifetime,
                digestXmlInput(xml),
                validation,
                generation);
    }

    /**
     * @return runtime instance id scoped on the dispatch lifetime
     */
    public String getRuntimeId() {
        return runtimeId;
    }

    /**
     * @return descriptor snapshot generation identity used for the index
     */
    public String getDescriptorGenerationId() {
        return descriptorGenerationId;
    }

    /**
     * @return dispatch generation lifetime identity used during validation
     */
    public RegistryGenerationId getDispatchLifetimeId() {
        return dispatchLifetimeId;
    }

    /**
     * @return stable digest of the exact XML input bound to this token
     */
    public String getXmlInputDigest() {
        return xmlInputDigest;
    }

    /**
     * @return structural validation outcome (same document instance as validated)
     */
    public StructuralValidationResult getValidationResult() {
        return validationResult;
    }

    /**
     * Returns the registry generation captured when this token was created.
     *
     * <p>Admission code (PR2) should compare dispatch lifetime against the live
     * publication rather than reusing this reference blindly.</p>
     *
     * @return generation tuple used to build the descriptor index
     */
    public RuntimePluginRegistryGeneration getValidatedGeneration() {
        return validatedGeneration;
    }

    /**
     * @param xml candidate XML input
     * @return {@code true} when {@code xml} matches the bound input exactly
     */
    public boolean matchesXmlInput(String xml) {
        Objects.requireNonNull(xml, "xml");
        return xmlInputDigest.equals(digestXmlInput(xml));
    }

    private static String digestXmlInput(String xml) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(xml.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}