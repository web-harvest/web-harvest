package org.webharvest.runtime.service;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.extension.artifact.ManagedExtensionDirectory;
import org.webharvest.runtime.extension.artifact.ManagedExtensionPublicationOutcome;
import org.webharvest.runtime.extension.artifact.ManagedExtensionRegistryPublisher;
import org.webharvest.runtime.extension.artifact.TestExtensionJarBuilder;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;
import org.webharvest.runtime.extension.policy.ExternalExtensionProviderGrant;
import org.webharvest.runtime.extension.policy.ManagedExtensionHostPolicy;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;

/** Service-level pinning while managed-extension publication runs explicitly. */
public class ManagedExtensionRegistryPublisherServiceTest {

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
    public void inFlightSession_keepsPinnedGenerationAfterManagedPublish() throws Exception {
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
        var config = mock(org.webharvest.definition.Config.class);
        var session = service.executeAsync(config, null, null);
        RegistryGenerationId pinned =
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId());

        Path root = Files.createTempDirectory("publisher-inflight");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        ManagedExtensionPublicationOutcome outcome = new ManagedExtensionRegistryPublisher()
                .publishManagedExtensions(
                        directory,
                        policyForCsv(directory),
                        service.registryPublicationForTest(),
                        admitted -> Map.of("csv.read", SetVarPlugin.class),
                        List.of(),
                        null);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertEquals(
                service.pinnedDispatchRegistryGenerationIdForTest(session.getSessionId()),
                pinned);

        releaseWorker.countDown();
    }

    @Test
    public void registryPinRemainsAdmissibleAfterManagedPublication() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        service = new WebHarvestServiceImpl(executor);
        var publication = service.registryPublicationForTest();
        RegistryGenerationId pinnedDispatch =
                publication.captureCurrent().getDispatchGeneration().getGenerationId();
        ResourceLedger.GenerationPin pin =
                service.pinRegistryGenerationForTest(
                        new ExecutionOwner(service.runtimeIdForTest(), "inflight-pin", 1),
                        pinnedDispatch);
        assertEquals(service.activeRegistryGenerationPinCountForTest(pinnedDispatch), 1);

        Path root = Files.createTempDirectory("publisher-pin");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        assertEquals(new ManagedExtensionRegistryPublisher().publishManagedExtensions(
                directory,
                policyForCsv(directory),
                publication,
                admitted -> Map.of("csv.read", SetVarPlugin.class),
                List.of(),
                null).kind(),
                ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertEquals(service.activeRegistryGenerationPinCountForTest(pinnedDispatch), 1);
        pin.close();
    }

    private static ManagedExtensionHostPolicy policyForCsv(ManagedExtensionDirectory directory)
            throws Exception {
        var artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("a.jar"),
                "a.jar");
        var external = org.webharvest.runtime.extension.artifact.JarPluginDescriptorReader
                .scan(directory, artifact).providers().get(0);
        ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(CanonicalPluginPermissions.all());
        policy.enableExternalProvider(external.providerId());
        policy.grantExternal(new ExternalExtensionProviderGrant(
                external.providerId(),
                artifact.contentDigest(),
                Set.of()));
        return policy;
    }
}