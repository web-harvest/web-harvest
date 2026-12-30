package org.webharvest.runtime.service;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;
import org.webharvest.semantic.SourceOrigin;
/** Generation-bound XML validation token admission on {@link WebHarvestServiceImpl}. */
public class WebHarvestServiceGenerationBoundValidationAdmissionTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    private WebHarvestServiceImpl service;
    private ExecutorService executor;

    @AfterMethod
    public void tearDown() throws InterruptedException {
        if (service != null && !service.isShutdown()) {
            service.shutdown();
        }
        if (executor != null) {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void currentTokenAdmitsAndPinsValidationGeneration() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        RuntimePluginRegistryGeneration active =
                service.registryPublicationForTest().captureCurrent();
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), active);
        Config config = mock(Config.class);

        ScraperSession session = service.executeAsyncWithGenerationBoundValidation(
                config, xml, token, null, null);

        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId()),
                token.getDispatchLifetimeId());
        assertEquals(
                service.pinnedRegistryGenerationIdForTest(session.getSessionId()),
                token.getDescriptorGenerationId());
        assertEquals(service.activeRegistryGenerationPinCountForTest(
                token.getDispatchLifetimeId()), 1);
    }

    @Test
    public void staleTokenAfterRegistryChangeRejectedWithoutPin() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = tokenForCurrentGeneration(xml);
        Config config = mock(Config.class);
        RegistryGenerationId tokenDispatch = token.getDispatchLifetimeId();
        assertEquals(service.activeRegistryGenerationPinCountForTest(tokenDispatch), 0);

        publishExternalCsv(service.registryPublicationForTest());
        RegistryGenerationId activeDispatch = service.registryPublicationForTest()
                .captureCurrent()
                .getDispatchGeneration()
                .getGenerationId();

        try {
            service.executeAsyncWithGenerationBoundValidation(config, xml, token, null, null);
            fail("Expected stale validation token rejection");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("stale"));
        }
        assertEquals(service.activeRegistryGenerationPinCountForTest(tokenDispatch), 0);
        assertEquals(service.activeRegistryGenerationPinCountForTest(activeDispatch), 0);
    }

    @Test
    public void identicalRepublicationMakesTokenStale() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = tokenForCurrentGeneration(xml);
        Config config = mock(Config.class);

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        RuntimePluginRegistryGeneration active = publication.captureCurrent();
        assertTrue(publication.tryPublish(
                active.getSnapshot(),
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId())).accepted());

        try {
            service.executeAsyncWithGenerationBoundValidation(config, xml, token, null, null);
            fail("Expected stale token after identical republication");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("dispatch lifetime"));
        }
        assertEquals(service.activeRegistryGenerationPinCountForTest(
                token.getDispatchLifetimeId()), 0);
    }

    @Test
    public void foreignRuntimeTokenRejected() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        RuntimePluginRegistryGeneration foreign =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("foreign-runtime-instance");
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), foreign);
        Config config = mock(Config.class);

        try {
            service.executeAsyncWithGenerationBoundValidation(config, xml, token, null, null);
            fail("Expected foreign runtime rejection");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("runtime"));
        }
    }

    @Test
    public void documentMismatchRejected() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = tokenForCurrentGeneration(xml);
        Config config = mock(Config.class);

        try {
            service.executeAsyncWithGenerationBoundValidation(
                    config, xml + " ", token, null, null);
            fail("Expected document mismatch rejection");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("document"));
        }
    }

    @Test
    public void missingTokenRejected() {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        Config config = mock(Config.class);
        try {
            service.executeAsyncWithGenerationBoundValidation(
                    config, validConfigXml(), null, null, null);
            fail("Expected null token rejection");
        } catch (NullPointerException expected) {
            assertTrue(expected.getMessage().contains("validationToken"));
        }
    }

    @Test
    public void failedStructuralValidationRejected() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        String invalidXml = "<config xmlns=\"" + CORE_NS + "\"><unknown-element/></config>";
        RuntimePluginRegistryGeneration active =
                service.registryPublicationForTest().captureCurrent();
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(
                        invalidXml, SourceOrigin.unknown(), active);
        assertFalse(token.getValidationResult().isSuccessful());
        Config config = mock(Config.class);

        try {
            service.executeAsyncWithGenerationBoundValidation(
                    config, invalidXml, token, null, null);
            fail("Expected failed validation rejection");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("failed structural"));
        }
    }

    @Test
    public void rejectedPublicationDoesNotInvalidateToken() throws Exception {
        CountDownLatch releaseWorker = new CountDownLatch(1);
        executor = Executors.newSingleThreadExecutor(runnable -> new Thread(() -> {
            try {
                releaseWorker.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            runnable.run();
        }));
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = tokenForCurrentGeneration(xml);
        Config config = mock(Config.class);

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        RuntimePluginRegistryGeneration.Publication.Attempt attempt = publication.tryPublish(
                composed, CoreBuiltinPluginClassBindings.classesByPluginId());
        assertFalse(attempt.accepted());

        ScraperSession session = service.executeAsyncWithGenerationBoundValidation(
                config, xml, token, null, null);
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId()),
                token.getDispatchLifetimeId());

        releaseWorker.countDown();
    }

    @Test
    public void tokenAdmissionBlocksConcurrentPublication() throws Exception {
        executor = Executors.newFixedThreadPool(3);
        service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = tokenForCurrentGeneration(xml);
        Config config = mock(Config.class);

        CountDownLatch admissionEntered = new CountDownLatch(1);
        CountDownLatch releaseAdmission = new CountDownLatch(1);

        Future<?> holdPublicationLock = executor.submit(() ->
                service.registryPublicationForTest().whilePublishedForAdmission(ignored -> {
                    admissionEntered.countDown();
                    try {
                        if (!releaseAdmission.await(30, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Timed out holding admission lock");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(interrupted);
                    }
                }));

        assertTrue(admissionEntered.await(30, TimeUnit.SECONDS));
        Future<?> tokenAdmission = executor.submit(() ->
                service.executeAsyncWithGenerationBoundValidation(
                        config, xml, token, null, null));
        Thread.sleep(200);
        assertFalse(tokenAdmission.isDone());

        releaseAdmission.countDown();
        holdPublicationLock.get(30, TimeUnit.SECONDS);
        tokenAdmission.get(30, TimeUnit.SECONDS);
    }

    @Test
    public void admittedSessionKeepsPinnedGenerationAfterLaterPublication() throws Exception {
        CountDownLatch releaseWorker = new CountDownLatch(1);
        executor = Executors.newSingleThreadExecutor(runnable -> new Thread(() -> {
            try {
                releaseWorker.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            runnable.run();
        }));
        service = new WebHarvestServiceImpl(executor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = tokenForCurrentGeneration(xml);
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsyncWithGenerationBoundValidation(
                config, xml, token, null, null);
        RegistryGenerationId pinned =
                service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId());

        publishExternalCsv(service.registryPublicationForTest());
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId()),
                pinned);

        releaseWorker.countDown();
    }

    private GenerationBoundXmlValidationToken tokenForCurrentGeneration(String xml) {
        RuntimePluginRegistryGeneration active =
                service.registryPublicationForTest().captureCurrent();
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), active);
        assertTrue(token.getValidationResult().isSuccessful(), token.getValidationResult()
                .getDiagnostics().toString());
        return token;
    }

    private static String validConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\">"
                + "<var-def name=\"x\"><constant>1</constant></var-def>"
                + "</config>";
    }

    private static void publishExternalCsv(RuntimePluginRegistryGeneration.Publication publication) {
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        assertTrue(publication.tryPublish(
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null),
                bindings).accepted());
    }

    private static PluginProviderDescriptor externalCsv() {
        return new PluginProviderDescriptor(
                "com.example.csv",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-csv",
                "sha256:csv",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-csv"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "csv.read",
                        "csv.read.factory",
                        new PluginProviderDescriptor.XmlName("urn:example:csv", "csv"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
    }
}