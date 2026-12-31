package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.ConfigPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.policy.CanonicalPluginPermissions;
import org.webharvest.runtime.extension.policy.ExternalExtensionProviderGrant;
import org.webharvest.runtime.extension.policy.ManagedExtensionHostPolicy;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ManagedExtensionRegistryPublisherTest {

    @Test
    public void publishManagedExtensions_addUpdateRemoveReadd_publishesWhenPolicyAdmits()
            throws Exception {
        Path root = Files.createTempDirectory("publisher-lifecycle");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        ManagedExtensionRegistryPublisher publisher = new ManagedExtensionRegistryPublisher();
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("publisher-lifecycle");
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        ManagedExtensionHostPolicy policy = policyForIncomingJar(directory, "a.jar");
        ManagedExtensionPublicationOutcome added = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(added.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        RegistryGenerationId afterAdd = publisher.currentDispatchGenerationId(publication);

        ManagedExtensionPublicationOutcome unchanged = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(unchanged.kind(), ManagedExtensionPublicationOutcome.Kind.SKIPPED_NO_OP);
        assertEquals(publisher.currentDispatchGenerationId(publication), afterAdd);

        Files.delete(directory.incomingDir().resolve("a.jar"));
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        Files.writeString(directory.incomingDir().resolve("a.jar"), "updated-bytes");
        policy = policyForIncomingJar(directory, "a.jar");
        ManagedExtensionPublicationOutcome corruptUpdate = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(corruptUpdate.kind(), ManagedExtensionPublicationOutcome.Kind.SKIPPED_NO_OP);
        assertEquals(
                corruptUpdate.reconcile().changeKind().get("a.jar"),
                ManagedExtensionReconcileResult.ChangeKind.UNCHANGED);

        TestExtensionJarBuilder.writeJar(
                directory.incomingDir(),
                "a.jar",
                TestExtensionJarBuilder.providersJsonWithDigest(
                        "sha256:1111111111111111111111111111111111111111111111111111111111111111")
                        .replace("\"1.0.0\"", "\"2.0.0\""));
        policy = policyForIncomingJar(directory, "a.jar");
        ManagedExtensionPublicationOutcome updated = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(updated.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertFalse(publisher.currentDispatchGenerationId(publication).equals(afterAdd));

        Files.delete(directory.incomingDir().resolve("a.jar"));
        ManagedExtensionPublicationOutcome removed = publisher.publishManagedExtensions(
                directory,
                new ManagedExtensionHostPolicy(CanonicalPluginPermissions.all()),
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(removed.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertEquals(
                removed.reconcile().changeKind().get("a.jar"),
                ManagedExtensionReconcileResult.ChangeKind.REMOVED);

        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        ManagedExtensionPublicationOutcome readded = publisher.publishManagedExtensions(
                directory,
                policyForIncomingJar(directory, "a.jar"),
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(readded.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertEquals(
                readded.reconcile().changeKind().get("a.jar"),
                ManagedExtensionReconcileResult.ChangeKind.ADDED);
    }

    @Test
    public void publishManagedExtensions_deniedProviders_excludedFromGeneration() throws Exception {
        Path root = Files.createTempDirectory("publisher-deny");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "allowed.jar");
        TestExtensionJarBuilder.writeJar(
                directory.incomingDir(),
                "denied.jar",
                deniedProvidersJson());

        ManagedExtensionRegistryPublisher publisher = new ManagedExtensionRegistryPublisher();
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("publisher-deny");
        ManagedExtensionHostPolicy policy = openPolicyForId("com.example.csv");

        ManagedExtensionPublicationOutcome outcome = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                csvBindingResolver(),
                List.of(),
                null);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLISHED);
        assertFalse(outcome.policyDiagnostics().isEmpty());
        assertTrue(hasPluginId(publication, "csv.read"));
        assertFalse(hasPluginId(publication, "denied.plugin"));
    }

    @Test
    public void publishManagedExtensions_compositionRejected_preservesLastKnownGood() throws Exception {
        Path root = Files.createTempDirectory("publisher-compose-reject");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "one.jar");
        TestExtensionJarBuilder.writeJar(directory.incomingDir(), "two.jar", duplicateCsvProvidersJson());

        ManagedExtensionRegistryPublisher publisher = new ManagedExtensionRegistryPublisher();
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("publisher-compose-reject");
        ImmutablePluginDescriptorRegistry.Snapshot before =
                publication.captureCurrent().getSnapshot();

        ManagedExtensionReconcileResult scanned = new ManagedExtensionReconciler().reconcile(directory);
        ManagedExtensionHostPolicy policy = policyAdmittingAll(scanned.descriptors());
        ManagedExtensionPublicationOutcome outcome = publisher.publishManagedExtensions(
                directory,
                policy,
                publication,
                providers -> {
                    Map<String, Class<? extends Plugin>> bindings = new HashMap<>();
                    bindings.put("csv.read", SetVarPlugin.class);
                    bindings.put("csv.duplicate", SetVarPlugin.class);
                    return bindings;
                },
                List.of(),
                null);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.COMPOSITION_REJECTED);
        assertEquals(publication.captureCurrent().getSnapshot().generationId(), before.generationId());
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void publishManagedExtensions_builtinPluginIdBindingCollision_fails() throws Exception {
        Path root = Files.createTempDirectory("publisher-binding-collision");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");

        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("publisher-binding-collision");
        ManagedExtensionRegistryPublisher publisher = new ManagedExtensionRegistryPublisher();
        publisher.publishManagedExtensions(
                directory,
                policyForIncomingJar(directory, "a.jar"),
                publication,
                admitted -> Map.of("core.set-var", ConfigPlugin.class),
                List.of(),
                null);
    }

    @Test
    public void publishManagedExtensions_publicationRejected_preservesDispatchLifetime() throws Exception {
        Path root = Files.createTempDirectory("publisher-publish-reject");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");

        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("publisher-publish-reject");
        RegistryGenerationId before = publication.captureCurrent().getDispatchGeneration().getGenerationId();

        ManagedExtensionRegistryPublisher publisher = new ManagedExtensionRegistryPublisher();
        ManagedExtensionPublicationOutcome outcome = publisher.publishManagedExtensions(
                directory,
                policyForIncomingJar(directory, "a.jar"),
                publication,
                admitted -> Map.of(),
                List.of(),
                null);
        assertEquals(outcome.kind(), ManagedExtensionPublicationOutcome.Kind.PUBLICATION_REJECTED);
        assertEquals(
                publication.captureCurrent().getDispatchGeneration().getGenerationId(),
                before);
        ManagedExtensionReconcileResult secondPass =
                publisher.reconciler().reconcile(directory);
        assertEquals(
                secondPass.changeKind().get("a.jar"),
                ManagedExtensionReconcileResult.ChangeKind.ADDED);
    }

    private static boolean hasPluginId(
            RuntimePluginRegistryGeneration.Publication publication,
            String pluginId) {
        return publication.captureCurrent().getSnapshot().projection().components().stream()
                .anyMatch(component -> component.pluginId().equals(pluginId));
    }

    private static ManagedExtensionHostPolicy policyAdmittingAll(
            List<PluginProviderDescriptor> descriptors) {
        ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(CanonicalPluginPermissions.all());
        for (PluginProviderDescriptor descriptor : descriptors) {
            policy.enableExternalProvider(descriptor.providerId());
            policy.grantExternal(new ExternalExtensionProviderGrant(
                    descriptor.providerId(),
                    ArtifactContentDigest.parse(descriptor.artifactDigest()),
                    Set.of()));
        }
        return policy;
    }

    private static ManagedExtensionHostPolicy policyForIncomingJar(
            ManagedExtensionDirectory directory,
            String jarName) throws Exception {
        Path incoming = directory.incomingDir().resolve(jarName);
        PromotedArtifact artifact = directory.promoteIncoming(incoming, jarName);
        return policyAdmittingAll(
                JarPluginDescriptorReader.scan(directory, artifact).providers());
    }

    private static ManagedExtensionHostPolicy openPolicyForId(String providerId) throws Exception {
        Path scratch = Files.createTempDirectory("policy-scratch");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(scratch);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "probe.jar");
        PromotedArtifact artifact = directory.promoteIncoming(
                directory.incomingDir().resolve("probe.jar"),
                "probe.jar");
        PluginProviderDescriptor external =
                JarPluginDescriptorReader.scan(directory, artifact).providers().get(0);
        ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(CanonicalPluginPermissions.all());
        if (providerId.equals(external.providerId())) {
            policy.enableExternalProvider(providerId);
            policy.grantExternal(new ExternalExtensionProviderGrant(
                    external.providerId(),
                    artifact.contentDigest(),
                    Set.of()));
        }
        return policy;
    }

    private static ManagedExtensionDispatchBindingResolver csvBindingResolver() {
        return admitted -> {
            boolean admitsCsv = admitted.stream().anyMatch(
                    provider -> provider.components().stream()
                            .anyMatch(component -> component.pluginId().equals("csv.read")));
            return admitsCsv ? Map.of("csv.read", SetVarPlugin.class) : Map.of();
        };
    }

    private static String deniedProvidersJson() {
        return ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"com.example.denied\","
                + "\"providerVersion\":\"1.0.0\","
                + "\"descriptorVersion\":\"1\","
                + "\"spiVersion\":\"1.0.0-preview\","
                + "\"coreCompatibility\":{\"minimumInclusive\":\"2.3.1\",\"maximumExclusive\":\"\"},"
                + "\"artifactId\":\"denied\","
                + "\"artifactDigest\":\"sha256:0000000000000000000000000000000000000000000000000000000000000000\","
                + "\"sourceId\":\"denied\","
                + "\"components\":[{"
                + "\"pluginId\":\"denied.plugin\","
                + "\"factoryId\":\"denied.factory\","
                + "\"xmlName\":{\"namespaceUri\":\"\",\"localName\":\"denied\"},"
                + "\"invocationMode\":\"SERIALIZED\""
                + "}]"
                + "}]"
                + "}";
    }

    private static String duplicateCsvProvidersJson() {
        String component = ""
                + "\"pluginId\":\"csv.duplicate\","
                + "\"factoryId\":\"csv.duplicate.factory\","
                + "\"xmlName\":{\"namespaceUri\":\"urn:example:csv\",\"localName\":\"csv\"},"
                + "\"invocationMode\":\"SERIALIZED\"";
        return ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"com.example.duplicate\","
                + "\"providerVersion\":\"1.0.0\","
                + "\"descriptorVersion\":\"1\","
                + "\"spiVersion\":\"1.0.0-preview\","
                + "\"coreCompatibility\":{\"minimumInclusive\":\"2.3.1\",\"maximumExclusive\":\"\"},"
                + "\"artifactId\":\"dup\","
                + "\"artifactDigest\":\"sha256:0000000000000000000000000000000000000000000000000000000000000000\","
                + "\"sourceId\":\"dup\","
                + "\"components\":[{" + component + "}]"
                + "}]"
                + "}";
    }
}