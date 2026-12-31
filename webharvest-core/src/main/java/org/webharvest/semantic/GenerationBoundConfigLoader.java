/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.semantic;

import java.util.Objects;

import org.webharvest.definition.BufferConfigSource;
import org.webharvest.definition.Config;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Loads configuration XML against one pinned {@link RuntimePluginRegistryGeneration}.
 *
 * <p>Parsing uses {@link StreamingXmlParser}; every element in the resulting tree must
 * resolve through {@link PluginDescriptorIndex#fromRuntimeRegistryGeneration} for that
 * generation so execution cannot diverge from generation-bound validation.</p>
 */
public final class GenerationBoundConfigLoader {

    private GenerationBoundConfigLoader() {
    }

    /**
     * Loads {@code xml} and verifies the configuration tree against {@code generation}.
     *
     * @param xml configuration document
     * @param generation pinned registry generation
     * @return loaded configuration
     * @throws IllegalArgumentException when loading or generation verification fails
     */
    public static Config load(String xml, RuntimePluginRegistryGeneration generation) {
        Objects.requireNonNull(xml, "xml");
        Objects.requireNonNull(generation, "generation");
        try {
            XMLConfig config = new XMLConfig(
                    new BufferConfigSource(xml),
                    new StreamingXmlParser());
            config.reload();
            verifyConfigurationTree(config.getConfigurationTree(), generation);
            return config;
        } catch (RuntimeException failure) {
            throw new IllegalArgumentException("Failed to load validated XML configuration", failure);
        }
    }

    private static void verifyConfigurationTree(
            PluginConfigurationTree tree,
            RuntimePluginRegistryGeneration generation) {
        PluginDescriptorIndex index =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);
        verifyNode(tree, index);
    }

    private static void verifyNode(PluginConfigurationTree tree, PluginDescriptorIndex index) {
        PluginConfiguration configuration = tree.getConfiguration();
        String namespaceUri = configuration.getNamespace() == null ? "" : configuration.getNamespace();
        String localName = tree.getPluginElementName();
        PluginResolution resolution = index.resolve(namespaceUri, localName);
        if (!GenerationBoundPluginAdmission.isRuntimeExecutable(resolution)) {
            throw new IllegalArgumentException(
                    "Configuration element is not admitted by qualified dispatch for the pinned "
                            + "registry generation: {" + namespaceUri + "}" + localName);
        }
        for (PluginConfigurationTree child : tree.getChildren()) {
            verifyNode(child, index);
        }
    }
}