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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class RuntimePluginRegistryGenerationTest {

    @Test
    public void tupleBindsSnapshotMetadataAndDispatch() {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("runtime-a");
        assertNotNull(generation.getSnapshot());
        assertEquals(
                generation.getMetadataCatalog().getGenerationId(),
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
        assertNotEquals(
                attempt.active().getSnapshot().generationId(),
                initial.getSnapshot().generationId());
        assertEquals(
                attempt.active().getMetadataCatalog().getGenerationId(),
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
        assertNotEquals(capturedAfter.getSnapshot().generationId(),
                capturedBefore.getSnapshot().generationId());
    }

    @Test
    public void concurrentCaptureObservesStablePublishedReference() throws Exception {
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("runtime-e");
        CountDownLatch publishStarted = new CountDownLatch(1);
        CountDownLatch releasePublish = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            Map<String, Class<? extends Plugin>> bindings =
                    new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
            bindings.put("csv.read", SetVarPlugin.class);
            PluginDescriptorRegistryComposer.CompositionResult composed =
                    PluginDescriptorRegistryComposer.composeWithExternal(
                            null, List.of(externalCsv()), List.of(), null);

            executor.submit(() -> {
                publishStarted.countDown();
                try {
                    releasePublish.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                publication.tryPublish(composed, bindings);
            });

            assertTrue(publishStarted.await(5, TimeUnit.SECONDS));
            AtomicReference<RuntimePluginRegistryGeneration> observed = new AtomicReference<>();
            for (int i = 0; i < 20; i++) {
                executor.submit(() -> observed.set(publication.captureCurrent()));
            }
            releasePublish.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            RuntimePluginRegistryGeneration first = observed.get();
            assertNotNull(first);
            assertEquals(publication.captureCurrent().getSnapshot().generationId(),
                    first.getSnapshot().generationId());
        } finally {
            executor.shutdownNow();
        }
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
            assertNotEquals(
                    published.getDispatchGeneration().getGenerationId(),
                    generation.getDispatchGeneration().getGenerationId());

            RuntimePluginFactory secondFactory = published.createPluginFactory(runtime);
            assertNotEquals(
                    firstFactory.getGeneration().getGenerationId(),
                    secondFactory.getGeneration().getGenerationId());
            assertFalse(secondFactory.getGeneration().contains("csv")
                    && firstFactory.getGeneration().contains("csv")
                    && firstFactory.getGeneration().getGenerationId()
                            .equals(secondFactory.getGeneration().getGenerationId()));
        }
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