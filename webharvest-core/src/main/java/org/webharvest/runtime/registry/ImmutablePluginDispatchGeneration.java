/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.registry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import org.webharvest.plugin.Plugin;

/**
 * Immutable snapshot of XML element-name → plugin-class dispatch mappings.
 *
 * <p>One generation is published atomically to the core dispatch facade. Readers
 * observe a stable mapping set for the lifetime of the generation reference.
 * This is the first step toward a unified authoritative plugin registry; it does
 * not yet reconcile metadata catalogs or managed extension artifacts.</p>
 */
public final class ImmutablePluginDispatchGeneration {

    private static final String BOOTSTRAP_RUNTIME_ID = "core-dispatch";

    private final RegistryGenerationId generationId;
    private final String dispatchMappingDigest;
    private final Map<String, Class<? extends Plugin>> mappings;

    private ImmutablePluginDispatchGeneration(RegistryGenerationId generationId,
                                              String dispatchMappingDigest,
                                              Map<String, Class<? extends Plugin>> mappings) {
        this.generationId = Objects.requireNonNull(generationId, "Generation id cannot be null");
        if (dispatchMappingDigest == null || dispatchMappingDigest.trim().isEmpty()) {
            throw new IllegalArgumentException("Dispatch mapping digest cannot be null or empty");
        }
        this.dispatchMappingDigest = dispatchMappingDigest;
        this.mappings = Collections.unmodifiableMap(
            new LinkedHashMap<String, Class<? extends Plugin>>(
                Objects.requireNonNull(mappings, "Mappings cannot be null")));
    }

    /**
     * Returns an empty generation for an uninitialized dispatch facade.
     *
     * @return empty immutable generation
     */
    public static ImmutablePluginDispatchGeneration empty() {
        return new ImmutablePluginDispatchGeneration(
            new RegistryGenerationId(BOOTSTRAP_RUNTIME_ID, "empty"),
            "empty",
            Collections.<String, Class<? extends Plugin>>emptyMap());
    }

    /**
     * Starts a builder for a new dispatch generation.
     *
     * @return empty builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Starts a builder seeded from an existing generation.
     *
     * @param previous generation to copy, or {@code null} for empty
     * @return builder containing previous mappings
     */
    public static Builder builderFrom(ImmutablePluginDispatchGeneration previous) {
        Builder builder = builder();
        if (previous != null) {
            for (Map.Entry<String, Class<? extends Plugin>> entry : previous.mappings.entrySet()) {
                builder.put(entry.getKey(), entry.getValue());
            }
        }
        return builder;
    }

    /**
     * Returns the immutable generation identity.
     *
     * @return generation id
     */
    public RegistryGenerationId getGenerationId() {
        return generationId;
    }

    /**
     * Returns the stable content digest of the sorted XML element-name to plugin-class map.
     *
     * <p>Independent of the runtime-scoped generation lifetime id when publication uses
     * {@link Builder#buildForRuntimeWithLifetime(String, String)}.</p>
     *
     * @return dispatch mapping content fingerprint
     */
    public String getDispatchMappingDigest() {
        return dispatchMappingDigest;
    }

    /**
     * Returns whether {@code elementName} is mapped in this generation.
     *
     * @param elementName XML local element name
     * @return {@code true} when mapped
     */
    public boolean contains(String elementName) {
        return elementName != null && mappings.containsKey(elementName);
    }

    /**
     * Returns the plugin class for {@code elementName}, or {@code null}.
     *
     * @param elementName XML local element name
     * @return plugin class, or {@code null} when absent
     */
    public Class<? extends Plugin> getPluginClass(String elementName) {
        return elementName == null ? null : mappings.get(elementName);
    }

    /**
     * Returns an unmodifiable view of registered element names.
     *
     * @return element names in this generation
     */
    public Set<String> getElementNames() {
        return mappings.keySet();
    }

    /**
     * Returns an unmodifiable copy of the dispatch map.
     *
     * @return element-name to plugin-class mappings
     */
    public Map<String, Class<? extends Plugin>> asMap() {
        return mappings;
    }

    /**
     * Returns the number of mapped elements.
     *
     * @return mapping count
     */
    public int size() {
        return mappings.size();
    }

    /**
     * Builder for {@link ImmutablePluginDispatchGeneration}.
     */
    public static final class Builder {
        private final Map<String, Class<? extends Plugin>> mappings =
            new LinkedHashMap<String, Class<? extends Plugin>>();

        private Builder() {
        }

