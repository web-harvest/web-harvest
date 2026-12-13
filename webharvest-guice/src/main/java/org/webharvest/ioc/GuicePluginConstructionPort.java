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

package org.webharvest.ioc;

import java.util.Objects;
import java.util.function.Supplier;

import org.webharvest.Harvester;
import org.webharvest.definition.ConfigFactory;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.core.IncludePlugin;
import org.webharvest.plugin.core.ExitPlugin;
import org.webharvest.runtime.composition.PluginConstructionPort;

import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.OutOfScopeException;

/**
 * Optional Guice adapter for {@link PluginConstructionPort}.
 *
 * <p>Core composition contracts remain Guice-free. Hosts that already own an
 * {@link Injector} supply it explicitly to this adapter. The adapter never reads
 * any process-global injector holder.</p>
 */
public final class GuicePluginConstructionPort implements PluginConstructionPort {

    private final Supplier<Injector> injectorSupplier;

    /**
     * Creates an adapter bound to a host-owned injector.
     *
     * @param injector non-null Guice injector
     */
    public GuicePluginConstructionPort(Injector injector) {
        Objects.requireNonNull(injector, "Injector cannot be null");
        this.injectorSupplier = () -> injector;
    }

    /**
     * Creates an adapter that resolves the injector lazily from a host supplier.
     *
     * @param injectorSupplier non-null supplier of a non-null injector
     */
    public GuicePluginConstructionPort(Supplier<Injector> injectorSupplier) {
        this.injectorSupplier = Objects.requireNonNull(
            injectorSupplier, "Injector supplier cannot be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Plugin create(Class<? extends Plugin> pluginClass) {
        Objects.requireNonNull(pluginClass, "Plugin class cannot be null");
        Injector injector = injectorSupplier.get();
        if (injector == null) {
            throw new IllegalStateException(
                "Host injector supplier returned null while constructing "
                    + pluginClass.getName());
        }
        try {
            Plugin plugin = injector.getInstance(pluginClass);
            wireOptionalCoreAdapters(plugin, injector);
            return plugin;
        } catch (RuntimeException constructionFailure) {
            throw new IllegalStateException(
                "Failed to construct plugin class " + pluginClass.getName()
                    + " through the host-supplied Guice injector",
                constructionFailure);
        }
    }

    /**
     * Wires optional framework-neutral Core contracts after Guice construction.
     * Core plugin classes do not carry Guice annotations or host scope types.
     *
     * @param plugin newly constructed plugin
     * @param injector host injector used for optional adapter lookups
     */
    private void wireOptionalCoreAdapters(Plugin plugin, Injector injector) {
        if (plugin instanceof AbstractPlugin) {
            ((AbstractPlugin) plugin).setPluginConstructionPortIfAbsent(this);
        }

        if (plugin instanceof IncludePlugin
                && injector.getExistingBinding(Key.get(ConfigFactory.class)) != null) {
            ((IncludePlugin) plugin).setConfigFactoryIfAbsent(injector.getInstance(ConfigFactory.class));
        }

        if (plugin instanceof ExitPlugin
                && injector.getExistingBinding(Key.get(ExecutionScopeContext.class)) != null) {
            try {
                Harvester owner = injector.getInstance(ExecutionScopeContext.class).getHarvester();
                ((ExitPlugin) plugin).setExecutionOwnerIfAbsent(owner);
            } catch (OutOfScopeException | IllegalStateException unavailableScope) {
                // Legacy construction outside an active scraper scope remains unscoped.
            }
        }
    }
}
