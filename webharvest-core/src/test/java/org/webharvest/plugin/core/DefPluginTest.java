package org.webharvest.plugin.core;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

/**
 * Metadata contract for DefPlugin.
 *
 * <p>Variable assignment and child execution are covered by the XML runtime
 * integration tests; this class does not duplicate those contracts with
 * context-only setup tests.</p>
 */
public class DefPluginTest {

    @Test(description = "Test DefPlugin metadata")
    public void testDefPluginMetadata() {
        DefPlugin plugin = new DefPlugin();
        assertNotNull(plugin.getMetadata(), "Plugin should have metadata");
        assertEquals(plugin.getMetadata().getName(), "Define Variable",
                "Plugin name should be 'Define Variable'");
    }

    @Test
    public void exposesHistoricalVariableAttributesInConfigurationSchema() {
        DefPlugin plugin = new DefPlugin();
        org.webharvest.plugin.PluginConfigurationSchema schema = plugin.getConfigurationSchema();

        assertNotNull(schema.getAttribute("var"));
        assertNotNull(schema.getAttribute("name"));
        assertNotNull(schema.getAttribute("value"));
        assertNotNull(schema.getAttribute("default"));
        assertNotNull(schema.getAttribute("overwrite"));
        assertEquals(schema.getRequiredAttributes().length, 0,
            "The schema accepts either the current var or historical name spelling");
    }
}
