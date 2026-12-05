package org.webharvest.plugin.core;

import java.util.Arrays;

import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfigurationSchema;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Metadata contract for DefPlugin.
 *
 * <p>Variable assignment and child execution are covered by the XML runtime
 * integration tests; this class does not duplicate those contracts with
 * context-only setup tests.</p>
 */
public class DefPluginTest {

    @Test
    public void exposesDefaultAndOverwriteCompatibilityAttributes() {
        PluginConfigurationSchema schema = new DefPlugin().getConfigurationSchema();

        assertNotNull(schema.getAttribute("default"));
        assertNotNull(schema.getAttribute("overwrite"));
        assertTrue(Arrays.asList(schema.getOptionalAttributes()).contains("default"));
        assertTrue(Arrays.asList(schema.getOptionalAttributes()).contains("overwrite"));
    }
    @Test(description = "Test DefPlugin metadata")
    public void testDefPluginMetadata() {
        DefPlugin plugin = new DefPlugin();
        assertNotNull(plugin.getMetadata(), "Plugin should have metadata");
        assertEquals(plugin.getMetadata().getName(), "Define Variable",
                "Plugin name should be 'Define Variable'");
    }
}
