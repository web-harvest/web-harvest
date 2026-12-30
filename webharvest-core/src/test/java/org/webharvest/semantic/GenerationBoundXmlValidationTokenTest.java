package org.webharvest.semantic;

import java.util.HashMap;
import org.testng.annotations.Test;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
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
        assertTrue(token.getValidationResult().isSuccessful());
        assertTrue(token.matchesXmlInput(xml));
        assertFalse(token.matchesXmlInput(xml + " "));
    }

    @Test
    public void validatesUsingGenerationIndexIncludingElementAlias() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-alias");
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<set name=\"x\"><constant>1</constant></set>"
                + "</config>";
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);
        assertTrue(token.getValidationResult().isSuccessful());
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
        assertNotEquals(firstToken.getDispatchLifetimeId(), secondToken.getDispatchLifetimeId());
        RegistryGenerationId firstLifetime = firstToken.getDispatchLifetimeId();
        RegistryGenerationId secondLifetime = secondToken.getDispatchLifetimeId();
        assertEquals(firstLifetime.getRuntimeId(), secondLifetime.getRuntimeId());
        assertFalse(firstLifetime.getValue().equals(secondLifetime.getValue()));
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