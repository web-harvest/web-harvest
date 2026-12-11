package org.webharvest.plugin.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PluginSpiContractTest {

    @Test
    void providerAndInstanceAreExplicitlyCloseable() {
        assertTrue(AutoCloseable.class.isAssignableFrom(PluginProvider.class));
        assertTrue(AutoCloseable.class.isAssignableFrom(PluginInstance.class));
    }

    @Test
    void executePreservesInterruptionAsASeparateCheckedSignal() throws Exception {
        Method execute = PluginInstance.class.getMethod("execute", PluginInvocation.class);
        assertTrue(Arrays.asList(execute.getExceptionTypes()).contains(InterruptedException.class));
        assertTrue(Arrays.asList(execute.getExceptionTypes()).contains(PluginException.class));
    }

    @Test
    void hostContextExposesOnlyTypedNarrowHooks() {
        assertEquals(2, PluginHostContext.class.getRecordComponents().length);
        assertEquals(DiagnosticSink.class,
                PluginHostContext.class.getRecordComponents()[0].getType());
        assertEquals(CancellationToken.class,
                PluginHostContext.class.getRecordComponents()[1].getType());
    }
}
