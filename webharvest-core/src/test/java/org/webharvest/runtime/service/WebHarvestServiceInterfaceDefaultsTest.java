/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.service;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.client.ClientContext;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;
import org.webharvest.semantic.SourceOrigin;

import java.util.Collections;
import java.util.Optional;

import static org.testng.Assert.assertTrue;

/**
 * Verifies fail-closed {@link WebHarvestService} default methods for API added in 2.3.x.
 */
public class WebHarvestServiceInterfaceDefaultsTest {

    private final WebHarvestService stub = new StubWebHarvestService();

    @Test
    public void defaultCreateScraperFailsClosed() {
        expectUnsupported(() -> stub.createScraper());
    }

    @Test
    public void defaultIntrospectPublishedRegistryGenerationFailsClosed() {
        expectUnsupported(() -> stub.introspectPublishedRegistryGeneration());
    }

    @Test
    public void defaultValidateGenerationBoundXmlFailsClosed() {
        expectUnsupported(() -> stub.validateGenerationBoundXml("<config/>"));
    }

    @Test(expectedExceptions = NullPointerException.class)
    public void defaultValidateGenerationBoundXmlRejectsNullXml() {
        stub.validateGenerationBoundXml(null);
    }

    @Test(expectedExceptions = NullPointerException.class)
    public void defaultExecuteWithGenerationBoundValidationRejectsNullToken() {
        stub.executeWithGenerationBoundValidation(null, "<config/>", null, null);
    }

    @Test(expectedExceptions = NullPointerException.class)
    public void defaultExecuteWithGenerationBoundValidationRejectsNullXml() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("interface-defaults-null-xml");
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\"/>";
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);
        stub.executeWithGenerationBoundValidation(token, null, null, null);
    }

    @Test
    public void defaultExecuteWithGenerationBoundValidationFailsClosed() {
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\"/>";
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("interface-defaults-exec");
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), generation);
        expectUnsupported(() -> stub.executeWithGenerationBoundValidation(
                token, xml, null, null));
    }

    private static void expectUnsupported(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("WebHarvestService"));
        }
    }

    /** Minimal implementation overriding only pre-2.3.x methods (simulates external embedders). */
    private static final class StubWebHarvestService implements WebHarvestService {
        @Override
        public org.webharvest.runtime.session.ScraperSession executeAsync(
                Config config, ClientContext client, SessionOptions options) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<org.webharvest.runtime.session.ScraperSession> getSession(String sessionId) {
            return Optional.empty();
        }

        @Override
        public java.util.List<org.webharvest.runtime.session.ScraperSession> listSessions(String clientId) {
            return Collections.emptyList();
        }

        @Override
        public java.util.List<org.webharvest.runtime.session.ScraperSession> listAllSessions() {
            return Collections.emptyList();
        }

        @Override
        public boolean cancelSession(String sessionId) {
            return false;
        }

        @Override
        public void shutdown() {
        }

        @Override
        public void shutdownNow() {
        }

        @Override
        public boolean isShutdown() {
            return false;
        }
    }
}