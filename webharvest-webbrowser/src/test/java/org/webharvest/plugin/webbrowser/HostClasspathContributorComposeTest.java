package org.webharvest.plugin.webbrowser;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.util.List;

import org.testng.annotations.Test;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

public class HostClasspathContributorComposeTest {

    @Test
    public void contributorDescriptor_publishesThroughHostClasspathComposer() {
        PluginProviderDescriptor descriptor = new WebBrowserHostClasspathPluginContributor().descriptor();
        assertEquals(
                descriptor.provenance().sourceKind(),
                PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH);

        PluginDescriptorRegistryComposer.CompositionResult result =
                PluginDescriptorRegistryComposer.composeWithHostClasspath(
                        null, List.of(descriptor), List.of(), null);

        assertTrue(result.accepted(), result.diagnostics().toString());
    }
}