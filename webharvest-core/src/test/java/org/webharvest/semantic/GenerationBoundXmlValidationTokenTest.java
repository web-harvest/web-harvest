package org.webharvest.semantic;

import java.util.HashMap;
import org.testng.annotations.Test;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/** Generation-bound XML structural validation token contract. */
public class GenerationBoundXmlValidationTokenTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    @Test
    public void tokenCapturesRuntimeDescriptorAndDispatchLifetimeIdentity() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-token-a");
        String xml = minimalConfigXml();
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);

        assertEquals(token.getRuntimeId(), "runtime-token-a");
        assertEquals(token.getDescriptorGenerationId(), generation.getSnapshot().generationId());
        assertEquals(token.getDispatchLifetimeId(),
                generation.getDispatchGeneration().getGenerationId());
        assertNotNull(token.getValidationResult().getDocument());
        assertTrue(token.getValidationResult().isSuccessful(),
                token.getValidationResult().getDiagnostics().toString());
        assertTrue(token.getValidationResult().isRegistryGenerationBound());
        assertEquals(token.getValidationResult().getDescriptorGenerationId().orElseThrow(),
                token.getDescriptorGenerationId());
        assertEquals(token.getValidationResult().getDispatchLifetimeId().orElseThrow(),
                token.getDispatchLifetimeId());
        assertTrue(token.matchesXmlInput(xml));
        assertFalse(token.matchesXmlInput(xml + " "));
    }

    @Test
    public void generationIndexResolvesDeclaredElementAliases() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-alias");
        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);
        PluginResolution setAlias = index.resolve(CORE_NS, "set");
        assertEquals(setAlias.getStatus(), PluginResolutionStatus.RESOLVED);
        assertEquals(setAlias.getDescriptor().orElseThrow().getLocalName(), "set-var");
    }

    @Test
    public void identicalRepublicationChangesDispatchLifetimeOnNewToken() {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-repub");
        RuntimePluginRegistryGeneration firstGen = publication.captureCurrent();
        String xml = minimalConfigXml();
        GenerationBoundXmlValidationToken firstToken =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), firstGen);

        assertTrue(publication.tryPublish(
                firstGen.getSnapshot(),
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId())).accepted());

        RuntimePluginRegistryGeneration secondGen = publication.captureCurrent();
        GenerationBoundXmlValidationToken secondToken =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), secondGen);

        assertEquals(firstToken.getDescriptorGenerationId(), secondToken.getDescriptorGenerationId());
        assertFalse(firstToken.getDispatchLifetimeId().equals(secondToken.getDispatchLifetimeId()));
        RegistryGenerationId firstLifetime = firstToken.getDispatchLifetimeId();
        RegistryGenerationId secondLifetime = secondToken.getDispatchLifetimeId();
        assertEquals(firstLifetime.getRuntimeId(), secondLifetime.getRuntimeId());
        assertFalse(firstLifetime.getValue().equals(secondLifetime.getValue()));
    }

    @Test
    public void boundToRegistryGeneration_rejectsAlreadyBoundResult() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-double-bind");
        SemanticModel model = new SemanticModel(
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation));
        SemanticLoadResult load = model.load(minimalConfigXml(), SourceOrigin.unknown());
        assertTrue(load.isSuccessful());
        StructuralValidationResult validated =
                model.validateStructural(load.getDocument().orElseThrow());
        RegistryGenerationId lifetime = generation.getDispatchGeneration().getGenerationId();
        StructuralValidationResult bound = StructuralValidationResult.boundToRegistryGeneration(
                validated,
                generation.getSnapshot().generationId(),
                lifetime);
        assertTrue(bound.isRegistryGenerationBound());
        try {
            StructuralValidationResult.boundToRegistryGeneration(
                    bound, "other-generation", lifetime);
            throw new AssertionError("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }
    }

    @Test
    public void catalogStructuralValidationOmitsRegistryGenerationIdentity() {
        SemanticModel model = new SemanticModel();
        SemanticLoadResult load = model.load(minimalConfigXml(), SourceOrigin.unknown());
        assertTrue(load.isSuccessful());
        StructuralValidationResult result =
                model.validateStructural(load.getDocument().orElseThrow());
        assertFalse(result.isRegistryGenerationBound());
        assertTrue(result.getDescriptorGenerationId().isEmpty());
        assertTrue(result.getDispatchLifetimeId().isEmpty());
    }

    @Test
    public void generationBoundIndexDoesNotUseStandaloneCatalogIndex() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-index");
        PluginDescriptorIndex generationIndex =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);
        assertTrue(generationIndex.getElementAliases().asMap().containsKey("set"));
        assertEquals(generationIndex.getElementAliases().asMap().get("set"), "set-var");
    }

    private static String minimalConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\"/>";
    }
}