/*
 Copyright (c) 2006-2026 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.runtime.composition;

import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Creates initialized plugins from one pinned dispatch generation.
 *
 * <p>Root and nested/document-child construction share this factory so both
 * paths resolve against the same immutable generation and the same
 * {@link PluginConstructionPort}. The factory never reads
 * a process-global injector holder or the process-global {@code CorePluginRegistry}
 * singleton.</p>
 */
public final class RuntimePluginFactory {

    private final ImmutablePluginDispatchGeneration generation;
    private final PluginConstructionPort constructionPort;

    /**
     * Creates a factory bound to one generation and construction port.
     *
     * @param generation non-null pinned dispatch generation
     * @param constructionPort non-null construction port
     */
    public RuntimePluginFactory(ImmutablePluginDispatchGeneration generation,
                                PluginConstructionPort constructionPort) {
        this.generation = Objects.requireNonNull(generation, "Generation cannot be null");
        this.constructionPort = Objects.requireNonNull(
            constructionPort, "Construction port cannot be null");
    }

    /**
     * Returns the pinned dispatch generation used by this factory.
     *
     * @return immutable generation
     */
    public ImmutablePluginDispatchGeneration getGeneration() {
        return generation;
    }

    /**
     * Creates and initializes a plugin for {@code elementName}.
     *
     * @param elementName XML local element name (including approved aliases such as {@code set-var})
     * @param configuration plugin configuration; may be {@code null} when the plugin permits it
     * @return initialized plugin instance
     * @throws IllegalArgumentException when the element is unmapped or configuration is invalid
     * @throws IllegalStateException when construction or initialization fails
     */
    public Plugin create(String elementName, PluginConfiguration configuration) {
        if (elementName == null || elementName.trim().isEmpty()) {
            throw new IllegalArgumentException("Element name cannot be null or empty");
        }
        Class<? extends Plugin> pluginClass = generation.getPluginClass(elementName);
        if (pluginClass == null) {
            throw new IllegalArgumentException(
                "No plugin registered for element '" + elementName + "' in generation "
                    + generation.getGenerationId());
        }
        return create(pluginClass, configuration);
    }

    /**
     * Creates and initializes a plugin of {@code pluginClass}.
     *
     * @param pluginClass non-null implementation class
     * @param configuration plugin configuration; may be {@code null} when the plugin permits it
     * @return initialized plugin instance
     * @throws IllegalArgumentException when configuration validation fails
     * @throws IllegalStateException when construction or initialization fails
     */
    public Plugin create(Class<? extends Plugin> pluginClass, PluginConfiguration configuration) {
        Objects.requireNonNull(pluginClass, "Plugin class cannot be null");
        Plugin plugin = constructionPort.create(pluginClass);
        try {
            plugin.initialize(configuration);
            return plugin;
        } catch (PluginValidationException validationFailure) {
            throw new IllegalArgumentException(
                "Invalid configuration for plugin '" + pluginClass.getName() + "': "
                    + validationFailure.getMessage(),
                validationFailure);
        } catch (PluginException initializationFailure) {
            throw new IllegalStateException(
                "Failed to initialize plugin '" + pluginClass.getName() + "'",
                initializationFailure);
        }
    }
}
