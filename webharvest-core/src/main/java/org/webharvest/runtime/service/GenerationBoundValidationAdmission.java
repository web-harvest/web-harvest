package org.webharvest.runtime.service;

import java.util.Objects;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;

/**
 * Validates a {@link GenerationBoundXmlValidationToken} against the actively published
 * registry generation during service admission (inside {@code publishLock}).
 */
final class GenerationBoundValidationAdmission {

    private GenerationBoundValidationAdmission() {
    }

    /**
     * Ensures {@code token} is admissible for execution on {@code serviceRuntimeId} using
     * {@code xmlInput} against the {@code activeGeneration} captured under the publication lock.
     *
     * @param token validation token from prior structural validation
     * @param xmlInput exact XML input that will be executed
     * @param activeGeneration generation pinned atomically for admission
     * @param serviceRuntimeId owning service runtime instance id
     * @throws IllegalArgumentException when the token, input or validation outcome is invalid
     * @throws IllegalStateException when the token is stale relative to {@code activeGeneration}
     */
    static void requireAdmissible(
            GenerationBoundXmlValidationToken token,
            String xmlInput,
            RuntimePluginRegistryGeneration activeGeneration,
            String serviceRuntimeId) {
        Objects.requireNonNull(token, "validationToken");
        Objects.requireNonNull(xmlInput, "xmlInput");
        Objects.requireNonNull(activeGeneration, "activeGeneration");
        Objects.requireNonNull(serviceRuntimeId, "serviceRuntimeId");

        if (!token.getValidationResult().isSuccessful()) {
            throw new IllegalArgumentException(
                    "Validation token carries failed structural validation");
        }
        if (!serviceRuntimeId.equals(token.getRuntimeId())) {
            throw new IllegalArgumentException(
                    "Validation token runtime does not match this service instance");
        }
        if (!token.matchesXmlInput(xmlInput)) {
            throw new IllegalArgumentException(
                    "XML input does not match validation token document");
        }
        if (!token.getDescriptorGenerationId().equals(activeGeneration.getSnapshot().generationId())) {
            throw new IllegalStateException(
                    "Validation token descriptor generation is stale for admission");
        }
        if (!token.getDispatchLifetimeId().equals(
                activeGeneration.getDispatchGeneration().getGenerationId())) {
            throw new IllegalStateException(
                    "Validation token dispatch lifetime is stale for admission");
        }
    }
}