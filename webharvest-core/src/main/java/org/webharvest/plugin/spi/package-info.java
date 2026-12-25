/**
 * Versioned, data-only plugin descriptor contract used by Core validation and
 * descriptor-only projection.
 *
 * <p>Descriptor format version {@code "1"} is preview. Compatibility evaluation
 * fails closed. These types do not load provider implementations and do not
 * grant authorization. The independent public provider SPI lives in
 * {@code webharvest-plugin-spi}. {@code ImmutablePluginDescriptorRegistry}
 * publishes immutable descriptor snapshots without loading provider classes.
 * {@code ExternalPluginDescriptorLoader} loads a bounded external descriptor
 * document and fails closed without discovering artifacts or changing dispatch.</p>
 */
package org.webharvest.plugin.spi;
