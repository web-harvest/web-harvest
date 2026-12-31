/*
 * Copyright (c) 2006-2026 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.definition;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.webharvest.plugin.Plugin;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.registry.RegistryGenerationDispatchAdmission;
import org.webharvest.runtime.registry.RegistryGenerationId;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.semantic.NamespaceAliasTable;

/**
 * Facade over the published immutable core plugin dispatch generation.
 *
 * <p>Bootstrap registration should publish one complete generation atomically
 * via {@link #publish(ImmutablePluginDispatchGeneration)}. Late
 * {@link #registerMapping(Class, Class, String)} calls (optional modules and
 * tests) publish a new generation via copy-on-write so concurrent readers never
 * observe a partially mutated map. This remains the 2.2.0-compatible entry point
 * for core XML element dispatch; it is not yet the unified authoritative registry
 * across metadata catalogs and managed extension artifacts.</p>
 *
 * @author Robert Bala
 * @since 2.1.0
 * @version %I%, %G%
 */
public final class CorePluginRegistry {

    private static final Logger LOGGER = LoggerFactory.getLogger(CorePluginRegistry.class);

    private static final CorePluginRegistry INSTANCE = new CorePluginRegistry();

    private final Object publishLock = new Object();

    private volatile ImmutablePluginDispatchGeneration published =
        ImmutablePluginDispatchGeneration.empty();

    /**
     * Private constructor for singleton.
     */
    private CorePluginRegistry() {
        // Private constructor
    }

    /**
     * Gets the singleton instance.
     *
     * @return the registry instance
     */
    public static CorePluginRegistry getInstance() {
        return INSTANCE;
    }

    /**
     * Publishes a complete dispatch generation, replacing the previous one.
     *
     * @param generation immutable generation to publish; must not be {@code null}
     * @throws IllegalArgumentException when {@code generation} is {@code null}
     */
    public void publish(ImmutablePluginDispatchGeneration generation) {
        if (generation == null) {
            throw new IllegalArgumentException("Generation cannot be null");
        }
        synchronized (publishLock) {
            published = generation;
        }
        LOGGER.debug("Published core dispatch generation {}", generation.getGenerationId());
    }

    /**
     * Returns the currently published immutable dispatch generation.
     *
     * @return published generation (never {@code null})
     */
    public ImmutablePluginDispatchGeneration getPublishedGeneration() {
        return published;
    }

    /**
     * Returns the generation id of the currently published dispatch snapshot.
     *
     * @return published generation id
     */
    public RegistryGenerationId getPublishedGenerationId() {
        return published.getGenerationId();
    }

    /**
     * Registers a mapping between a processor class and a plugin class.
     *
     * <p>Publishes a new immutable generation that includes previous mappings
     * plus this entry. Prefer {@link #publish(ImmutablePluginDispatchGeneration)}
     * for bulk bootstrap so readers observe one atomic snapshot.</p>
     *
     * @param processorClass the processor class (unused; retained for 2.2.0 API)
     * @param pluginClass the plugin class
     * @param elementName the element name
     * @throws IllegalArgumentException when {@code elementName} is null/blank or
     *         {@code pluginClass} is {@code null}
     */
    public void registerMapping(Class processorClass,
                               Class<? extends Plugin> pluginClass,
                               String elementName) {
        if (elementName == null || elementName.trim().isEmpty()) {
            throw new IllegalArgumentException("Element name cannot be null or empty");
        }
        if (pluginClass == null) {
            throw new IllegalArgumentException("Plugin class cannot be null");
        }
        LOGGER.debug("CorePluginRegistry.registerMapping: " + elementName + " -> " + pluginClass.getName());
        synchronized (publishLock) {
            published = ImmutablePluginDispatchGeneration.builderFrom(published)
                .put(elementName, pluginClass)
                .build();
        }
    }

    /**
     * Checks if a plugin is registered for the given element name.
     *
     * @param elementName the element name
     * @return true if registered, false otherwise
     */
    public boolean isPluginRegistered(String elementName) {
        return published.contains(elementName);
    }

