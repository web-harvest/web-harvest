/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginCapabilityDescriptor;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginDispatchClassBindingMerge;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.policy.ExtensionPolicyDiagnostic;
import org.webharvest.runtime.extension.policy.ExtensionProviderAdmission;
import org.webharvest.runtime.extension.policy.ManagedExtensionHostPolicy;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Explicit reconcile-and-publish pipeline for managed extension artifacts.
 *
 * <p>Maps reconciliation results through {@link ManagedExtensionHostPolicy}, composes a candidate
 * generation, and publishes through {@link RuntimePluginRegistryGeneration.Publication}. The
 * reconciler baseline advances only after successful publication. Unchanged desired state with
 * unchanged admitted providers does not issue a new dispatch lifetime.</p>
 */
public final class ManagedExtensionRegistryPublisher {

    private final ManagedExtensionReconciler reconciler;
    private ArtifactContentDigest lastPublishedDesiredFingerprint;
    private String lastPublishedAdmissionDigest;

    /**
     * Creates a publisher with a dedicated reconciler instance.
     */
    public ManagedExtensionRegistryPublisher() {
        this(new ManagedExtensionReconciler());
    }

    /**
     * Creates a publisher sharing the supplied reconciler.
     *
     * @param reconciler reconciler whose baseline advances only after successful publication
     */
    public ManagedExtensionRegistryPublisher(ManagedExtensionReconciler reconciler) {
        this.reconciler = Objects.requireNonNull(reconciler, "reconciler");
    }

    /**
     * Returns the reconciler used by this publisher.
     *
     * @return reconciler instance
     */
    public ManagedExtensionReconciler reconciler() {
        return reconciler;
    }

    /**
     * Reconciles the managed directory and attempts explicit publication when the candidate
     * generation differs from the last successful publish.
     *
     * @param directory managed extension directory
     * @param policy host policy applied to scanned providers
     * @param publication runtime publication boundary
     * @param bindingResolver injected dispatch bindings for external providers
     * @param capabilities semantic capability declarations
     * @param hostCompatibility optional host compatibility policy
     * @return publication outcome
     * @throws IOException when reconciliation cannot read incoming artifacts
     */
    public ManagedExtensionPublicationOutcome publishManagedExtensions(
            ManagedExtensionDirectory directory,
            ManagedExtensionHostPolicy policy,
            RuntimePluginRegistryGeneration.Publication publication,
            ManagedExtensionDispatchBindingResolver bindingResolver,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) throws IOException {
        ManagedExtensionReconcileResult reconcile = reconciler.reconcile(directory);
        return publishReconcileResult(
                reconcile,
                policy,
                publication,
                bindingResolver,
                capabilities,
                hostCompatibility);
    }

    /**
     * Applies host policy to a reconciliation pass and attempts publication when required.
     *
     * @param reconcile reconciliation pass
     * @param policy host policy applied to scanned providers
     * @param publication runtime publication boundary
     * @param bindingResolver injected dispatch bindings for external providers
     * @param capabilities semantic capability declarations
     * @param hostCompatibility optional host compatibility policy
     * @return publication outcome
     */
    public ManagedExtensionPublicationOutcome publishReconcileResult(
            ManagedExtensionReconcileResult reconcile,
            ManagedExtensionHostPolicy policy,
            RuntimePluginRegistryGeneration.Publication publication,
            ManagedExtensionDispatchBindingResolver bindingResolver,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) {
        Objects.requireNonNull(reconcile, "reconcile");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(publication, "publication");
        Objects.requireNonNull(bindingResolver, "bindingResolver");
        Objects.requireNonNull(capabilities, "capabilities");

        if (mustRetainLastKnownGoodGeneration(reconcile)) {
            return new ManagedExtensionPublicationOutcome(
                    ManagedExtensionPublicationOutcome.Kind.SKIPPED_NO_OP,
                    reconcile,
                    null,
                    null,
                    List.of());
        }
        AdmissionSelection selection = selectAdmittedProviders(reconcile.descriptors(), policy);
        String admissionDigest = admissionDigest(selection.admitted());
        if (isNoOp(reconcile.desiredStateFingerprint(), admissionDigest)) {
            return new ManagedExtensionPublicationOutcome(
                    ManagedExtensionPublicationOutcome.Kind.SKIPPED_NO_OP,
                    reconcile,
                    null,
                    null,
                    selection.policyDiagnostics());
        }

        ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood =
                publication.captureCurrent().getSnapshot();
        PluginDescriptorRegistryComposer.CompositionResult composition =
                PluginDescriptorRegistryComposer.composeWithExternal(
                        lastKnownGood,
                        selection.admitted(),
                        capabilities,
                        hostCompatibility);
        if (!composition.accepted()) {
            return new ManagedExtensionPublicationOutcome(
                    ManagedExtensionPublicationOutcome.Kind.COMPOSITION_REJECTED,
                    reconcile,
                    null,
                    composition,
                    selection.policyDiagnostics());
        }

        Map<String, Class<? extends Plugin>> classesByPluginId =
                mergedDispatchBindings(reconcile, selection.admitted(), bindingResolver);
        RuntimePluginRegistryGeneration.Publication.Attempt attempt =
                publication.tryPublish(composition, classesByPluginId);
        if (!attempt.accepted()) {
            return new ManagedExtensionPublicationOutcome(
                    ManagedExtensionPublicationOutcome.Kind.PUBLICATION_REJECTED,
                    reconcile,
                    attempt,
                    composition,
                    selection.policyDiagnostics());
        }

        reconciler.commitBaseline(reconcile);
        lastPublishedDesiredFingerprint = reconcile.desiredStateFingerprint();
        lastPublishedAdmissionDigest = admissionDigest;
        return new ManagedExtensionPublicationOutcome(
                ManagedExtensionPublicationOutcome.Kind.PUBLISHED,
                reconcile,
                attempt,
                composition,
                selection.policyDiagnostics());
    }

