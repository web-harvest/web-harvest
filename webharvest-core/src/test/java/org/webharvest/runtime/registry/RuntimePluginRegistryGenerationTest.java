package org.webharvest.runtime.registry;

import org.testng.annotations.Test;
import org.webharvest.definition.CoreBuiltinSnapshotDispatch;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.plugin.spi.PluginRegistryMetadataCatalog;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class RuntimePluginRegistryGenerationTest {

    @Test
    public void tupleBindsSnapshotMetadataAndDispatch() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-a");
        assertNotNull(generation.getSnapshot());
        assertEquals(
                generation.getMetadataCatalog().generationId(),
                generation.getSnapshot().generationId());
        assertNotNull(generation.getDispatchGeneration().getPluginClass("set-var"));
    }

    @Test
    public void publicationRejectsUnboundExternalDescriptorAndPreservesLastKnownGood() {
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null,
                        List.of(externalCsv()),
                        List.of(),
                        null);
        assertTrue(composed.accepted());
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-b");
        RuntimePluginRegistryGeneration before = publication.captureCurrent();

        RuntimePluginRegistryGeneration.Publication.Attempt attempt = publication.tryPublish(
                composed,
                CoreBuiltinPluginClassBindings.classesByPluginId());

        assertFalse(attempt.accepted());
        assertSame(attempt.active(), before);
        assertEquals(
                publication.captureCurrent().getSnapshot().generationId(),
                before.getSnapshot().generationId());
    }

    @Test
    public void atomicPublicationSwapsGenerationWithoutTearingTuple() {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-c");
        RuntimePluginRegistryGeneration initial = publication.captureCurrent();

        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);

        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null,
                        List.of(externalCsv()),
                        List.of(),
                        null);
        RuntimePluginRegistryGeneration.Publication.Attempt attempt =
                publication.tryPublish(composed, bindings);

        assertTrue(attempt.accepted());
        assertFalse(attempt.active().getSnapshot().generationId()
                .equals(initial.getSnapshot().generationId()));
        assertEquals(
                attempt.active().getMetadataCatalog().generationId(),
                attempt.active().getSnapshot().generationId());
        assertTrue(attempt.active().getDispatchGeneration().contains("csv"));
    }

    @Test
    public void captureBeforeAndAfterPublicationObservesDistinctGenerations() throws Exception {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-d");
        RuntimePluginRegistryGeneration capturedBefore = publication.captureCurrent();

        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);
        assertTrue(publication.tryPublish(composed, bindings).accepted());

        RuntimePluginRegistryGeneration capturedAfter = publication.captureCurrent();
        assertFalse(capturedAfter.getSnapshot().generationId()
                .equals(capturedBefore.getSnapshot().generationId()));
    }

    @Test
    public void concurrentCaptureObservesStablePublishedReference() throws Exception {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-e");
        RuntimePluginRegistryGeneration generationBeforePublish = publication.captureCurrent();
        String oldGenerationId = generationBeforePublish.getSnapshot().generationId();
        assertGenerationTupleCoherent(generationBeforePublish);

        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);

        CountDownLatch workersReady = new CountDownLatch(21);
        CountDownLatch raceStart = new CountDownLatch(1);
        CountDownLatch capturesArmed = new CountDownLatch(20);
        CountDownLatch publishMayProceed = new CountDownLatch(1);
        CountDownLatch prePublishGenerationObserved = new CountDownLatch(1);
        CountDownLatch publishComplete = new CountDownLatch(1);
        AtomicBoolean publishFinished = new AtomicBoolean();
        AtomicReference<String> newGenerationId = new AtomicReference<>();

        // One thread per racing worker so every task can register before blocking on raceStart.
        ExecutorService executor = Executors.newFixedThreadPool(21);
        try {
            Future<?> publishFuture = executor.submit(() -> {
                workersReady.countDown();
                try {
                    if (!raceStart.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent race start");
                    }
                    assertTrue(capturesArmed.await(30, TimeUnit.SECONDS),
                            "Concurrent capture workers must enter the spin loop before publication proceeds");
                    publishMayProceed.countDown();
                    assertTrue(prePublishGenerationObserved.await(30, TimeUnit.SECONDS),
                            "Publication must not proceed until a concurrent capture observes the pre-publish generation");
                    RuntimePluginRegistryGeneration.Publication.Attempt attempt =
                            publication.tryPublish(composed, bindings);
                    assertTrue(attempt.accepted());
                    newGenerationId.set(attempt.active().getSnapshot().generationId());
                    assertGenerationTupleCoherent(attempt.active());
                    return null;
                } finally {
                    releasePublicationBarrier(publishMayProceed);
                    publishFinished.set(true);
                    publishComplete.countDown();
                }
            });

            List<Future<List<RuntimePluginRegistryGeneration>>> concurrentCaptureFutures = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                concurrentCaptureFutures.add(executor.submit(() -> {
                    workersReady.countDown();
                    if (!raceStart.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent race start");
                    }
                    capturesArmed.countDown();
                    if (!publishMayProceed.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for publication start");
                    }
                    List<RuntimePluginRegistryGeneration> observations = new ArrayList<>();
                    spinCapturesUntilPublicationCompletes(
                            publication,
                            publishFinished,
                            oldGenerationId,
                            prePublishGenerationObserved,
                            observations);
                    return observations;
                }));
            }

            assertTrue(workersReady.await(30, TimeUnit.SECONDS),
                    "All publisher and capture workers must register before the race starts");
            raceStart.countDown();
            publishFuture.get(30, TimeUnit.SECONDS);
            assertTrue(publishComplete.await(30, TimeUnit.SECONDS));
            String publishedGenerationId = newGenerationId.get();
            assertFalse(publishedGenerationId.equals(oldGenerationId));

            Set<String> observedDuringPublication = new HashSet<>();
            for (Future<List<RuntimePluginRegistryGeneration>> captureFuture : concurrentCaptureFutures) {
                for (RuntimePluginRegistryGeneration captured : captureFuture.get(30, TimeUnit.SECONDS)) {
                    assertGenerationTupleCoherent(captured);
                    String capturedId = captured.getSnapshot().generationId();
                    assertTrue(
                            capturedId.equals(oldGenerationId) || capturedId.equals(publishedGenerationId),
                            "Captured generation must be exactly the pre-publish or post-publish immutable value");
                    observedDuringPublication.add(capturedId);
                }
            }
            assertTrue(observedDuringPublication.contains(oldGenerationId),
                    "At least one concurrent capture must observe the pre-publish generation");
            assertTrue(observedDuringPublication.contains(publishedGenerationId),
                    "At least one concurrent capture must observe the post-publish generation");

            CountDownLatch postPublicationCaptureAllowed = new CountDownLatch(1);
            List<Future<RuntimePluginRegistryGeneration>> postPublicationFutures = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                postPublicationFutures.add(executor.submit(() -> {
                    postPublicationCaptureAllowed.await(30, TimeUnit.SECONDS);
                    return publication.captureCurrent();
                }));
            }
            postPublicationCaptureAllowed.countDown();

            for (Future<RuntimePluginRegistryGeneration> postFuture : postPublicationFutures) {
                RuntimePluginRegistryGeneration postCapture = postFuture.get(30, TimeUnit.SECONDS);
                assertGenerationTupleCoherent(postCapture);
                assertEquals(postCapture.getSnapshot().generationId(), publishedGenerationId);
            }

            RuntimePluginRegistryGeneration current = publication.captureCurrent();
            assertGenerationTupleCoherent(current);
            assertEquals(current.getSnapshot().generationId(), publishedGenerationId);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    @Test
    public void concurrentCaptureWorkersTerminateWhenPublicationRejects() throws Exception {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-fail");
        String oldGenerationId = publication.captureCurrent().getSnapshot().generationId();

        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);

        CountDownLatch workersReady = new CountDownLatch(21);
        CountDownLatch raceStart = new CountDownLatch(1);
        CountDownLatch capturesArmed = new CountDownLatch(20);
        CountDownLatch publishMayProceed = new CountDownLatch(1);
        CountDownLatch publishComplete = new CountDownLatch(1);
        AtomicBoolean publishFinished = new AtomicBoolean();

        ExecutorService executor = Executors.newFixedThreadPool(21);
        try {
            Map<String, Class<? extends Plugin>> incompleteBindings =
                    CoreBuiltinPluginClassBindings.classesByPluginId();

            Future<?> publishFuture = executor.submit(() -> {
                workersReady.countDown();
                try {
                    if (!raceStart.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent race start");
                    }
                    assertTrue(capturesArmed.await(30, TimeUnit.SECONDS),
                            "Concurrent capture workers must enter the spin loop before publication proceeds");
                    publishMayProceed.countDown();
                    RuntimePluginRegistryGeneration.Publication.Attempt attempt =
                            publication.tryPublish(composed, incompleteBindings);
                    assertFalse(attempt.accepted());
                    assertEquals(attempt.active().getSnapshot().generationId(), oldGenerationId);
                    return null;
                } finally {
                    releasePublicationBarrier(publishMayProceed);
                    publishFinished.set(true);
                    publishComplete.countDown();
                }
            });

            List<Future<List<RuntimePluginRegistryGeneration>>> concurrentCaptureFutures = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                concurrentCaptureFutures.add(executor.submit(() -> {
                    workersReady.countDown();
                    if (!raceStart.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent race start");
                    }
                    capturesArmed.countDown();
                    if (!publishMayProceed.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for publication start");
                    }
                    List<RuntimePluginRegistryGeneration> observations = new ArrayList<>();
                    spinCapturesUntilPublicationCompletes(
                            publication,
                            publishFinished,
                            oldGenerationId,
                            null,
                            observations);
                    return observations;
                }));
            }

            assertTrue(workersReady.await(30, TimeUnit.SECONDS));
            raceStart.countDown();
            publishFuture.get(30, TimeUnit.SECONDS);
            assertTrue(publishComplete.await(30, TimeUnit.SECONDS));

            for (Future<List<RuntimePluginRegistryGeneration>> captureFuture : concurrentCaptureFutures) {
                for (RuntimePluginRegistryGeneration captured : captureFuture.get(30, TimeUnit.SECONDS)) {
                    assertGenerationTupleCoherent(captured);
                    assertEquals(captured.getSnapshot().generationId(), oldGenerationId);
                }
            }
            assertEquals(publication.captureCurrent().getSnapshot().generationId(), oldGenerationId);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    private static void spinCapturesUntilPublicationCompletes(
            RuntimePluginRegistryGeneration.Publication publication,
            AtomicBoolean publishFinished,
            String oldGenerationId,
            CountDownLatch prePublishGenerationObserved,
            List<RuntimePluginRegistryGeneration> observations) throws InterruptedException {
        while (!publishFinished.get()) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException(
                        "Capture worker interrupted while awaiting publication completion");
            }
            RuntimePluginRegistryGeneration observed = publication.captureCurrent();
            observations.add(observed);
            if (prePublishGenerationObserved != null
                    && oldGenerationId.equals(observed.getSnapshot().generationId())) {
                prePublishGenerationObserved.countDown();
            }
        }
        RuntimePluginRegistryGeneration afterPublication = publication.captureCurrent();
        observations.add(afterPublication);
        if (prePublishGenerationObserved != null
                && oldGenerationId.equals(afterPublication.getSnapshot().generationId())) {
            prePublishGenerationObserved.countDown();
        }
    }

    private static void releasePublicationBarrier(CountDownLatch publishMayProceed) {
        if (publishMayProceed.getCount() > 0) {
            publishMayProceed.countDown();
        }
    }

    private static void assertGenerationTupleCoherent(RuntimePluginRegistryGeneration generation) {
        assertEquals(
                generation.getMetadataCatalog().generationId(),
                generation.getSnapshot().generationId());
        assertNotNull(generation.getDispatchGeneration());
    }

    @Test
    public void whilePublishedForAdmissionBlocksTryPublishUntilCallbackReturns() throws Exception {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-admission-lock");
        String initialGenerationId = publication.captureCurrent().getSnapshot().generationId();

        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);

        CountDownLatch admissionEntered = new CountDownLatch(1);
        CountDownLatch releaseAdmission = new CountDownLatch(1);
        AtomicBoolean publishCompleted = new AtomicBoolean();
        AtomicReference<String> generationSeenInAdmission = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> admissionFuture = executor.submit(() -> publication.whilePublishedForAdmission(
                    generation -> {
                        generationSeenInAdmission.set(generation.getSnapshot().generationId());
                        admissionEntered.countDown();
                        try {
                            if (!releaseAdmission.await(30, TimeUnit.SECONDS)) {
                                throw new IllegalStateException(
                                        "Timed out waiting to release admission callback");
                            }
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                    }));

            assertTrue(admissionEntered.await(30, TimeUnit.SECONDS),
                    "Admission callback must enter while holding publish lock");

            CountDownLatch publishRunnableStarted = new CountDownLatch(1);
            Future<?> publishFuture = executor.submit(() -> {
                publishRunnableStarted.countDown();
                try {
                    RuntimePluginRegistryGeneration.Publication.Attempt attempt =
                            publication.tryPublish(composed, bindings);
                    assertTrue(attempt.accepted());
                } finally {
                    publishCompleted.set(true);
                }
            });

            assertTrue(publishRunnableStarted.await(30, TimeUnit.SECONDS),
                    "Publication attempt must start while admission holds publishLock");
            assertFalse(publishCompleted.get(),
                    "tryPublish must not complete while admission holds publishLock");
            assertFalse(publishFuture.isDone());

            releaseAdmission.countDown();
            admissionFuture.get(30, TimeUnit.SECONDS);
            publishFuture.get(30, TimeUnit.SECONDS);

            assertEquals(generationSeenInAdmission.get(), initialGenerationId);
            assertFalse(publication.captureCurrent().getSnapshot().generationId()
                    .equals(initialGenerationId));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    @Test
    public void generationRetirementNotifierDoesNotRunDuringAdmissionHold() throws Exception {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-retire-notify");
        RegistryGenerationId retiringGenerationId =
                publication.captureCurrent().getDispatchGeneration().getGenerationId();
        AtomicReference<RegistryGenerationId> notifiedGenerationId = new AtomicReference<>();

        publication.setGenerationRetirementNotifier(notifiedGenerationId::set);

        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null);

        CountDownLatch admissionEntered = new CountDownLatch(1);
        CountDownLatch releaseAdmission = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> admissionFuture = executor.submit(() -> publication.whilePublishedForAdmission(
                    ignored -> {
                        admissionEntered.countDown();
                        try {
                            if (!releaseAdmission.await(30, TimeUnit.SECONDS)) {
                                throw new IllegalStateException(
                                        "Timed out waiting to release admission callback");
                            }
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                    }));

            assertTrue(admissionEntered.await(30, TimeUnit.SECONDS));

            CountDownLatch publishRunnableStarted = new CountDownLatch(1);
            Future<RuntimePluginRegistryGeneration.Publication.Attempt> publishFuture =
                    executor.submit(() -> {
                        publishRunnableStarted.countDown();
                        return publication.tryPublish(composed, bindings);
                    });

            assertTrue(publishRunnableStarted.await(30, TimeUnit.SECONDS));
            assertEquals(notifiedGenerationId.get(), null,
                    "Retirement notifier must not run until tryPublish acquires publishLock");
            assertFalse(publishFuture.isDone());

            releaseAdmission.countDown();
            admissionFuture.get(30, TimeUnit.SECONDS);
            assertTrue(publishFuture.get(30, TimeUnit.SECONDS).accepted());

            assertEquals(notifiedGenerationId.get(), retiringGenerationId);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    @Test
    public void republicationWithIdenticalSnapshotAllocatesDistinctLifetimeIds() {
        String runtimeId = "runtime-lifetime-identity";
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime(runtimeId);
        RuntimePluginRegistryGeneration firstGeneration = publication.captureCurrent();
        RegistryGenerationId firstLifetimeId =
                firstGeneration.getDispatchGeneration().getGenerationId();
        String firstDigest = firstGeneration.getDispatchGeneration().getDispatchMappingDigest();
        ImmutablePluginDescriptorRegistry.Snapshot snapshot = firstGeneration.getSnapshot();
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());

        ResourceLedger ledger = new ResourceLedger(runtimeId);
        AtomicReference<RegistryGenerationId> notifiedRetiredId = new AtomicReference<>();
        publication.setGenerationRetirementNotifier(generationId -> {
            notifiedRetiredId.set(generationId);
            ledger.beginGenerationRetirement(generationId);
        });

        ExecutionOwner ownerOne = new ExecutionOwner(runtimeId, "session-one", 1);
        ResourceLedger.GenerationPin pinOne = ledger.pinGeneration(ownerOne, firstLifetimeId);
        assertEquals(ledger.getActiveGenerationPinCount(firstLifetimeId), 1);

        RuntimePluginRegistryGeneration.Publication.Attempt republication =
                publication.tryPublish(snapshot, bindings);
        assertTrue(republication.accepted());

        RuntimePluginRegistryGeneration secondGeneration = republication.active();
        RegistryGenerationId secondLifetimeId =
                secondGeneration.getDispatchGeneration().getGenerationId();
        assertEquals(
                secondGeneration.getDispatchGeneration().getDispatchMappingDigest(),
                firstDigest);
        assertFalse(firstLifetimeId.equals(secondLifetimeId));
        assertEquals(notifiedRetiredId.get(), firstLifetimeId);
        assertEquals(ledger.getActiveGenerationPinCount(firstLifetimeId), 1);

        ExecutionOwner ownerLate = new ExecutionOwner(runtimeId, "session-late", 2);
        expectThrows(IllegalStateException.class,
                () -> ledger.pinGeneration(ownerLate, firstLifetimeId));

        ExecutionOwner ownerTwo = new ExecutionOwner(runtimeId, "session-two", 3);
        ResourceLedger.GenerationPin pinTwo = ledger.pinGeneration(ownerTwo, secondLifetimeId);
        assertEquals(ledger.getActiveGenerationPinCount(secondLifetimeId), 1);

        pinOne.close();
        assertEquals(ledger.getActiveGenerationPinCount(firstLifetimeId), 0);
        pinTwo.close();
        assertEquals(ledger.getActiveGenerationPinCount(secondLifetimeId), 0);
    }

    @Test
    public void runtimePublicationLifetimeIdsAreIsolatedPerRuntime() {
        RuntimePluginRegistryGeneration.Publication publicationAlpha =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-alpha");
        RuntimePluginRegistryGeneration.Publication publicationBeta =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-beta");

        RegistryGenerationId alphaId =
                publicationAlpha.captureCurrent().getDispatchGeneration().getGenerationId();
        RegistryGenerationId betaId =
                publicationBeta.captureCurrent().getDispatchGeneration().getGenerationId();

        assertEquals(alphaId.getRuntimeId(), "runtime-alpha");
        assertEquals(betaId.getRuntimeId(), "runtime-beta");
        assertFalse(alphaId.equals(betaId));
    }

    @Test
    public void sessionFactoryUsesPinnedGenerationOnSharedCoreRuntime() throws Exception {
        try (CoreRuntime runtime = CoreRuntime.builder().runtimeId("runtime-f").build()) {
            RuntimePluginRegistryGeneration generation =
                    RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-f");
            RuntimePluginFactory firstFactory = generation.createPluginFactory(runtime);
            RuntimePluginRegistryGeneration.Publication publication =
                    RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-f");
            Map<String, Class<? extends Plugin>> bindings =
                    new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
            bindings.put("csv.read", SetVarPlugin.class);
            PluginDescriptorRegistryComposer.CompositionResult composed =
                    PluginDescriptorRegistryComposer.composeWithExternal(
                            null, List.of(externalCsv()), List.of(), null);
            publication.tryPublish(composed, bindings);

            RuntimePluginRegistryGeneration published = publication.captureCurrent();
            assertFalse(published.getDispatchGeneration().getGenerationId()
                    .equals(generation.getDispatchGeneration().getGenerationId()));

            RuntimePluginFactory secondFactory = published.createPluginFactory(runtime);
            assertFalse(firstFactory.getGeneration().getGenerationId()
                    .equals(secondFactory.getGeneration().getGenerationId()));
            assertFalse(secondFactory.getGeneration().contains("csv")
                    && firstFactory.getGeneration().contains("csv")
                    && firstFactory.getGeneration().getGenerationId()
                            .equals(secondFactory.getGeneration().getGenerationId()));
        }
    }

    private static <T extends Throwable> void expectThrows(Class<T> expectedType, Runnable action) {
        Throwable actual = null;
        try {
            action.run();
        } catch (Throwable thrown) {
            actual = thrown;
        }
        if (actual == null) {
            fail("Expected " + expectedType.getName() + " to be thrown");
        }
        assertTrue(expectedType.isInstance(actual),
                "Expected " + expectedType.getName() + " but caught " + actual.getClass().getName());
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