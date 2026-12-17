package org.webharvest.plugin.spi;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PluginValueTest {

    @Test
    void binaryValueDefensivelyCopiesInputAndOutput() {
        byte[] source = {1, 2, 3};
        PluginValue.Binary value = new PluginValue.Binary(source);
        source[0] = 9;

        byte[] returned = value.value();
        assertArrayEquals(new byte[] {1, 2, 3}, returned);
        returned[1] = 9;
        assertArrayEquals(new byte[] {1, 2, 3}, value.value());
    }

    @Test
    void nestedValuesAndValueContainersAreImmutable() {
        Map<String, PluginValue> nested = new HashMap<>();
        nested.put("count", new PluginValue.Decimal(new BigDecimal("2.50")));
        PluginValue.Structure structure = new PluginValue.Structure(nested);
        nested.put("other", new PluginValue.Flag(true));

        assertEquals(1, structure.fields().size());
        assertThrows(UnsupportedOperationException.class,
                () -> structure.fields().put("other", new PluginValue.Flag(true)));

        List<PluginValue> source = new ArrayList<>();
        source.add(new PluginValue.Text("before"));
        PluginValue.Sequence sequence = new PluginValue.Sequence(source);
        source.add(new PluginValue.Text("after"));
        assertEquals(1, sequence.values().size());
        assertThrows(UnsupportedOperationException.class,
                () -> sequence.values().add(new PluginValue.Flag(false)));
    }

    @Test
    void configurationInvocationAndResultCopyTheirMaps() {
        Map<String, PluginValue> source = new HashMap<>();
        source.put("name", new PluginValue.Text("first"));

        PluginConfiguration configuration = new PluginConfiguration(source);
        PluginInvocation invocation = new PluginInvocation(source);
        PluginResult result = new PluginResult(source);
        source.put("name", new PluginValue.Text("changed"));

        assertEquals("first", ((PluginValue.Text) configuration.values().get("name")).value());
        assertEquals("first", ((PluginValue.Text) invocation.inputs().get("name")).value());
        assertEquals("first", ((PluginValue.Text) result.outputs().get("name")).value());
        assertThrows(UnsupportedOperationException.class,
                () -> configuration.values().put("x", new PluginValue.Flag(true)));
        assertThrows(UnsupportedOperationException.class,
                () -> invocation.inputs().put("x", new PluginValue.Flag(true)));
        assertThrows(UnsupportedOperationException.class,
                () -> result.outputs().put("x", new PluginValue.Flag(true)));
    }
}
