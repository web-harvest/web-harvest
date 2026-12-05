package org.webharvest.plugin.core;

import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.fail;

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
    public void validatesCurrentAndHistoricalVariableNamesAndRejectsMissingConfiguration() throws Exception {
        TestableDefPlugin plugin = new TestableDefPlugin();

        try {
            plugin.validate(null);
            fail("A null definition configuration must be rejected");
        } catch (PluginValidationException expected) {
            assertNotNull(expected.getMessage());
        }

        DefaultPluginConfiguration missingName = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        try {
            plugin.validate(missingName);
            fail("A definition without var or name must be rejected");
        } catch (PluginValidationException expected) {
            assertNotNull(expected.getMessage());
        }

        DefaultPluginConfiguration currentName = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        currentName.setProperty("var", "currentName");
        plugin.validate(currentName);

        DefaultPluginConfiguration historicalName = new DefaultPluginConfiguration(
            "var-def", "http://web-harvest.sourceforge.net/schema/1.0/config", "var-def");
        historicalName.setProperty("name", "historicalName");
        plugin.validate(historicalName);
    }

    private static final class TestableDefPlugin extends DefPlugin {
        private void validate(PluginConfiguration configuration) throws PluginValidationException {
            doValidateConfiguration(configuration);
        }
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
