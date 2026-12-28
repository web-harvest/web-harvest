package org.webharvest.runtime.service;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.events.SessionStartedEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;

/** Service-level registry generation capture and session pinning. */
public class WebHarvestServiceGenerationPinningTest {

    private WebHarvestServiceImpl service;

    @AfterMethod
    public void tearDown() throws InterruptedException {
        if (service != null && !service.isShutdown()) {
            service.shutdown();
        }
    }

    @Test
    public void runningSessionRemainsPinnedAfterPublication() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch firstRunning = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        eventBus.register(new Object() {
            @Subscribe
            @AllowConcurrentEvents
            public void onStarted(SessionStartedEvent event) {
                firstRunning.countDown();
                try {
                    releaseFirst.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        service = new WebHarvestServiceImpl(
                Executors.newSingleThreadExecutor(),
                new org.webharvest.runtime.session.SessionRegistryImpl(),
                org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus),
                RuntimeRegistrationLifecycle.none(),
                new org.webharvest.runtime.resource.RuntimeResourceManager(),
                null);
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsync(config, null, null);
        assertTrue(firstRunning.await(10, TimeUnit.SECONDS));
        String pinnedBeforePublish = service.pinnedRegistryGenerationIdForTest(first.getSessionId());

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        assertTrue(publication.tryPublish(
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null),
                bindings).accepted());

        String currentGenerationId = publication.captureCurrent().getSnapshot().generationId();
        assertNotEquals(currentGenerationId, pinnedBeforePublish);
        assertEquals(service.pinnedRegistryGenerationIdForTest(first.getSessionId()), pinnedBeforePublish);

        ScraperSession second = service.executeAsync(config, null, null);
        assertEquals(service.pinnedRegistryGenerationIdForTest(second.getSessionId()), currentGenerationId);

        releaseFirst.countDown();
        assertTrue(service.shutdown());
    }

    @Test
    public void admissionCapturePinsGenerationBeforeWorkerStarts() throws Exception {
        EventBus eventBus = new EventBus();
        CountDownLatch firstRunning = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        eventBus.register(new Object() {
            @Subscribe
            @AllowConcurrentEvents
            public void onStarted(SessionStartedEvent event) {
                firstRunning.countDown();
                try {
                    releaseFirst.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        service = new WebHarvestServiceImpl(
                Executors.newSingleThreadExecutor(),
                new org.webharvest.runtime.session.SessionRegistryImpl(),
                org.webharvest.ioc.GuavaEventBusRuntimeEventPort.borrow(eventBus),
                RuntimeRegistrationLifecycle.none(),
                new org.webharvest.runtime.resource.RuntimeResourceManager(),
                null);
        Config config = mock(Config.class);

        ScraperSession first = service.executeAsync(config, null, null);
        String firstPinned = service.pinnedRegistryGenerationIdForTest(first.getSessionId());

        RuntimePluginRegistryGeneration.Publication publication = service.registryPublicationForTest();
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", SetVarPlugin.class);
        assertTrue(publication.tryPublish(
                PluginDescriptorRegistryComposer.composeWithExternal(
                        null, List.of(externalCsv()), List.of(), null),
                bindings).accepted());

        ScraperSession second = service.executeAsync(config, null, null);
        assertNotEquals(
                service.pinnedRegistryGenerationIdForTest(second.getSessionId()),
                firstPinned);

        assertTrue(firstRunning.await(10, TimeUnit.SECONDS));
        assertEquals(service.pinnedRegistryGenerationIdForTest(first.getSessionId()), firstPinned);
        releaseFirst.countDown();
        service.shutdown();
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