    /**
     * Returns the dispatch lifetime id captured before and after an explicit publish for testing.
     *
     * @param publication publication boundary
     * @return active dispatch generation id
     */
    public RegistryGenerationId currentDispatchGenerationId(
            RuntimePluginRegistryGeneration.Publication publication) {
        return publication.captureCurrent().getDispatchGeneration().getGenerationId();
    }

    private static boolean mustRetainLastKnownGoodGeneration(ManagedExtensionReconcileResult reconcile) {
        for (Map.Entry<String, JarPluginDescriptorReader.DescriptorScanResult> entry
                : reconcile.scanResults().entrySet()) {
            if (entry.getValue().accepted()) {
                continue;
            }
            ManagedExtensionReconcileResult.ChangeKind changeKind =
                    reconcile.changeKind().get(entry.getKey());
            if (changeKind == ManagedExtensionReconcileResult.ChangeKind.UNCHANGED) {
                return true;
            }
        }
        return false;
    }

    private boolean isNoOp(ArtifactContentDigest desiredFingerprint, String admissionDigest) {
        return lastPublishedDesiredFingerprint != null
                && lastPublishedAdmissionDigest != null
                && lastPublishedDesiredFingerprint.equals(desiredFingerprint)
                && lastPublishedAdmissionDigest.equals(admissionDigest);
    }

    private static AdmissionSelection selectAdmittedProviders(
            List<PluginProviderDescriptor> discovered,
            ManagedExtensionHostPolicy policy) {
        List<PluginProviderDescriptor> admitted = new ArrayList<>();
        List<ExtensionPolicyDiagnostic> policyDiagnostics = new ArrayList<>();
        for (PluginProviderDescriptor descriptor : discovered) {
            ExtensionProviderAdmission admission = policy.admission(descriptor);
            if (admission.executable()) {
                admitted.add(descriptor);
            } else {
                admission.denial().ifPresent(policyDiagnostics::add);
            }
        }
        admitted.sort(Comparator.comparing(PluginProviderDescriptor::providerId));
        return new AdmissionSelection(List.copyOf(admitted), List.copyOf(policyDiagnostics));
    }

    private static String admissionDigest(List<PluginProviderDescriptor> admitted) {
        List<String> segments = new ArrayList<>(admitted.size());
        for (PluginProviderDescriptor descriptor : admitted) {
            segments.add(descriptor.providerId() + '@' + descriptor.artifactDigest());
        }
        TreeMap<String, String> ordered = new TreeMap<>();
        for (String segment : segments) {
            ordered.put(segment, segment);
        }
        String joined = String.join("\n", ordered.values());
        return ArtifactContentDigest.sha256OfBytes(joined.getBytes(StandardCharsets.UTF_8)).value();
    }

    private static Map<String, Class<? extends Plugin>> mergedDispatchBindings(
            ManagedExtensionReconcileResult reconcile,
            List<PluginProviderDescriptor> admitted,
            ManagedExtensionDispatchBindingResolver bindingResolver) {
        if (bindingResolver instanceof ManagedExtensionSpiDispatchBindingResolver spiResolver) {
            spiResolver.attachReconcile(reconcile);
        }
        Map<String, Class<? extends Plugin>> externalBindings =
                bindingResolver.bindingsFor(admitted);
        Objects.requireNonNull(externalBindings, "externalBindings");
        return PluginDispatchClassBindingMerge.mergeCopy(
                CoreBuiltinPluginClassBindings.classesByPluginId(),
                externalBindings);
    }

    private record AdmissionSelection(
            List<PluginProviderDescriptor> admitted,
            List<ExtensionPolicyDiagnostic> policyDiagnostics) {
    }
}