        /**
         * Adds or replaces one element-name mapping.
         *
         * @param elementName XML local element name
         * @param pluginClass plugin implementation class
         * @return this builder
         * @throws IllegalArgumentException when either argument is null/blank
         */
        public Builder put(String elementName, Class<? extends Plugin> pluginClass) {
            if (elementName == null || elementName.trim().isEmpty()) {
                throw new IllegalArgumentException("Element name cannot be null or empty");
            }
            if (pluginClass == null) {
                throw new IllegalArgumentException("Plugin class cannot be null");
            }
            Class<? extends Plugin> existing = mappings.get(elementName);
            if (existing != null && !existing.equals(pluginClass)) {
                throw new IllegalStateException(
                        "Dispatch mapping collision for '"
                                + elementName
                                + "': "
                                + existing.getName()
                                + " vs "
                                + pluginClass.getName());
            }
            mappings.put(elementName, pluginClass);
            return this;
        }

        /**
         * Builds an immutable generation whose lifetime id equals the mapping content
         * digest under the legacy bootstrap runtime identity {@code core-dispatch}.
         *
         * @return immutable dispatch generation
         */
        public ImmutablePluginDispatchGeneration build() {
            return buildForRuntime(BOOTSTRAP_RUNTIME_ID);
        }

        /**
         * Builds an immutable generation owned by the supplied runtime identity.
         *
         * <p>Legacy path: the {@link RegistryGenerationId} value is the mapping content digest.
         * Two publications with identical mappings therefore share the same generation id value
         * and must not be used for runtime registry publication when generations can be retired
         * and republished. Prefer {@link #buildForRuntimeWithLifetime(String, String)} for the
         * authoritative runtime registry materialization path.</p>
         *
         * @param runtimeId non-blank owning runtime identifier
         * @return immutable dispatch generation
         * @throws IllegalArgumentException when {@code runtimeId} is null or blank
         */
        public ImmutablePluginDispatchGeneration buildForRuntime(String runtimeId) {
            if (runtimeId == null || runtimeId.trim().isEmpty()) {
                throw new IllegalArgumentException("Runtime ID cannot be null or empty");
            }
            Map<String, Class<? extends Plugin>> snapshot =
                new LinkedHashMap<String, Class<? extends Plugin>>(mappings);
            String digest = digestMappings(snapshot);
            return new ImmutablePluginDispatchGeneration(
                new RegistryGenerationId(runtimeId.trim(), digest),
                digest,
                snapshot);
        }

        /**
         * Builds an immutable generation with an opaque runtime-scoped lifetime id separate
         * from the mapping content digest.
         *
         * @param runtimeId non-blank owning runtime identifier
         * @param lifetimeValue non-blank lifetime token (for example from
         *     {@link RegistryGenerationId#allocateNextLifetimeValue(String)})
         * @return immutable dispatch generation
         * @throws IllegalArgumentException when {@code runtimeId} or {@code lifetimeValue}
         *     is null or blank
         */
        public ImmutablePluginDispatchGeneration buildForRuntimeWithLifetime(
                String runtimeId, String lifetimeValue) {
            if (runtimeId == null || runtimeId.trim().isEmpty()) {
                throw new IllegalArgumentException("Runtime ID cannot be null or empty");
            }
            if (lifetimeValue == null || lifetimeValue.trim().isEmpty()) {
                throw new IllegalArgumentException("Lifetime value cannot be null or empty");
            }
            Map<String, Class<? extends Plugin>> snapshot =
                new LinkedHashMap<String, Class<? extends Plugin>>(mappings);
            String digest = digestMappings(snapshot);
            return new ImmutablePluginDispatchGeneration(
                new RegistryGenerationId(runtimeId.trim(), lifetimeValue.trim()),
                digest,
                snapshot);
        }
    }

    private static String digestMappings(Map<String, Class<? extends Plugin>> mappings) {
        if (mappings.isEmpty()) {
            return "empty";
        }
        TreeMap<String, String> ordered = new TreeMap<String, String>();
        for (Map.Entry<String, Class<? extends Plugin>> entry : mappings.entrySet()) {
            ordered.put(entry.getKey(), entry.getValue().getName());
        }
        StringBuilder canonical = new StringBuilder();
        for (Map.Entry<String, String> entry : ordered.entrySet()) {
            canonical.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            return "sha256:" + hex + ":n=" + mappings.size();
        } catch (NoSuchAlgorithmException missingSha) {
            return "hashcode:" + Integer.toHexString(ordered.hashCode()) + ":n=" + mappings.size();
        }
    }
}
