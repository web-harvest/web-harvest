/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Outcome of one deterministic managed-extension reconciliation pass.
 *
 * @param desiredStateFingerprint digest of sorted logical-id to content-digest bindings
 * @param artifacts promoted artifacts keyed by logical artifact id
 * @param changeKind per-artifact change classification for this pass
 * @param descriptors provider descriptors successfully scanned in this pass
 * @param scanResults descriptor scan outcome keyed by logical artifact id
 * @param diagnostics reconciliation-level diagnostics
 */
public record ManagedExtensionReconcileResult(
        ArtifactContentDigest desiredStateFingerprint,
        Map<String, PromotedArtifact> artifacts,
        Map<String, ChangeKind> changeKind,
        List<PluginProviderDescriptor> descriptors,
        Map<String, JarPluginDescriptorReader.DescriptorScanResult> scanResults,
        List<ReconcileDiagnostic> diagnostics) {

    /** Artifact change classification between reconciliation passes. */
    public enum ChangeKind {
        /** Artifact appeared in desired state. */
        ADDED,
        /** Same logical id with different content digest. */
        UPDATED,
        /** Same logical id and digest as the previous pass. */
        UNCHANGED,
        /** Artifact removed from desired state. */
        REMOVED
    }

    /** Validates reconcile result fields. */
    public ManagedExtensionReconcileResult {
        desiredStateFingerprint = Objects.requireNonNull(desiredStateFingerprint, "desiredStateFingerprint");
        artifacts = Map.copyOf(Objects.requireNonNull(artifacts, "artifacts"));
        changeKind = Map.copyOf(Objects.requireNonNull(changeKind, "changeKind"));
        descriptors = List.copyOf(Objects.requireNonNull(descriptors, "descriptors"));
        scanResults = Map.copyOf(Objects.requireNonNull(scanResults, "scanResults"));
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
    }
}