package org.webharvest.runtime.service;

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
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ScraperSession;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Service-level registry generation capture and session pinning. */
public class WebHarvestServiceGenerationPinningTest {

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
    public void admissionPinsGenerationBeforeWorkerStarts() throws Exception {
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
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsync(config, null, null);
        String firstPinned = service.pinnedRegistryGenerationIdForTest(first.getSessionId());

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        publishExternalCsv(publication);

        ScraperSession second = service.executeAsync(config, null, null);
        assertFalse(service.pinnedRegistryGenerationIdForTest(second.getSessionId())
                .equals(firstPinned));
        assertEquals(service.pinnedRegistryGenerationIdForTest(first.getSessionId()), firstPinned);

        releaseWorker.countDown();
        service.shutdown();
    }

    @Test
    public void admissionRegistersAndReleasesResourceLedgerGenerationPin() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        Config config = mock(Config.class);

        ScraperSession session = service.executeAsync(config, null, null);
        RegistryGenerationId generationId =
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId());
        assertEquals(service.activeRegistryGenerationPinCountForTest(generationId), 1);

        service.shutdown();
        assertEquals(service.activeRegistryGenerationPinCountForTest(generationId), 0);
    }

    @Test
    public void successfulPublicationRetiresPreviousGenerationForNewPins() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        Config config = mock(Config.class);

        ScraperSession session = service.executeAsync(config, null, null);
        RegistryGenerationId retiredGeneration =
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId());
        publishExternalCsv(service.registryPublicationForTest());

        ExecutionOwner strayOwner =
                new ExecutionOwner(service.runtimeIdForTest(), "stray-session", 99);
        try {
            service.pinRegistryGenerationForTest(strayOwner, retiredGeneration);
            fail("Expected pin admission to fail for retired generation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("no longer admits pins"));
        }

        service.shutdown();
    }

    @Test
    public void rejectedPublicationPreservesActiveDispatchLifetimeAndAdmissionPin()
            throws Exception {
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
        Config config = mock(Config.class);

        ScraperSession session = service.executeAsync(config, null, null);
        RegistryGenerationId pinnedDispatch =
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId());
        String pinnedSnapshotGeneration =
                service.pinnedRegistryGenerationIdForTest(session.getSessionId());

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        RegistryGenerationId activeBefore =
                publication.captureCurrent().getDispatchGeneration().getGenerationId();

        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        assertTrue(composed.accepted());
        RuntimePluginRegistryGeneration.Publication.Attempt attempt = publication.tryPublish(
                composed, CoreBuiltinPluginClassBindings.classesByPluginId());
        assertFalse(attempt.accepted());
        assertSame(attempt.active(), publication.captureCurrent());

        assertEquals(
                publication.captureCurrent().getDispatchGeneration().getGenerationId(),
                activeBefore);
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId()),
                pinnedDispatch);
        assertEquals(service.pinnedRegistryGenerationIdForTest(session.getSessionId()),
                pinnedSnapshotGeneration);
        assertEquals(service.activeRegistryGenerationPinCountForTest(pinnedDispatch), 1);

        ExecutionOwner anotherOwner =
                new ExecutionOwner(service.runtimeIdForTest(), "another-admission", 2);
        ResourceLedger.GenerationPin extraPin =
                service.pinRegistryGenerationForTest(anotherOwner, pinnedDispatch);
        assertEquals(service.activeRegistryGenerationPinCountForTest(pinnedDispatch), 2);
        extraPin.close();
        assertEquals(service.activeRegistryGenerationPinCountForTest(pinnedDispatch), 1);

        releaseWorker.countDown();
        service.shutdown();
    }

    @Test
    public void identicalSnapshotRepublicationIssuesNewDispatchLifetimeAtService()
            throws Exception {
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
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsync(config, null, null);
        RegistryGenerationId firstDispatch =
                service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId());
        String firstDigest = service.registryPublicationForTest()
                .captureCurrent()
                .getDispatchGeneration()
                .getDispatchMappingDigest();
        assertEquals(service.activeRegistryGenerationPinCountForTest(firstDispatch), 1);

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        RuntimePluginRegistryGeneration active = publication.captureCurrent();
        assertTrue(publication.tryPublish(
                active.getSnapshot(),
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId())).accepted());

        RegistryGenerationId secondDispatch = publication.captureCurrent()
                .getDispatchGeneration()
                .getGenerationId();
        assertEquals(publication.captureCurrent().getDispatchGeneration()
                .getDispatchMappingDigest(), firstDigest);
        assertFalse(firstDispatch.equals(secondDispatch));

        ExecutionOwner strayOwner =
                new ExecutionOwner(service.runtimeIdForTest(), "stray-session", 99);
        try {
            service.pinRegistryGenerationForTest(strayOwner, firstDispatch);
            fail("Expected pin admission to fail for retired generation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("no longer admits pins"));
        }

        ScraperSession second = service.executeAsync(config, null, null);
        RegistryGenerationId pinnedSecond =
                service.pinnedDispatchRegistryGenerationIdForTest(second.getSessionId());
        assertFalse(pinnedSecond.equals(firstDispatch));
        assertEquals(pinnedSecond, secondDispatch);
        assertEquals(service.activeRegistryGenerationPinCountForTest(firstDispatch), 1);
        assertEquals(service.activeRegistryGenerationPinCountForTest(secondDispatch), 1);
        assertEquals(service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId()),
                firstDispatch);

        releaseWorker.countDown();
        service.shutdown();
        assertEquals(service.activeRegistryGenerationPinCountForTest(firstDispatch), 0);
        assertEquals(service.activeRegistryGenerationPinCountForTest(secondDispatch), 0);
    }

    @Test
    public void ledgerPinsDispatchLifetimeSeparateFromDescriptorSnapshotGenerationId()
            throws Exception {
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
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsync(config, null, null);
        String firstSnapshotGeneration =
                service.pinnedRegistryGenerationIdForTest(first.getSessionId());
        RegistryGenerationId firstDispatch =
                service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId());
        assertFalse(firstSnapshotGeneration.equals(firstDispatch.getValue()),
                "Descriptor snapshot generation id and dispatch lifetime id must stay distinct");
        assertEquals(service.activeRegistryGenerationPinCountForTest(firstDispatch), 1);

        publishExternalCsv(service.registryPublicationForTest());

        ScraperSession second = service.executeAsync(config, null, null);
        String secondSnapshotGeneration =
                service.pinnedRegistryGenerationIdForTest(second.getSessionId());
        RegistryGenerationId secondDispatch =
                service.pinnedDispatchRegistryGenerationIdForTest(second.getSessionId());
        assertFalse(secondSnapshotGeneration.equals(firstSnapshotGeneration));
        assertFalse(secondDispatch.equals(firstDispatch));
        assertEquals(service.pinnedRegistryGenerationIdForTest(first.getSessionId()),
                firstSnapshotGeneration);
        assertEquals(service.pinnedDispatchRegistryGenerationIdForTest(first.getSessionId()),
                firstDispatch);

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        RuntimePluginRegistryGeneration active = publication.captureCurrent();
        String snapshotBeforeIdenticalRepublish = active.getSnapshot().generationId();
        Map<String, Class<? extends Plugin>> bindingsMatchingActiveGeneration =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindingsMatchingActiveGeneration.put("csv.read", SetVarPlugin.class);
        assertTrue(publication.tryPublish(
                active.getSnapshot(),
                bindingsMatchingActiveGeneration).accepted());

        ScraperSession third = service.executeAsync(config, null, null);
        String thirdSnapshotGeneration =
                service.pinnedRegistryGenerationIdForTest(third.getSessionId());
        RegistryGenerationId thirdDispatch =
                service.pinnedDispatchRegistryGenerationIdForTest(third.getSessionId());
        assertEquals(thirdSnapshotGeneration, snapshotBeforeIdenticalRepublish,
                "Unchanged descriptor snapshot keeps the same generation id");
        assertFalse(thirdDispatch.equals(secondDispatch));
        assertFalse(thirdSnapshotGeneration.equals(thirdDispatch.getValue()));
        assertEquals(service.activeRegistryGenerationPinCountForTest(thirdDispatch), 1);

        releaseWorker.countDown();
        service.shutdown();
    }

    @Test
    public void queuedWorkerKeepsAdmissionPinAfterLaterPublication() throws Exception {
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
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsync(config, null, null);
        String pinnedAtAdmission = service.pinnedRegistryGenerationIdForTest(first.getSessionId());
        publishExternalCsv(service.registryPublicationForTest());
        assertEquals(service.pinnedRegistryGenerationIdForTest(first.getSessionId()), pinnedAtAdmission);

        releaseWorker.countDown();
        service.shutdown();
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