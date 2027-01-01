/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProvider;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.spi.ManagedExtensionSpiComponentRegistry;
import org.webharvest.runtime.extension.spi.ManagedExtensionSpiPlugin;

/**
 * Resolves managed extension dispatch bindings by loading admitted provider JARs from the
 * verified content store and activating {@link PluginProvider} entries through {@link ServiceLoader}.
 */
public final class ManagedExtensionSpiDispatchBindingResolver implements ManagedExtensionDispatchBindingResolver {

    private static final Logger LOG = LoggerFactory.getLogger(ManagedExtensionSpiDispatchBindingResolver.class);

    private final ManagedExtensionDirectory directory;
    private volatile ManagedExtensionReconcileResult reconcile;

    private ManagedExtensionSpiDispatchBindingResolver(ManagedExtensionDirectory directory) {
        this.directory = Objects.requireNonNull(directory, "directory");
    }

    /**
     * Creates a resolver scoped to one managed directory.
     *
     * @param directory managed extension directory
     * @return resolver instance
     */
    public static ManagedExtensionSpiDispatchBindingResolver forDirectory(ManagedExtensionDirectory directory) {
        return new ManagedExtensionSpiDispatchBindingResolver(directory);
    }

    /**
     * Supplies artifact metadata from the current reconciliation pass.
     *
     * @param reconcile latest reconcile result
     */
    public void attachReconcile(ManagedExtensionReconcileResult reconcile) {
        this.reconcile = Objects.requireNonNull(reconcile, "reconcile");
    }

    /**
     * Activates admitted external providers from verified store artifacts and registers SPI dispatch.
     *
     * @param admittedProviders providers authorized for the current registry generation
     * @return plugin id to {@link ManagedExtensionSpiPlugin} bindings for activated components
     */
    @Override
    public Map<String, Class<? extends Plugin>> bindingsFor(
            Collection<PluginProviderDescriptor> admittedProviders) {
        Objects.requireNonNull(admittedProviders, "admittedProviders");
        Map<String, ManagedExtensionSpiComponentRegistry.SpiComponentBinding> spiBindings = new HashMap<>();
        Map<String, Class<? extends Plugin>> dispatch = new HashMap<>();
        for (PluginProviderDescriptor descriptor : admittedProviders) {
            if (descriptor.provenance().sourceKind() != PluginDescriptorProvenance.SourceKind.EXTERNAL) {
                continue;
            }
            try {
                activateProvider(descriptor, spiBindings, dispatch);
            } catch (IOException | RuntimeException failure) {
                LOG.warn(
                        "Managed extension SPI activation failed for provider '{}': {}",
                        descriptor.providerId(),
                        failure.toString());
            }
        }
        ManagedExtensionSpiComponentRegistry.getInstance().replaceAll(spiBindings);
        return dispatch;
    }

    private void activateProvider(
            PluginProviderDescriptor descriptor,
            Map<String, ManagedExtensionSpiComponentRegistry.SpiComponentBinding> spiBindings,
            Map<String, Class<? extends Plugin>> dispatch) throws IOException {
        PromotedArtifact artifact = resolveArtifact(descriptor);
        directory.verifyStoredArtifact(artifact);
        URL jarUrl = artifact.storedPath().toUri().toURL();
        URLClassLoader classLoader = new URLClassLoader(new URL[] {jarUrl}, PluginProvider.class.getClassLoader());
        PluginProvider provider = null;
        try {
            for (PluginProvider candidate : ServiceLoader.load(PluginProvider.class, classLoader)) {
                if (descriptor.providerId().equals(candidate.providerId())) {
                    provider = candidate;
                    break;
                }
            }
            if (provider == null) {
                throw new IOException("No PluginProvider service for id " + descriptor.providerId());
            }
            provider.prepare(new org.webharvest.plugin.spi.PluginHostContext(
                    diagnostic -> { },
                    org.webharvest.plugin.spi.CancellationToken.NONE));
            for (PluginProviderDescriptor.Component component : descriptor.components()) {
                spiBindings.put(
                        component.pluginId(),
                        new ManagedExtensionSpiComponentRegistry.SpiComponentBinding(
                                descriptor.providerId(),
                                component.factoryId(),
                                provider));
                dispatch.put(component.pluginId(), ManagedExtensionSpiPlugin.class);
            }
        } catch (org.webharvest.plugin.spi.PluginException e) {
            IOException failure = new IOException(
                    "PluginProvider prepare failed for " + descriptor.providerId() + ": " + e.getMessage(),
                    e);
            if (provider != null) {
                try {
                    provider.close();
                } catch (Exception suppressed) {
                    failure.addSuppressed(suppressed);
                }
            }
            try {
                classLoader.close();
            } catch (IOException suppressed) {
                failure.addSuppressed(suppressed);
            }
            throw failure;
        } catch (RuntimeException | IOException failure) {
            if (provider != null) {
                try {
                    provider.close();
                } catch (Exception suppressed) {
                    failure.addSuppressed(suppressed);
                }
            }
            try {
                classLoader.close();
            } catch (IOException suppressed) {
                failure.addSuppressed(suppressed);
            }
            throw failure;
        }
    }

    private PromotedArtifact resolveArtifact(PluginProviderDescriptor descriptor) throws IOException {
        ManagedExtensionReconcileResult current = reconcile;
        if (current != null) {
            PromotedArtifact byLogical = current.artifacts().get(descriptor.provenance().sourceId());
            if (byLogical != null
                    && byLogical.contentDigest().value().equals(descriptor.artifactDigest())) {
                return byLogical;
            }
        }
        ArtifactContentDigest digest = ArtifactContentDigest.parse(descriptor.artifactDigest());
        return directory.promotedArtifactForDigest(digest);
    }
}