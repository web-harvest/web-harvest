/**
 * Preview public provider SPI for WebHarvest plugins.
 *
 * <p>Artifact {@code org.webharvest:webharvest-plugin-spi:1.0.0-preview} is
 * unstable. Hosts prepare a {@link org.webharvest.plugin.spi.PluginProvider},
 * create one {@link org.webharvest.plugin.spi.PluginInstance} per invocation,
 * and close the provider after instances retire. Descriptor validation and
 * semantic projection are owned by the Core descriptor contract.</p>
 */
package org.webharvest.plugin.spi;
