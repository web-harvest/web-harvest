package org.webharvest.runtime.extension.spi;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;

import java.util.Map;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.spi.PluginHostContext;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.extension.spi.fixture.TestSpiProvider;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

public class ManagedExtensionSpiPluginTest {

    @AfterMethod
    public void clearRegistry() {
        ManagedExtensionSpiComponentRegistry.getInstance().replaceAll(Map.of());
    }

    @Test
    public void execute_delegatesToBoundSpiInstance() throws Exception {
        TestSpiProvider provider = new TestSpiProvider();
        provider.prepare(new PluginHostContext(d -> { }, org.webharvest.plugin.spi.CancellationToken.NONE));
        ManagedExtensionSpiComponentRegistry.getInstance().replaceAll(Map.of(
                "csv.read",
                new ManagedExtensionSpiComponentRegistry.SpiComponentBinding(
                        TestSpiProvider.PROVIDER_ID,
                        "csv.read.factory",
                        provider)));
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getPluginId()).thenReturn("csv.read");
        plugin.initialize(configuration);
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        Variable result = plugin.execute(context);
        assertEquals(result.toString(), "1");
    }

    @Test(expectedExceptions = PluginException.class)
    public void initialize_rejectsMissingPluginId() throws Exception {
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getPluginId()).thenReturn(" ");
        plugin.initialize(configuration);
    }

    @Test(expectedExceptions = PluginException.class)
    public void initialize_rejectsUnknownBinding() throws Exception {
        ManagedExtensionSpiComponentRegistry.getInstance().replaceAll(Map.of());
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getPluginId()).thenReturn("csv.read");
        plugin.initialize(configuration);
    }
}