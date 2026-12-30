/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.runtime.extension.policy.ExtensionPolicyDiagnostic;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Outcome of one explicit managed-extension registry publication attempt.
 *
 * @param kind publication disposition
 * @param reconcile reconciliation pass that drove the attempt
 * @param publicationAttempt runtime publication result when publication was attempted
 * @param composition composition outcome when publication was attempted
 * @param policyDiagnostics denial diagnostics for providers excluded by host policy
 */
public record ManagedExtensionPublicationOutcome(
        Kind kind,
        ManagedExtensionReconcileResult reconcile,
        RuntimePluginRegistryGeneration.Publication.Attempt publicationAttempt,
        PluginDescriptorRegistryComposer.CompositionResult composition,
        List<ExtensionPolicyDiagnostic> policyDiagnostics) {

    /** Publication disposition. */
    public enum Kind {
        /** Desired state and admitted providers are unchanged since the last successful publish. */
        SKIPPED_NO_OP,
        /** A new generation was published successfully. */
        PUBLISHED,
        /** Descriptor composition rejected the candidate; last-known-good generation is unchanged. */
        COMPOSITION_REJECTED,
        /** Runtime publication rejected the composed snapshot; last-known-good generation is unchanged. */
        PUBLICATION_REJECTED
    }

    /** Validates outcome invariants. */
    public ManagedExtensionPublicationOutcome {
        kind = Objects.requireNonNull(kind, "kind");
        reconcile = Objects.requireNonNull(reconcile, "reconcile");
        policyDiagnostics = List.copyOf(Objects.requireNonNull(policyDiagnostics, "policyDiagnostics"));
        if (kind == Kind.SKIPPED_NO_OP) {
            if (publicationAttempt != null || composition != null) {
                throw new IllegalArgumentException("skipped outcome must not carry publication artifacts");
            }
        }
        if (kind == Kind.PUBLISHED && publicationAttempt == null) {
            throw new IllegalArgumentException("published outcome requires a publication attempt");
        }
        if ((kind == Kind.COMPOSITION_REJECTED || kind == Kind.PUBLICATION_REJECTED)
                && composition == null && publicationAttempt == null) {
            throw new IllegalArgumentException("rejected outcome requires composition or publication evidence");
        }
    }

    /**
     * Returns the publication attempt when present.
     *
     * @return optional attempt
     */
    public Optional<RuntimePluginRegistryGeneration.Publication.Attempt> attempt() {
        return Optional.ofNullable(publicationAttempt);
    }

    /**
     * Returns the composition result when present.
     *
     * @return optional composition
     */
    public Optional<PluginDescriptorRegistryComposer.CompositionResult> compositionResult() {
        return Optional.ofNullable(composition);
    }

    /**
     * Returns the active registry snapshot after this outcome.
     *
     * @param publication publication boundary
     * @return active snapshot
     */
    public ImmutablePluginDescriptorRegistry.Snapshot activeSnapshot(
            RuntimePluginRegistryGeneration.Publication publication) {
        return publication.captureCurrent().getSnapshot();
    }
}