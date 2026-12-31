/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.registry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import org.webharvest.definition.CoreBuiltinSnapshotDispatch;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginRegistryMetadataCatalog;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.RuntimePluginFactory;

/**
 * Immutable runtime registry generation binding one descriptor {@link ImmutablePluginDescriptorRegistry.Snapshot}
 * to its metadata catalog projection and runtime {@link ImmutablePluginDispatchGeneration}.
 */
public final class RuntimePluginRegistryGeneration {

    private final ImmutablePluginDescriptorRegistry.Snapshot snapshot;
    private final PluginRegistryMetadataCatalog metadataCatalog;
    private final ImmutablePluginDispatchGeneration dispatchGeneration;
    private final Map<String, Class<? extends Plugin>> classesByPluginId;

    private RuntimePluginRegistryGeneration(
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            PluginRegistryMetadataCatalog metadataCatalog,
            ImmutablePluginDispatchGeneration dispatchGeneration,
            Map<String, Class<? extends Plugin>> classesByPluginId) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.metadataCatalog = Objects.requireNonNull(metadataCatalog, "metadataCatalog");
        this.dispatchGeneration = Objects.requireNonNull(dispatchGeneration, "dispatchGeneration");
        this.classesByPluginId = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(classesByPluginId, "classesByPluginId")));
        if (!snapshot.generationId().equals(metadataCatalog.generationId())) {
            throw new IllegalStateException(
                    "Metadata catalog generation does not match descriptor snapshot");
        }
    }

    /**
     * Bootstraps the authoritative built-in registry generation for {@code runtimeId}.
     *
     * @param runtimeId owning service/runtime identity
     * @return validated built-in generation tuple
     * @throws IllegalStateException when built-in composition or binding validation fails
     */
    public static RuntimePluginRegistryGeneration bootstrapBuiltIn(String runtimeId) {
        Objects.requireNonNull(runtimeId, "runtimeId");
        PluginDescriptorRegistryComposer.CompositionResult composed =
                PluginDescriptorRegistryComposer.composeBuiltInOnly(null, List.of(), null);
        if (!composed.accepted()) {
            throw new IllegalStateException(
                    "Built-in descriptor composition failed: " + composed.diagnostics());
        }
        CoreBuiltinPluginClassBindings.verifyMatchesCatalog();
        return fromSnapshot(
                runtimeId,
                composed.snapshot(),
                CoreBuiltinPluginClassBindings.classesByPluginId());
    }

    /**
     * Validates and materializes one generation tuple from a published snapshot and class bindings.
     *
     * @param runtimeId owning runtime identity used for dispatch generation scoping
     * @param snapshot published descriptor snapshot
     * @param classesByPluginId descriptor plugin id to implementation class bindings
     * @return immutable runtime generation
     * @throws IllegalStateException when bindings are incomplete, collide or otherwise invalid
     */
    public static RuntimePluginRegistryGeneration fromSnapshot(
            String runtimeId,
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            Map<String, Class<? extends Plugin>> classesByPluginId) {
        Objects.requireNonNull(runtimeId, "runtimeId");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(classesByPluginId, "classesByPluginId");
        PluginRegistryMetadataCatalog metadataCatalog =
                PluginRegistryMetadataCatalog.fromSnapshot(snapshot);
        String lifetimeValue = RegistryGenerationId.allocateNextLifetimeValue(runtimeId.trim());
        ImmutablePluginDispatchGeneration dispatchGeneration =
                CoreBuiltinSnapshotDispatch.dispatchBuilderFromSnapshot(snapshot, classesByPluginId)
                        .buildForRuntimeWithLifetime(runtimeId.trim(), lifetimeValue);
        return new RuntimePluginRegistryGeneration(
                snapshot, metadataCatalog, dispatchGeneration, classesByPluginId);
    }

    /**
     * Returns plugin id to implementation class bindings for this generation.
     *
     * @return immutable binding map
     */
    public Map<String, Class<? extends Plugin>> getClassesByPluginId() {
        return classesByPluginId;
    }

    /**
     * Returns the exact descriptor snapshot for this generation.
     *
     * @return immutable descriptor snapshot
     */
    public ImmutablePluginDescriptorRegistry.Snapshot getSnapshot() {
        return snapshot;
    }

    /**
     * Returns the metadata catalog projected from {@link #getSnapshot()}.
     *
     * @return metadata catalog
     */
    public PluginRegistryMetadataCatalog getMetadataCatalog() {
        return metadataCatalog;
    }

    /**
     * Returns the runtime dispatch generation derived from {@link #getSnapshot()}.
     *
     * @return dispatch generation scoped to the owning runtime id
     */
    public ImmutablePluginDispatchGeneration getDispatchGeneration() {
        return dispatchGeneration;
    }

    /**
     * Creates a session-scoped plugin factory that shares {@code runtime}'s lease owner and
     * construction ports while pinning dispatch to this generation.
     *
     * @param runtime open Core runtime supplying lease ownership
     * @return factory pinned to this generation
     * @throws IllegalStateException when generation runtime id does not match {@code runtime}
     */
    public RuntimePluginFactory createPluginFactory(CoreRuntime runtime) {
        Objects.requireNonNull(runtime, "runtime");
        String expectedRuntimeId = dispatchGeneration.getGenerationId().getRuntimeId();
        if (!expectedRuntimeId.equals(runtime.getRuntimeId())) {
            throw new IllegalStateException(
                    "Dispatch generation runtime id '" + expectedRuntimeId
                            + "' does not match CoreRuntime id '" + runtime.getRuntimeId() + "'");
        }
        return runtime.createPluginFactory(
                dispatchGeneration,
                PluginGenerationDispatchResolver.fromRegistryGeneration(this));
    }

    /**
     * Atomic publication and capture boundary for the service-managed runtime registry generation.
     */
    public static final class Publication {

        private final String runtimeId;
        private final Object publishLock = new Object();
        private volatile RuntimePluginRegistryGeneration current;
        private volatile Consumer<RegistryGenerationId> generationRetirementNotifier;

        private Publication(String runtimeId) {
            this.runtimeId = Objects.requireNonNull(runtimeId, "runtimeId");
            this.current = bootstrapBuiltIn(runtimeId);
        }

        /**
         * Creates a publication boundary bootstrapped from the built-in catalog.
         *
         * @param runtimeId owning runtime identity
         * @return publication handle
         */
        public static Publication forRuntime(String runtimeId) {
            return new Publication(runtimeId);
        }

        /**
         * Captures the currently published generation without participating in publication.
         *
         * @return active generation reference
         */
        public RuntimePluginRegistryGeneration captureCurrent() {
            return current;
        }

        /**
         * Captures the active generation while holding the publication lock so admission
         * cannot interleave with {@link #tryPublish} between read and session pin.
         *
         * @return active generation reference
         */
        public RuntimePluginRegistryGeneration captureCurrentForAdmission() {
            synchronized (publishLock) {
                return current;
            }
        }

        /**
         * Runs {@code action} while holding {@link #publishLock} against the active generation,
         * so {@link #tryPublish} cannot retire a generation between capture and ledger pin.
         *
         * @param action admission pin callback receiving active generation
         */
        public void whilePublishedForAdmission(
                Consumer<RuntimePluginRegistryGeneration> action) {
            Objects.requireNonNull(action, "action");
            synchronized (publishLock) {
                action.accept(current);
            }
        }

        /**
         * Returns a value from {@code action} while holding {@link #publishLock}.
         *
         * @param action callback receiving active generation
         * @param <T> result type
         * @return action result
         */
        public <T> T withPublishedForAdmission(
                Function<RuntimePluginRegistryGeneration, T> action) {
            Objects.requireNonNull(action, "action");
            synchronized (publishLock) {
                return action.apply(current);
            }
        }

        /**
         * Returns the runtime id bound to this publication boundary.
         *
         * @return runtime id
         */
        public String getRuntimeId() {
            return runtimeId;
        }

        /**
         * Registers a callback invoked inside {@link #publishLock} after a successful publication,
         * receiving the replaced dispatch {@link RegistryGenerationId}.
         *
         * @param generationRetirementNotifier callback or {@code null} to clear
         */
        public void setGenerationRetirementNotifier(
                Consumer<RegistryGenerationId> generationRetirementNotifier) {
            this.generationRetirementNotifier = generationRetirementNotifier;
        }

        private void notifyGenerationReplaced(RuntimePluginRegistryGeneration previous) {
            if (previous == null) {
                return;
            }
            Consumer<RegistryGenerationId> notifier = generationRetirementNotifier;
            if (notifier != null) {
                notifier.accept(previous.getDispatchGeneration().getGenerationId());
            }
        }

        /**
         * Attempts to publish a candidate generation built from {@code snapshot} and bindings.
         * Rejection preserves the previously captured generation.
         *
         * @param snapshot candidate descriptor snapshot
         * @param classesByPluginId candidate class bindings
         * @return publication outcome
         */
        public Attempt tryPublish(
                ImmutablePluginDescriptorRegistry.Snapshot snapshot,
                Map<String, Class<? extends Plugin>> classesByPluginId) {
            Objects.requireNonNull(snapshot, "snapshot");
            Objects.requireNonNull(classesByPluginId, "classesByPluginId");
            synchronized (publishLock) {
                RuntimePluginRegistryGeneration previous = current;
                try {
                    RuntimePluginRegistryGeneration next =
                            fromSnapshot(runtimeId, snapshot, classesByPluginId);
                    current = next;
                    notifyGenerationReplaced(previous);
                    return Attempt.accepted(previous, next);
                } catch (RuntimeException failure) {
                    return Attempt.rejected(previous, failure);
                }
            }
        }

        /**
         * Attempts to publish after a descriptor composition attempt.
         *
         * @param composition composition outcome
         * @param classesByPluginId class bindings for dispatch materialization
         * @return publication outcome
         */
        public Attempt tryPublish(
                PluginDescriptorRegistryComposer.CompositionResult composition,
                Map<String, Class<? extends Plugin>> classesByPluginId) {
            Objects.requireNonNull(composition, "composition");
            synchronized (publishLock) {
                RuntimePluginRegistryGeneration previous = current;
                if (!composition.accepted()) {
                    return Attempt.rejectedComposition(previous, composition.snapshot());
                }
                try {
                    RuntimePluginRegistryGeneration next =
                            fromSnapshot(runtimeId, composition.snapshot(), classesByPluginId);
                    current = next;
                    notifyGenerationReplaced(previous);
                    return Attempt.accepted(previous, next);
                } catch (RuntimeException failure) {
                    return Attempt.rejected(previous, failure);
                }
            }
        }

        /**
         * Outcome of one publication attempt.
         */
        public static final class Attempt {
            private final boolean accepted;
            private final RuntimePluginRegistryGeneration previous;
            private final RuntimePluginRegistryGeneration active;
            private final RuntimeException failure;

            private Attempt(
                    boolean accepted,
                    RuntimePluginRegistryGeneration previous,
                    RuntimePluginRegistryGeneration active,
                    RuntimeException failure) {
                this.accepted = accepted;
                this.previous = previous;
                this.active = active;
                this.failure = failure;
            }

            static Attempt accepted(
                    RuntimePluginRegistryGeneration previous,
                    RuntimePluginRegistryGeneration active) {
                return new Attempt(true, previous, active, null);
            }

            static Attempt rejected(
                    RuntimePluginRegistryGeneration previous,
                    RuntimeException failure) {
                return new Attempt(false, previous, previous, failure);
            }

            static Attempt rejectedComposition(
                    RuntimePluginRegistryGeneration previous,
                    ImmutablePluginDescriptorRegistry.Snapshot compositionSnapshot) {
                RuntimeException failure = new IllegalStateException(
                        "Descriptor composition rejected; generation id "
                                + compositionSnapshot.generationId());
                return new Attempt(false, previous, previous, failure);
            }

            /**
             * @return {@code true} when publication replaced the active generation
             */
            public boolean accepted() {
                return accepted;
            }

            /**
             * @return generation active immediately before this attempt
             */
            public RuntimePluginRegistryGeneration previous() {
                return previous;
            }

            /**
             * @return generation active after this attempt
             */
            public RuntimePluginRegistryGeneration active() {
                return active;
            }

            /**
             * @return rejection cause when {@link #accepted()} is {@code false}
             */
            public RuntimeException failure() {
                return failure;
            }
        }
    }
}