    /**
     * Gets the plugin class for the given element name.
     *
     * @param elementName the element name
     * @return the plugin class, or null if not found
     * @deprecated Local-name lookup ignores XML namespace; use
     *         {@link #resolveBuiltInClasspathPlugin(String, String)}. Managed extensions are
     *         never published on this registry.
     */
    @Deprecated
    public Class<? extends Plugin> getPluginClass(String elementName) {
        return published.getPluginClass(elementName);
    }

    /**
     * Resolves a built-in classpath plugin using namespace-qualified dispatch admission.
     *
     * <p>Uses only the built-in descriptor snapshot and never admits managed extension plugins.</p>
     *
     * @param namespaceUri document namespace URI
     * @param localName XML local name
     * @return implementation class when qualified admission succeeds, otherwise {@code null}
     */
    public Class<? extends Plugin> resolveBuiltInClasspathPlugin(String namespaceUri, String localName) {
        if (localName == null || localName.trim().isEmpty()) {
            return null;
        }
        RuntimePluginRegistryGeneration builtIn =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("core-plugin-registry");
        NamespaceAliasTable namespaceAliases = NamespaceAliasTable.coreDefaults();
        String trimmedLocal = localName.trim();
        Class<? extends Plugin> admitted = RegistryGenerationDispatchAdmission.resolveExecutablePluginClass(
                namespaceUri,
                trimmedLocal,
                published,
                builtIn.getClassesByPluginId(),
                builtIn.getSnapshot(),
                namespaceAliases);
        if (admitted != null) {
            Class<? extends Plugin> dispatchBinding = published.getPluginClass(trimmedLocal);
            return dispatchBinding != null ? dispatchBinding : admitted;
        }
        Class<? extends Plugin> legacyOverride = published.getPluginClass(trimmedLocal);
        if (legacyOverride != null && documentUsesCorePluginNamespace(namespaceUri, namespaceAliases)) {
            return legacyOverride;
        }
        return null;
    }

    /**
     * Whether the document namespace is a legacy/core namespace for classpath registry dispatch.
     *
     * <p>Foreign or extension namespaces never resolve through this path.</p>
     */
    private static boolean documentUsesCorePluginNamespace(
            String namespaceUri,
            NamespaceAliasTable namespaceAliases) {
        String canonicalNs = namespaceAliases.canonicalize(namespaceUri);
        String coreCanonical = namespaceAliases.canonicalize(org.webharvest.WHConstants.XMLNS_CORE);
        if (canonicalNs.equals(coreCanonical)) {
            return true;
        }
        if (org.webharvest.WHConstants.XMLNS_CORE_10.equals(canonicalNs)
                && org.webharvest.WHConstants.XMLNS_CORE.equals(coreCanonical)) {
            return true;
        }
        if (org.webharvest.WHConstants.XMLNS_CORE.equals(canonicalNs)
                && org.webharvest.WHConstants.XMLNS_CORE_10.equals(coreCanonical)) {
            return true;
        }
        return legacyCore20Namespace(canonicalNs)
                && org.webharvest.WHConstants.XMLNS_CORE.equals(coreCanonical);
    }

    private static boolean legacyCore20Namespace(String namespaceUri) {
        return "http://web-harvest.sourceforge.net/schema/2.0/core".equals(namespaceUri)
                || "http://web-harvest/schema/2.0/core".equals(namespaceUri);
    }

    /**
     * Returns an immutable snapshot of the registered XML element names.
     *
     * <p>Package-private to keep registry enumeration out of the public API while
     * allowing the registrar contract test to verify the complete mapping set.</p>
     *
     * @return an immutable snapshot of registered element names
     */
    java.util.Set<String> getRegisteredElementNames() {
        return published.getElementNames();
    }

    /**
     * Clears all mappings by publishing an empty generation.
     *
     * <p>Does not reset {@link CorePluginsRegistrar} idempotency. Production and
     * tests that need re-bootstrap should call {@link CorePluginsRegistrar#reset()}.</p>
     */
    public void clear() {
        synchronized (publishLock) {
            published = ImmutablePluginDispatchGeneration.empty();
        }
    }
}
