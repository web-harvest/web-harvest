package org.webharvest.semantic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.plugin.metadata.PluginDescriptor;
import org.webharvest.plugin.metadata.PluginMetadataCatalog;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginRegistryMetadataCatalog;
import org.webharvest.runtime.registry.RegistryGenerationDispatchAdmission;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Read-only index of Stage-1 plugin descriptors keyed by canonical
 * {@code (namespaceUri, localName)}.
 *
 * <p>Primary key collisions are stored as {@link PluginResolutionStatus#AMBIGUOUS}
 * and never resolved by silent pick. Runtime availability is separate from catalog
 * presence and reports only the namespace-unaware local-name registry probe.
 *
 * <p>Resolution algorithm (deterministic):
 * <ol>
 *   <li>Apply {@link ElementAliasTable} to the local name (default: none).</li>
 *   <li>Canonicalize namespace via {@link NamespaceAliasTable}.</li>
 *   <li>If the ambiguous multi-map has the key → {@code AMBIGUOUS}.</li>
 *   <li>If a unique descriptor exists → {@code RESOLVED} (+ scoped runtime availability status).</li>
 *   <li>Else if {@link OptionalPluginProfile} matches and {@code Class.forName} fails
 *       → {@code UNAVAILABLE_OPTIONAL}.</li>
 *   <li>Else if the same local name exists under other namespace(s) →
 *       {@code UNKNOWN_ELEMENT} with mismatch candidates.</li>
 *   <li>Else {@code UNKNOWN_ELEMENT}.</li>
 * </ol>
 */
public final class PluginDescriptorIndex {
    private final Map<IndexKey, Stage1PluginDescriptor> unique;
    private final Map<IndexKey, List<Stage1PluginDescriptor>> ambiguous;
    private final Map<String, List<Stage1PluginDescriptor>> byLocalName;
    private final NamespaceAliasTable namespaceAliases;
    private final ElementAliasTable elementAliases;
    private final OptionalPluginProfile optionalProfile;
    private final RuntimeAvailability runtimeAvailability;

    private PluginDescriptorIndex(Map<IndexKey, Stage1PluginDescriptor> unique,
            Map<IndexKey, List<Stage1PluginDescriptor>> ambiguous,
            Map<String, List<Stage1PluginDescriptor>> byLocalName,
            NamespaceAliasTable namespaceAliases,
            ElementAliasTable elementAliases,
            OptionalPluginProfile optionalProfile,
            RuntimeAvailability runtimeAvailability) {
        this.unique = unique;
        this.ambiguous = ambiguous;
        this.byLocalName = byLocalName;
        this.namespaceAliases = namespaceAliases;
        this.elementAliases = elementAliases;
        this.optionalProfile = optionalProfile;
        this.runtimeAvailability = runtimeAvailability;
    }

    /**
     * Builds an index from {@link PluginMetadataCatalog#getAllDescriptors()} using
     * core namespace defaults, an empty element-alias table, known optional extension
     * profile entries, and {@link CorePluginRegistry} for runtime availability.
     *
     * @return immutable index of the current catalog snapshot
     */
    public static PluginDescriptorIndex fromCatalog() {
        return builder()
                .descriptorsFromCatalog(PluginMetadataCatalog.getAllDescriptors())
                .namespaceAliases(NamespaceAliasTable.coreDefaults())
                .elementAliases(ElementAliasTable.empty())
                .optionalProfile(OptionalPluginProfile.knownExtensions())
                .runtimeAvailability(RuntimeAvailability.corePluginRegistry())
                .build();
    }

    /**
     * Indexes a prepared Stage-1 descriptor list with core defaults for aliases and
     * optional profile, and an injectable runtime-availability predicate.
     *
     * @param descriptors Stage-1 descriptors to index
     * @param runtimeAvailability predicate used for the local-name runtime registry probe
     * @return immutable index built from the supplied descriptors
     * @throws NullPointerException if either argument is {@code null}
     */
    public static PluginDescriptorIndex fromDescriptors(List<Stage1PluginDescriptor> descriptors,
            RuntimeAvailability runtimeAvailability) {
        return builder()
                .descriptors(descriptors)
                .namespaceAliases(NamespaceAliasTable.coreDefaults())
                .elementAliases(ElementAliasTable.empty())
                .optionalProfile(OptionalPluginProfile.knownExtensions())
                .runtimeAvailability(runtimeAvailability)
                .build();
    }

    /**
     * Builds an index from one published {@link RuntimePluginRegistryGeneration}.
     *
     * <p>Descriptors come exclusively from {@link RuntimePluginRegistryGeneration#getMetadataCatalog()}
     * for components admitted by the dispatch generation. Runtime availability uses dispatch
     * generation name membership and does not load plugin implementation classes.
     *
     * @param generation captured registry generation
     * @return immutable index for that generation
     * @throws NullPointerException if {@code generation} is {@code null}
     */
    public static PluginDescriptorIndex fromRuntimeRegistryGeneration(
            RuntimePluginRegistryGeneration generation) {
        Objects.requireNonNull(generation, "generation");
        var dispatch = generation.getDispatchGeneration();
        var bindings = generation.getClassesByPluginId();
        PluginRegistryMetadataCatalog metadataCatalog = generation.getMetadataCatalog();

        List<Stage1PluginDescriptor> descriptors = new ArrayList<>();
        Map<String, String> aliasMap = new LinkedHashMap<>();

        for (PluginDescriptorProjection.ProjectedComponent component : metadataCatalog.components()) {
            if (!RegistryGenerationDispatchAdmission.admitsProjectedComponent(
                    component, dispatch, bindings)) {
                continue;
            }
            descriptors.add(Stage1PluginDescriptor.fromProjectedComponent(component));
            String canonical = component.xmlName().localName();
            for (var alias : component.aliases()) {
                aliasMap.putIfAbsent(alias.localName(), canonical);
            }
        }

        descriptors.add(Stage1PluginDescriptor.forStructuralConfigRoot());
        return builder()
                .descriptors(descriptors)
                .namespaceAliases(NamespaceAliasTable.coreDefaults())
                .elementAliases(new ElementAliasTable(aliasMap))
                .optionalProfile(OptionalPluginProfile.empty())
                .runtimeAvailability(
                        RuntimeAvailability.qualifiedDispatch(
                                dispatch, bindings, generation.getSnapshot()))
                .build();
    }

    /**
     * Creates a builder with core namespace aliases, an empty element-alias table,
     * the known optional extension profile and the core plugin registry predicate.
     *
     * @return new mutable index builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Resolves a namespace-qualified element name against this index.
     *
     * @param name expanded element name to resolve
     * @return resolution status, descriptor and any namespace-mismatch diagnostics
     * @throws NullPointerException if {@code name} is {@code null}
     */
    public PluginResolution resolve(QualifiedName name) {
        Objects.requireNonNull(name, "name");
        return resolve(name.getNamespaceUri(), name.getLocalName());
    }

    /**
     * Resolves an element using its namespace URI and local name.
     *
     * <p>The local name is first canonicalized through the element-alias table,
     * then the namespace URI through the namespace-alias table. Duplicate canonical
     * keys are reported as ambiguous; a unique catalog hit is not silently rejected
     * when its runtime registry probe is unavailable.</p>
     *
     * @param namespaceUri document namespace URI; null or empty values canonicalize to the core 1.0 namespace
     * @param localName element local name
     * @return resolution outcome, including runtime availability when a unique descriptor exists
     * @throws NullPointerException if {@code localName} is {@code null}
     */
    public PluginResolution resolve(String namespaceUri, String localName) {
        Objects.requireNonNull(localName, "localName");
        String aliasedLocal = elementAliases.canonicalize(localName);
        String canonicalNs = namespaceAliases.canonicalize(namespaceUri);
        IndexKey key = new IndexKey(canonicalNs, aliasedLocal);

        List<Stage1PluginDescriptor> colliding = ambiguous.get(key);
        if (colliding != null && !colliding.isEmpty()) {
            return PluginResolution.ambiguous(canonicalNs, aliasedLocal, colliding);
        }

        Stage1PluginDescriptor uniqueHit = unique.get(key);
        if (uniqueHit != null) {
            RuntimeAvailabilityStatus availability;
            try {
                if (runtimeAvailability instanceof RuntimeAvailability.QualifiedDispatch qualified) {
                    availability = qualified.isQualifiedAdmitted(
                            canonicalNs, aliasedLocal, uniqueHit.getId())
                            ? RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_ADMITTED
                            : RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_REJECTED;
                } else {
                    availability = runtimeAvailability.isRegistered(aliasedLocal)
                            ? RuntimeAvailabilityStatus.LEGACY_LOCAL_NAME_REGISTERED
                            : RuntimeAvailabilityStatus.NOT_REGISTERED_IN_CORE_REGISTRY;
                }
            } catch (RuntimeException ex) {
                availability = RuntimeAvailabilityStatus.UNKNOWN;
            }
            return PluginResolution.resolved(uniqueHit, availability);
        }

        Optional<OptionalPluginProfile.Entry> profileHit = optionalProfile.find(canonicalNs, aliasedLocal);
        if (profileHit.isPresent() && !profileHit.get().isClassPresent()) {
            return PluginResolution.unavailableOptional(profileHit.get());
        }

        List<Stage1PluginDescriptor> sameLocal = findByLocalName(aliasedLocal);
        if (!sameLocal.isEmpty()) {
            List<Stage1PluginDescriptor> mismatches = new ArrayList<>();
            for (Stage1PluginDescriptor candidate : sameLocal) {
                String candidateNs = namespaceAliases.canonicalize(candidate.getNamespaceUri());
                if (!candidateNs.equals(canonicalNs)) {
                    mismatches.add(candidate);
                }
            }
            if (!mismatches.isEmpty()) {
                return PluginResolution.unknownWithMismatch(canonicalNs, aliasedLocal, mismatches);
            }
        }

        return PluginResolution.unknown(canonicalNs, aliasedLocal);
    }

    /**
     * Returns all indexed descriptors with the given local name after element-alias
     * canonicalization. This lookup is namespace-unaware and is used for
     * namespace-mismatch diagnostics.
     *
     * @param localName local name to find
     * @return immutable matching descriptor list, or an empty list when none exists
     * @throws NullPointerException if {@code localName} is {@code null}
     */
    public List<Stage1PluginDescriptor> findByLocalName(String localName) {
        Objects.requireNonNull(localName, "localName");
        String aliasedLocal = elementAliases.canonicalize(localName);
        List<Stage1PluginDescriptor> list = byLocalName.get(aliasedLocal);
        return list == null ? List.of() : list;
    }

    /**
     * Returns the number of unique canonical descriptor keys in the index.
     *
     * @return unique key count; ambiguous keys are excluded
     */
    public int size() {
        return unique.size();
    }

    /**
     * Returns the number of canonical keys with more than one catalog descriptor.
     *
     * @return ambiguous key count
     */
    public int ambiguousKeyCount() {
        return ambiguous.size();
    }

    /**
     * Returns the namespace alias table used to canonicalize resolution keys.
     *
     * @return configured namespace alias table
     */
    public NamespaceAliasTable getNamespaceAliases() {
        return namespaceAliases;
    }

    /**
     * Returns the element alias table used to canonicalize local names.
     *
     * @return configured element alias table
     */
    public ElementAliasTable getElementAliases() {
        return elementAliases;
    }

    /**
     * Returns the optional-extension profile consulted for absent catalog entries.
     *
     * @return configured optional plugin profile
     */
    public OptionalPluginProfile getOptionalProfile() {
        return optionalProfile;
    }

    /**
     * Predicate for runtime dispatch availability. The probe is deliberately
     * local-name-only, matching {@link CorePluginRegistry#isPluginRegistered(String)};
     * it does not prove namespace-qualified executability or successful execution.
     */
    @FunctionalInterface
    public interface RuntimeAvailability {

        /**
         * Reports whether the runtime registry contains the supplied local name.
         *
         * @param localName plugin element local name
         * @return {@code true} when the runtime registry reports the name as registered
         */
        boolean isRegistered(String localName);

        /**
         * Creates a predicate backed by the current {@link CorePluginRegistry} singleton.
         *
         * @return core registry availability predicate
         * @deprecated Local-name-only probe; does not reflect generation-qualified dispatch.
         */
        @Deprecated
        static RuntimeAvailability corePluginRegistry() {
            return localName -> CorePluginRegistry.getInstance().isPluginRegistered(localName);
        }

        /**
         * Creates a constant availability predicate.
         *
         * @param value value returned for every local name
         * @return predicate that always returns {@code value}
         */
        static RuntimeAvailability always(boolean value) {
            return localName -> value;
        }

        /**
         * Availability from qualified dispatch binding for one captured generation.
         *
         * @param dispatch dispatch generation
         * @param classesByPluginId plugin id to class bindings
         * @param snapshot descriptor snapshot for that generation
         * @return qualified availability predicate
         */
        static RuntimeAvailability qualifiedDispatch(
                org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration dispatch,
                java.util.Map<String, Class<? extends org.webharvest.plugin.Plugin>> classesByPluginId,
                ImmutablePluginDescriptorRegistry.Snapshot snapshot) {
            return new QualifiedDispatch(dispatch, classesByPluginId, snapshot);
        }

        /**
         * Qualified dispatch probe for generation-bound indexes.
         */
        final class QualifiedDispatch implements RuntimeAvailability {

            private final org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration dispatch;
            private final java.util.Map<String, Class<? extends org.webharvest.plugin.Plugin>> classesByPluginId;
            private final ImmutablePluginDescriptorRegistry.Snapshot snapshot;

            QualifiedDispatch(
                    org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration dispatch,
                    java.util.Map<String, Class<? extends org.webharvest.plugin.Plugin>> classesByPluginId,
                    ImmutablePluginDescriptorRegistry.Snapshot snapshot) {
                this.dispatch = java.util.Objects.requireNonNull(dispatch);
                this.classesByPluginId = java.util.Objects.requireNonNull(classesByPluginId);
                this.snapshot = java.util.Objects.requireNonNull(snapshot);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public boolean isRegistered(String localName) {
                return dispatch.contains(localName);
            }

            /**
             * @param namespaceUri canonical namespace URI
             * @param localName canonical local name
             * @param pluginId catalog plugin id
             * @return whether dispatch binds this identity
             */
            boolean isQualifiedAdmitted(String namespaceUri, String localName, String pluginId) {
                if ("config".equals(pluginId)) {
                    return true;
                }
                Class<? extends org.webharvest.plugin.Plugin> expected = classesByPluginId.get(pluginId);
                if (expected == null) {
                    return false;
                }
                Class<? extends org.webharvest.plugin.Plugin> resolved =
                        RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                                namespaceUri,
                                localName,
                                dispatch,
                                classesByPluginId,
                                snapshot,
                                namespaceAliasesForProbe());
                return expected.equals(resolved);
            }

            private static NamespaceAliasTable namespaceAliasesForProbe() {
                return NamespaceAliasTable.coreDefaults();
            }
        }
    }

    private static final class IndexKey {
        private final String namespaceUri;
        private final String localName;

        IndexKey(String namespaceUri, String localName) {
            this.namespaceUri = namespaceUri;
            this.localName = localName;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof IndexKey)) {
                return false;
            }
            IndexKey that = (IndexKey) other;
            return namespaceUri.equals(that.namespaceUri) && localName.equals(that.localName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(namespaceUri, localName);
        }
    }

    /**
     * Mutable builder for an immutable {@link PluginDescriptorIndex} snapshot.
     *
     * <p>Defaults use core namespace aliases, no element aliases, the known optional
     * extension profile and the live core plugin registry predicate. Descriptors
     * start empty.</p>
     */
    public static final class Builder {
        private final List<Stage1PluginDescriptor> descriptors = new ArrayList<>();
        private NamespaceAliasTable namespaceAliases = NamespaceAliasTable.coreDefaults();
        private ElementAliasTable elementAliases = ElementAliasTable.empty();
        private OptionalPluginProfile optionalProfile = OptionalPluginProfile.knownExtensions();
        private RuntimeAvailability runtimeAvailability = RuntimeAvailability.corePluginRegistry();

        private Builder() {
        }

        /**
         * Replaces the descriptor list with a copy of the supplied list.
         *
         * @param descriptors Stage-1 descriptors to index
         * @return this builder
         * @throws NullPointerException if {@code descriptors} is {@code null}
         */
        public Builder descriptors(List<Stage1PluginDescriptor> descriptors) {
            Objects.requireNonNull(descriptors, "descriptors");
            this.descriptors.clear();
            this.descriptors.addAll(descriptors);
            return this;
        }

        /**
         * Appends one Stage-1 descriptor to the builder's descriptor list.
         *
         * @param descriptor descriptor to append
         * @return this builder
         * @throws NullPointerException if {@code descriptor} is {@code null}
         */
        public Builder addDescriptor(Stage1PluginDescriptor descriptor) {
            this.descriptors.add(Objects.requireNonNull(descriptor, "descriptor"));
            return this;
        }

        /**
         * Replaces the descriptor list with Stage-1 projections of catalog descriptors.
         *
         * @param catalogDescriptors catalog descriptors to project
         * @return this builder
         * @throws NullPointerException if {@code catalogDescriptors} is {@code null}
         */
        public Builder descriptorsFromCatalog(List<PluginDescriptor> catalogDescriptors) {
            Objects.requireNonNull(catalogDescriptors, "catalogDescriptors");
            this.descriptors.clear();
            for (PluginDescriptor catalog : catalogDescriptors) {
                this.descriptors.add(Stage1PluginDescriptor.fromCatalog(catalog));
            }
            return this;
        }

        /**
         * Sets the namespace alias table used for index keys.
         *
         * @param namespaceAliases namespace alias table
         * @return this builder
         * @throws NullPointerException if {@code namespaceAliases} is {@code null}
         */
        public Builder namespaceAliases(NamespaceAliasTable namespaceAliases) {
            this.namespaceAliases = Objects.requireNonNull(namespaceAliases, "namespaceAliases");
            return this;
        }

        /**
         * Sets the element alias table used for local-name keys.
         *
         * @param elementAliases element alias table
         * @return this builder
         * @throws NullPointerException if {@code elementAliases} is {@code null}
         */
        public Builder elementAliases(ElementAliasTable elementAliases) {
            this.elementAliases = Objects.requireNonNull(elementAliases, "elementAliases");
            return this;
        }

        /**
         * Sets the optional-extension profile used to distinguish absent optional plugins
         * from arbitrary unknown elements.
         *
         * @param optionalProfile optional plugin profile
         * @return this builder
         * @throws NullPointerException if {@code optionalProfile} is {@code null}
         */
        public Builder optionalProfile(OptionalPluginProfile optionalProfile) {
            this.optionalProfile = Objects.requireNonNull(optionalProfile, "optionalProfile");
            return this;
        }

        /**
         * Sets the runtime registry predicate used for unique descriptor hits.
         *
         * @param runtimeAvailability runtime availability predicate
         * @return this builder
         * @throws NullPointerException if {@code runtimeAvailability} is {@code null}
         */
        public Builder runtimeAvailability(RuntimeAvailability runtimeAvailability) {
            this.runtimeAvailability = Objects.requireNonNull(runtimeAvailability, "runtimeAvailability");
            return this;
        }

        /**
         * Builds an immutable index snapshot.
         *
         * <p>Canonical key collisions are grouped as ambiguous entries rather than
         * selecting a winner. Lookup lists and maps are frozen before publication.</p>
         *
         * @return immutable descriptor index
         */
        public PluginDescriptorIndex build() {
            Map<IndexKey, Stage1PluginDescriptor> unique = new LinkedHashMap<>();
            Map<IndexKey, List<Stage1PluginDescriptor>> ambiguous = new LinkedHashMap<>();
            Map<String, List<Stage1PluginDescriptor>> byLocalName = new LinkedHashMap<>();

            for (Stage1PluginDescriptor descriptor : descriptors) {
                String canonicalNs = namespaceAliases.canonicalize(descriptor.getNamespaceUri());
                String canonicalLocal = elementAliases.canonicalize(descriptor.getLocalName());
                IndexKey key = new IndexKey(canonicalNs, canonicalLocal);

                List<Stage1PluginDescriptor> existingAmbiguous = ambiguous.get(key);
                if (existingAmbiguous != null) {
                    existingAmbiguous.add(descriptor);
                } else if (unique.containsKey(key)) {
                    List<Stage1PluginDescriptor> group = new ArrayList<>();
                    group.add(unique.remove(key));
                    group.add(descriptor);
                    ambiguous.put(key, group);
                } else {
                    unique.put(key, descriptor);
                }

                byLocalName
                        .computeIfAbsent(canonicalLocal, ignored -> new ArrayList<>())
                        .add(descriptor);
            }

            Map<IndexKey, List<Stage1PluginDescriptor>> frozenAmbiguous = new LinkedHashMap<>();
            for (Map.Entry<IndexKey, List<Stage1PluginDescriptor>> entry : ambiguous.entrySet()) {
                frozenAmbiguous.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
            Map<String, List<Stage1PluginDescriptor>> frozenByLocal = new LinkedHashMap<>();
            for (Map.Entry<String, List<Stage1PluginDescriptor>> entry : byLocalName.entrySet()) {
                frozenByLocal.put(entry.getKey(), List.copyOf(entry.getValue()));
            }

            return new PluginDescriptorIndex(
                    Collections.unmodifiableMap(unique),
                    Collections.unmodifiableMap(frozenAmbiguous),
                    Collections.unmodifiableMap(frozenByLocal),
                    namespaceAliases,
                    elementAliases,
                    optionalProfile,
                    runtimeAvailability);
        }
    }
}
