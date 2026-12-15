package org.webharvest.plugin.spi;

import java.util.Map;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

/**
 * Compile-time contract proving Core's declared dependency exposes the
 * independent public Plugin SPI API on its test classpath.
 */
public class PluginSpiReactorDependencyTest {

    @Test
    public void coreResolvesPublicProviderInstanceContextAndValueTypes() throws Exception {
        Class<PluginProvider> providerType = PluginProvider.class;
        Class<PluginInstance> instanceType = PluginInstance.class;
        Class<PluginHostContext> contextType = PluginHostContext.class;
        Class<PluginConfiguration> configurationType = PluginConfiguration.class;
        Class<PluginInvocation> invocationType = PluginInvocation.class;
        Class<PluginResult> resultType = PluginResult.class;

        PluginHostContext context = new PluginHostContext(diagnostic -> { }, CancellationToken.NONE);
        PluginConfiguration configuration =
                new PluginConfiguration(Map.of("mode", new PluginValue.Text("preview")));
        PluginInvocation invocation =
                new PluginInvocation(Map.of("input", new PluginValue.Text("payload")));
        PluginResult result = new PluginResult(Map.of("output", new PluginValue.Text("accepted")));

        assertNotNull(context);
        assertNotNull(configuration.values().get("mode"));
        assertNotNull(invocation.inputs().get("input"));
        assertNotNull(result.outputs().get("output"));

        assertEquals(providerType.getMethod("prepare", PluginHostContext.class).getReturnType(), void.class);
        assertEquals(providerType.getMethod("create", String.class, PluginHostContext.class).getReturnType(),
                PluginInstance.class);
        assertEquals(instanceType.getMethod("initialize", PluginConfiguration.class).getReturnType(), void.class);
        assertEquals(instanceType.getMethod("execute", PluginInvocation.class).getReturnType(), PluginResult.class);
        assertEquals(contextType.getRecordComponents().length, 2);
        assertEquals(configurationType.getRecordComponents().length, 1);
        assertEquals(invocationType.getRecordComponents().length, 1);
        assertEquals(resultType.getRecordComponents().length, 1);
    }
}
