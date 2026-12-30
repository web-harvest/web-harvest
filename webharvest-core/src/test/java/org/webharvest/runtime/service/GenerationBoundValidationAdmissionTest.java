package org.webharvest.runtime.service;

import org.testng.annotations.Test;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;
import org.webharvest.semantic.SourceOrigin;

public class GenerationBoundValidationAdmissionTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    @Test
    public void requireAdmissible_rejectsFailedStructuralValidation() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("admission-structural-fail");
        String invalidXml = "<config xmlns=\"" + CORE_NS + "\"><unknown-element/></config>";
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(invalidXml, SourceOrigin.unknown(), generation);
        try {
            GenerationBoundValidationAdmission.requireAdmissible(
                    token,
                    invalidXml,
                    generation,
                    token.getRuntimeId());
            throw new AssertionError("Expected failed structural validation rejection");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("failed structural")) {
                throw expected;
            }
        }
    }

    @Test
    public void requireAdmissible_rejectsRuntimeMismatch() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("admission-runtime");
        String xml = "<config xmlns=\"" + CORE_NS + "\"/>";
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);
        try {
            GenerationBoundValidationAdmission.requireAdmissible(
                    token, xml, generation, generation.getDispatchGeneration().getGenerationId() + "-other");
            throw new AssertionError("Expected runtime mismatch rejection");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("runtime")) {
                throw expected;
            }
        }
    }
}