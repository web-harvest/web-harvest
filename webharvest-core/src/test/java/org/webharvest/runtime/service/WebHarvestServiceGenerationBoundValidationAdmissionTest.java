package org.webharvest.runtime.service;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RegistryGenerationCapabilityIntrospection;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;
import org.webharvest.semantic.SourceOrigin;

/** Generation-bound XML validation token admission on {@link WebHarvestServiceImpl}. */
public class WebHarvestServiceGenerationBoundValidationAdmissionTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    private WebHarvestServiceImpl service;
    private ExecutorService workerExecutor;
    private ExecutorService auxiliaryExecutor;

    @AfterMethod
    public void tearDown() throws InterruptedException {
        if (service != null) {
            service.clearGenerationBoundAdmissionTestHooksForTest();
        }
        if (service != null && !service.isShutdown()) {
            service.shutdown();
        }
        shutdownExecutor(workerExecutor);
        shutdownExecutor(auxiliaryExecutor);
        workerExecutor = null;
        auxiliaryExecutor = null;
        service = null;
    }

    @Test
    public void publicApiValidationResultExposesRegistryGenerationIdentity() {
        startService();
        WebHarvestService api = service;
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = api.validateGenerationBoundXml(xml);

        assertTrue(token.getValidationResult().isRegistryGenerationBound());
        assertEquals(
                token.getValidationResult().getDescriptorGenerationId().orElseThrow(),
                token.getDescriptorGenerationId());
        assertEquals(
                token.getValidationResult().getDispatchLifetimeId().orElseThrow(),
                token.getDispatchLifetimeId());
        assertEquals(
                token.getValidationResult().getDispatchLifetimeId().orElseThrow(),
                service.introspectPublishedRegistryGeneration().dispatchLifetimeId());
    }

    @Test
    public void currentTokenAdmitsAndPinsValidationGeneration() throws Exception {
        startService();
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);

        ScraperSession session = access().execute(token, xml, null, null);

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
    public void executesRealConfigurationEndToEnd() throws Exception {
        startService();
        String xml = executableConfigXml("generation-bound-e2e");
        GenerationBoundXmlValidationToken token = access().validateXml(xml);

        ScraperSession session = access().execute(token, xml, null, null);
        assertTrue(session.awaitCompletion(10_000L));
        assertEquals(session.getStatus(), SessionStatus.COMPLETED);
        assertEquals(session.getContext().getVar("result").toString(), "generation-bound-e2e");
    }

    @Test
    public void introspectionExposesExternalAfterPublication() {
        startService();
        RegistryGenerationCapabilityIntrospection before = service.introspectPublishedRegistryGeneration();
        assertFalse(before.findAdmittedPluginByXmlLocalName("csv").isPresent());

        publishExternalCsv(service.registryPublicationForTest());
        RegistryGenerationCapabilityIntrospection after = service.introspectPublishedRegistryGeneration();
        assertTrue(after.findAdmittedPluginByXmlLocalName("csv").isPresent());
    }

    @Test
    public void externalProviderXmlValidatesAfterPublicationAndAdmits() throws Exception {
        startService();
        publishExternalCsv(service.registryPublicationForTest());
        String xml = externalCsvConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);
        assertTrue(token.getValidationResult().isSuccessful());

        ScraperSession session = access().execute(token, xml, null, null);
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId()),
                token.getDispatchLifetimeId());
    }

    @Test
    public void staleTokenAfterRegistryChangeRejectedWithoutPin() throws Exception {
        startService();
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);
        RegistryGenerationId tokenDispatch = token.getDispatchLifetimeId();
        assertEquals(service.activeRegistryGenerationPinCountForTest(tokenDispatch), 0);

        publishExternalCsv(service.registryPublicationForTest());
        RegistryGenerationId activeDispatch = service.registryPublicationForTest()
                .captureCurrent()
                .getDispatchGeneration()
                .getGenerationId();

        try {
            access().execute(token, xml, null, null);
            fail("Expected stale validation token rejection");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("stale"));
        }
        assertEquals(service.activeRegistryGenerationPinCountForTest(tokenDispatch), 0);
        assertEquals(service.activeRegistryGenerationPinCountForTest(activeDispatch), 0);
    }

    @Test
    public void identicalRepublicationMakesTokenStale() throws Exception {
        startService();
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        RuntimePluginRegistryGeneration active = publication.captureCurrent();
        assertTrue(publication.tryPublish(
                active.getSnapshot(),
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId())).accepted());

        try {
            access().execute(token, xml, null, null);
            fail("Expected stale token after identical republication");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("dispatch lifetime"));
        }
        assertEquals(service.activeRegistryGenerationPinCountForTest(
                token.getDispatchLifetimeId()), 0);
    }

    @Test
    public void foreignRuntimeTokenRejected() throws Exception {
        startService();
        String xml = validConfigXml();
        RuntimePluginRegistryGeneration foreign =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("foreign-runtime-instance");
        GenerationBoundXmlValidationToken token =
                GenerationBoundXmlValidationToken.create(xml, SourceOrigin.unknown(), foreign);

        try {
            access().execute(token, xml, null, null);
            fail("Expected foreign runtime rejection");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("runtime"));
        }
    }

    @Test
    public void documentMismatchRejected() throws Exception {
        startService();
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);

        try {
            access().execute(token, xml + " ", null, null);
            fail("Expected document mismatch rejection");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("document"));
        }
    }

    @Test
    public void missingTokenRejected() {
        startService();
        try {
            service.executeWithGenerationBoundValidation(null, validConfigXml(), null, null);
            fail("Expected null token rejection");
        } catch (NullPointerException expected) {
            assertTrue(expected.getMessage().contains("validationToken"));
        }
    }

    @Test
    public void validateGenerationBoundXml_refusesForeignNamespaceSameLocalNameAsPublishedExternal() {
        startService();
        publishExternalCsv(service.registryPublicationForTest());
        String xml = "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:alt\"/>"
                + "</config>";
        GenerationBoundXmlValidationToken token = access().validateXml(xml);
        assertFalse(token.getValidationResult().isSuccessful());
    }

    @Test
    public void failedStructuralValidationRejected() throws Exception {
        startService();
        String invalidXml = "<config xmlns=\"" + CORE_NS + "\"><unknown-element/></config>";
        GenerationBoundXmlValidationToken token = access().validateXml(invalidXml);
        assertFalse(token.getValidationResult().isSuccessful());

        try {
            access().execute(token, invalidXml, null, null);
            fail("Expected failed validation rejection");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("failed structural"));
        }
    }

    @Test
    public void rejectedPublicationDoesNotInvalidateToken() throws Exception {
        CountDownLatch releaseWorker = new CountDownLatch(1);
        workerExecutor = Executors.newSingleThreadExecutor(runnable -> new Thread(() -> {
            try {
                releaseWorker.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            runnable.run();
        }));
        service = new WebHarvestServiceImpl(workerExecutor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        RuntimePluginRegistryGeneration.Publication.Attempt attempt = publication.tryPublish(
                composed, CoreBuiltinPluginClassBindings.classesByPluginId());
        assertFalse(attempt.accepted());

        ScraperSession session = access().execute(token, xml, null, null);
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId()),
                token.getDispatchLifetimeId());

        releaseWorker.countDown();
    }

    @Test(invocationCount = 200)
    public void publicationCompletingBeforeAdmissionRejectsStaleTokenWithoutPin() throws Exception {
        auxiliaryExecutor = Executors.newSingleThreadExecutor();
        workerExecutor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(workerExecutor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);
        RegistryGenerationId staleDispatch = token.getDispatchLifetimeId();

        CountDownLatch admissionReachedHook = new CountDownLatch(1);
        CountDownLatch releaseAdmissionToPublishLock = new CountDownLatch(1);
        service.setGenerationBoundAdmissionBeforePublishLockHookForTest(() -> {
            admissionReachedHook.countDown();
            if (!releaseAdmissionToPublishLock.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out before publish lock admission");
            }
        });

        Future<?> admissionFuture = auxiliaryExecutor.submit(
                () -> access().execute(token, xml, null, null));
        assertTrue(admissionReachedHook.await(30, TimeUnit.SECONDS));

        publishExternalCsv(service.registryPublicationForTest());
        releaseAdmissionToPublishLock.countDown();

        try {
            admissionFuture.get(30, TimeUnit.SECONDS);
            fail("Expected stale token after publication completed before admission pin");
        } catch (ExecutionException expected) {
            assertTrue(expected.getCause() instanceof IllegalStateException);
            assertTrue(expected.getCause().getMessage().contains("stale"));
        }
        assertEquals(service.activeRegistryGenerationPinCountForTest(staleDispatch), 0);
    }

    @Test
    public void admittedSessionKeepsPinnedGenerationAfterLaterPublication() throws Exception {
        CountDownLatch releaseWorker = new CountDownLatch(1);
        workerExecutor = Executors.newSingleThreadExecutor(runnable -> new Thread(() -> {
            try {
                releaseWorker.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            runnable.run();
        }));
        service = new WebHarvestServiceImpl(workerExecutor);
        String xml = validConfigXml();
        GenerationBoundXmlValidationToken token = access().validateXml(xml);

        ScraperSession first = access().execute(token, xml, null, null);
        RegistryGenerationId pinned =
                service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId());

        publishExternalCsv(service.registryPublicationForTest());
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId()),
                pinned);

        releaseWorker.countDown();
    }

    private GenerationBoundServiceAccess access() {
        return service.generationBoundAccess();
    }

    private void startService() {
        workerExecutor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(workerExecutor);
    }

    private static void shutdownExecutor(ExecutorService executor) throws InterruptedException {
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static String validConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\"/>";
    }

    private static String executableConfigXml(String resultValue) {
        return "<config xmlns=\"" + CORE_NS + "\">"
                + "<def var=\"result\" value=\"" + resultValue + "\"/>"
                + "</config>";
    }

    private static String externalCsvConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\">"
                + "<csv xmlns=\"urn:example:csv\"/>"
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