/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.spi;

import java.util.Map;

import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.spi.CancellationToken;
import org.webharvest.plugin.spi.PluginDiagnostic;
import org.webharvest.plugin.spi.PluginHostContext;
import org.webharvest.plugin.spi.PluginInstance;
import org.webharvest.plugin.spi.PluginInvocation;
import org.webharvest.plugin.spi.PluginResult;
import org.webharvest.plugin.spi.PluginValue;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Host-side {@link org.webharvest.plugin.Plugin} adapter for SPI components admitted from
 * managed extension artifacts.
 */
public final class ManagedExtensionSpiPlugin extends AbstractPlugin {

    private static final PluginHostContext HOST_CONTEXT = new PluginHostContext(
            (PluginDiagnostic diagnostic) -> { },
            CancellationToken.NONE);

    private ManagedExtensionSpiComponentRegistry.SpiComponentBinding binding;

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        String namespaceUri = configuration.getNamespace();
        String localName = configuration.getElementName();
        if (namespaceUri == null || namespaceUri.isBlank() || localName == null || localName.isBlank()) {
            throw new PluginException("Managed SPI plugin missing qualified XML identity in configuration");
        }
        binding = ManagedExtensionSpiComponentRegistry.getInstance()
                .bindingForQualifiedXml(namespaceUri, localName);
        if (binding == null) {
            throw new PluginException(
                    "No managed SPI binding for qualified element {"
                            + namespaceUri
                            + "}"
                            + localName);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        final PluginInstance instance;
        try {
            instance = binding.newInstance(HOST_CONTEXT);
        } catch (org.webharvest.plugin.spi.PluginException e) {
            throw new RuntimeException("Failed to create managed SPI plugin instance: " + e.getMessage(), e);
        }
        try {
            instance.initialize(new org.webharvest.plugin.spi.PluginConfiguration(Map.of()));
            PluginResult result = instance.execute(new PluginInvocation(Map.of()));
            Object primary = firstStructuredValue(result);
            if (primary == null) {
                return EmptyVariable.INSTANCE;
            }
            return new NodeVariable(String.valueOf(primary));
        } catch (org.webharvest.plugin.spi.PluginException e) {
            throw new RuntimeException("Managed SPI plugin execution failed: " + e.getMessage(), e);
        } finally {
            try {
                instance.close();
            } catch (org.webharvest.plugin.spi.PluginException ignored) {
                // best-effort instance close
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) {
        // descriptor-driven validation covers structure
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public org.webharvest.plugin.PluginMetadata getMetadata() {
        return null;
    }

    private static Object firstStructuredValue(PluginResult result) {
        if (result == null || result.outputs() == null || result.outputs().isEmpty()) {
            return null;
        }
        for (Map.Entry<String, PluginValue> entry : result.outputs().entrySet()) {
            PluginValue value = entry.getValue();
            if (value instanceof PluginValue.Decimal decimal) {
                return decimal.value();
            }
            if (value instanceof PluginValue.Text text) {
                return text.value();
            }
            if (value instanceof PluginValue.Flag flag) {
                return flag.value();
            }
        }
        return null;
    }
}