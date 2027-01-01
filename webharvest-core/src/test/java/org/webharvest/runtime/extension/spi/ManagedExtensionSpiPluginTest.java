package org.webharvest.runtime.extension.spi;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;

import java.util.Map;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.spi.PluginHostContext;
import org.webharvest.plugin.spi.PluginInstance;
import org.webharvest.plugin.spi.PluginInvocation;
import org.webharvest.plugin.spi.PluginProvider;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.extension.spi.fixture.TestSpiProvider;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.plugin.spi.PluginResult;
import org.webharvest.plugin.spi.PluginValue;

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
                        "urn:example:csv",
                        "csv",
                        provider)));
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getNamespace()).thenReturn("urn:example:csv");
        when(configuration.getElementName()).thenReturn("csv");
        plugin.initialize(configuration);
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        Variable result = plugin.execute(context);
        assertEquals(result.toString(), "1");
    }

    @Test(expectedExceptions = PluginException.class)
    public void initialize_rejectsMissingQualifiedIdentity() throws Exception {
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getNamespace()).thenReturn(null);
        when(configuration.getElementName()).thenReturn("csv");
        plugin.initialize(configuration);
    }

    @Test
    public void execute_mapsTextStructuredOutput() throws Exception {
        bindProviderReturning(new PluginResult(Map.of("msg", new PluginValue.Text("hi"))));
        Variable result = runBoundPlugin("urn:example:csv", "csv");
        assertEquals(result.toString(), "hi");
    }

    @Test
    public void execute_returnsEmptyWhenNoStructuredOutput() throws Exception {
        bindProviderReturning(new PluginResult(Map.of()));
        Variable result = runBoundPlugin("urn:example:csv", "csv");
        assertSame(result, EmptyVariable.INSTANCE);
    }

    @Test(expectedExceptions = PluginException.class)
    public void initialize_rejectsBlankLocalName() throws Exception {
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getNamespace()).thenReturn("urn:example:csv");
        when(configuration.getElementName()).thenReturn(" ");
        plugin.initialize(configuration);
    }

    @Test(expectedExceptions = PluginException.class)
    public void initialize_rejectsUnknownBinding() throws Exception {
        ManagedExtensionSpiComponentRegistry.getInstance().replaceAll(Map.of());
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getNamespace()).thenReturn("urn:example:csv");
        when(configuration.getElementName()).thenReturn("csv");
        plugin.initialize(configuration);
    }

    private static void bindProviderReturning(PluginResult pluginResult) throws Exception {
        PluginProvider provider = new PluginProvider() {
            @Override
            public String providerId() {
                return TestSpiProvider.PROVIDER_ID;
            }

            @Override
            public void prepare(PluginHostContext context) {
                // no-op
            }

            @Override
            public PluginInstance create(String componentId, PluginHostContext context) {
                return new PluginInstance() {
                    @Override
                    public void initialize(org.webharvest.plugin.spi.PluginConfiguration configuration) {
                        // no-op
                    }

                    @Override
                    public PluginResult execute(PluginInvocation invocation) {
                        return pluginResult;
                    }

                    @Override
                    public void close() {
                        // no-op
                    }
                };
            }

            @Override
            public void close() {
                // no-op
            }
        };
        provider.prepare(new PluginHostContext(d -> { }, org.webharvest.plugin.spi.CancellationToken.NONE));
        ManagedExtensionSpiComponentRegistry.getInstance().replaceAll(Map.of(
                "csv.read",
                new ManagedExtensionSpiComponentRegistry.SpiComponentBinding(
                        TestSpiProvider.PROVIDER_ID,
                        "csv.read.factory",
                        "urn:example:csv",
                        "csv",
                        provider)));
    }

    private static Variable runBoundPlugin(String namespaceUri, String localName) throws Exception {
        ManagedExtensionSpiPlugin plugin = new ManagedExtensionSpiPlugin();
        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getNamespace()).thenReturn(namespaceUri);
        when(configuration.getElementName()).thenReturn(localName);
        plugin.initialize(configuration);
        return plugin.execute(mock(DynamicScopeContext.class));
    }
}