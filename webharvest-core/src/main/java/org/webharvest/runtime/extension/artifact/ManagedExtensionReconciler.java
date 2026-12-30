/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Deterministic desired-state reconciliation for a {@link ManagedExtensionDirectory}.
 *
 * <p>Performs promotion and descriptor-only scanning. It does not publish registry
 * generations, authorize providers, or load implementation classes.</p>
 */
public final class ManagedExtensionReconciler {

    private final Map<String, PromotedArtifact> previous = new LinkedHashMap<>();

    /**
     * Reconciles the current incoming directory snapshot against the previous pass.
     *
     * @param directory managed directory
     * @return reconciliation outcome including fingerprint and scan results
     * @throws IOException when incoming files cannot be read
     */
    public ManagedExtensionReconcileResult reconcile(ManagedExtensionDirectory directory) throws IOException {
        Objects.requireNonNull(directory, "directory");
        List<String> incomingIds = listIncomingArtifactIds(directory.incomingDir());
        Map<String, PromotedArtifact> current = new TreeMap<>();
        Map<String, ManagedExtensionReconcileResult.ChangeKind> changes = new TreeMap<>();
        List<ReconcileDiagnostic> diagnostics = new ArrayList<>();
        Map<String, JarPluginDescriptorReader.DescriptorScanResult> scanResults = new TreeMap<>();

        for (String logicalId : incomingIds) {
            Path incomingFile = directory.incomingDir().resolve(logicalId);
            try {
                PromotedArtifact promoted = directory.promoteIncoming(incomingFile, logicalId);
                JarPluginDescriptorReader.DescriptorScanResult scan =
                        JarPluginDescriptorReader.scan(directory, promoted);
                scanResults.put(logicalId, scan);
                if (!scan.accepted()) {
                    diagnostics.addAll(scan.diagnostics());
                    PromotedArtifact retained = previous.get(logicalId);
                    if (retained != null) {
                        current.put(logicalId, retained);
                        changes.put(logicalId, ManagedExtensionReconcileResult.ChangeKind.UNCHANGED);
                    } else {
                        current.put(logicalId, promoted);
                        changes.put(logicalId, classifyChange(logicalId, promoted));
                    }
                } else {
                    current.put(logicalId, promoted);
                    changes.put(logicalId, classifyChange(logicalId, promoted));
                }
            } catch (IOException | RuntimeException failure) {
                String message = failure.getMessage() == null ? "Promotion failed" : failure.getMessage();
                diagnostics.add(new ReconcileDiagnostic(
                        ReconcileDiagnostic.STAGING_INVALID,
                        logicalId,
                        message));
                scanResults.put(
                        logicalId,
                        JarPluginDescriptorReader.DescriptorScanResult.failure(List.of(
                                new ReconcileDiagnostic(
                                        ReconcileDiagnostic.STAGING_INVALID,
                                        logicalId,
                                        message))));
                PromotedArtifact retained = previous.get(logicalId);
                if (retained != null) {
                    current.put(logicalId, retained);
                    changes.put(logicalId, ManagedExtensionReconcileResult.ChangeKind.UNCHANGED);
                }
            }
        }

        for (String previousId : previous.keySet()) {
            if (!current.containsKey(previousId)) {
                changes.put(previousId, ManagedExtensionReconcileResult.ChangeKind.REMOVED);
            }
        }

        List<PluginProviderDescriptor> descriptors = new ArrayList<>();
        for (Map.Entry<String, JarPluginDescriptorReader.DescriptorScanResult> entry : scanResults.entrySet()) {
            if (entry.getValue().accepted()) {
                descriptors.addAll(entry.getValue().providers());
            }
        }

        ArtifactContentDigest fingerprint = fingerprint(current);
        return new ManagedExtensionReconcileResult(
                fingerprint,
                current,
                changes,
                List.copyOf(descriptors),
                scanResults,
                List.copyOf(diagnostics));
    }

    /**
     * Commits the artifact baseline after a successful managed-extension publication.
     *
     * @param result reconciliation outcome to persist as the last published desired state
     */
    public void commitBaseline(ManagedExtensionReconcileResult result) {
        Objects.requireNonNull(result, "result");
        previous.clear();
        previous.putAll(result.artifacts());
    }

    /**
     * Returns the fingerprint for an explicit artifact map (testing helper).
     *
     * @param artifacts logical id to promoted artifact
     * @return desired-state fingerprint
     */
    public static ArtifactContentDigest fingerprint(Map<String, PromotedArtifact> artifacts) {
        Objects.requireNonNull(artifacts, "artifacts");
        List<String> segments = new ArrayList<>();
        TreeMap<String, PromotedArtifact> sorted = new TreeMap<>(artifacts);
        for (Map.Entry<String, PromotedArtifact> entry : sorted.entrySet()) {
            segments.add(entry.getValue().contentDigest().fingerprintSegment(entry.getKey()));
        }
        String joined = String.join("\n", segments);
        return ArtifactContentDigest.sha256OfBytes(joined.getBytes(StandardCharsets.UTF_8));
    }

    private ManagedExtensionReconcileResult.ChangeKind classifyChange(
            String logicalId,
            PromotedArtifact promoted) {
        PromotedArtifact earlier = previous.get(logicalId);
        if (earlier == null) {
            return ManagedExtensionReconcileResult.ChangeKind.ADDED;
        }
        if (earlier.contentDigest().equals(promoted.contentDigest())) {
            return ManagedExtensionReconcileResult.ChangeKind.UNCHANGED;
        }
        return ManagedExtensionReconcileResult.ChangeKind.UPDATED;
    }

    private static List<String> listIncomingArtifactIds(Path incomingDir) throws IOException {
        List<String> ids = new ArrayList<>();
        if (!Files.isDirectory(incomingDir)) {
            return ids;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(incomingDir)) {
            for (Path entry : stream) {
                if (!Files.isRegularFile(entry)) {
                    continue;
                }
                String name = entry.getFileName().toString();
                if (!name.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    continue;
                }
                ids.add(name);
            }
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }
}