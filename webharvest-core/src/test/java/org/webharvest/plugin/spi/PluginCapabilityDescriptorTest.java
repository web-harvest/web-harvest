package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class PluginCapabilityDescriptorTest {

    @Test
    public void descriptorDefensivelyCopiesAndOrdersPorts() {
        List<PluginCapabilityDescriptor.Port> inputs = new ArrayList<>();
        inputs.add(port("z-input", "text", true, PluginCapabilityDescriptor.Multiplicity.SINGLE));
        inputs.add(port("a-input", "document", false, PluginCapabilityDescriptor.Multiplicity.MULTIPLE));

        PluginCapabilityDescriptor descriptor = descriptor(inputs, List.of());
        inputs.clear();

        assertEquals(descriptor.inputPorts().stream().map(PluginCapabilityDescriptor.Port::portId).toList(),
                List.of("a-input", "z-input"));
        expectThrows(UnsupportedOperationException.class,
                () -> descriptor.inputPorts().add(port(
                        "other", "text", false, PluginCapabilityDescriptor.Multiplicity.SINGLE)));
    }

    @Test
    public void descriptorTrimsButDoesNotRewriteIdentifiers() {
        PluginCapabilityDescriptor descriptor = new PluginCapabilityDescriptor(
                " provider:HTTP ", " Plugin.MixedCase ", " capability.v1 ", " role:Transform ",
                List.of(port(" input:Raw ", " type:Text ", true,
                        PluginCapabilityDescriptor.Multiplicity.SINGLE)), List.of());

        assertEquals(descriptor.providerId(), "provider:HTTP");
        assertEquals(descriptor.pluginId(), "Plugin.MixedCase");
        assertEquals(descriptor.capabilityId(), "capability.v1");
        assertEquals(descriptor.roleId(), "role:Transform");
        assertEquals(descriptor.inputPorts().get(0).portId(), "input:Raw");
        assertEquals(descriptor.inputPorts().get(0).valueTypeId(), "type:Text");
    }

    @Test
    public void descriptorRejectsNullAndBlankIdentityAndRole() {
        expectThrows(NullPointerException.class,
                () -> new PluginCapabilityDescriptor(null, "plugin", "capability", "role",
                        List.of(), List.of()));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginCapabilityDescriptor(" ", "plugin", "capability", "role",
                        List.of(), List.of()));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginCapabilityDescriptor("provider", "plugin", "capability", "  ",
                        List.of(), List.of()));
        expectThrows(NullPointerException.class,
                () -> new PluginCapabilityDescriptor("provider", "plugin", "capability", "role",
                        null, List.of()));
    }

    @Test
    public void portsRejectInvalidValuesAndDuplicateIdentitiesPerDirection() {
        expectThrows(NullPointerException.class,
                () -> port(null, "text", true, PluginCapabilityDescriptor.Multiplicity.SINGLE));
        expectThrows(IllegalArgumentException.class,
                () -> port(" ", "text", true, PluginCapabilityDescriptor.Multiplicity.SINGLE));
        expectThrows(IllegalArgumentException.class,
                () -> port("input", " ", true, PluginCapabilityDescriptor.Multiplicity.SINGLE));
        expectThrows(NullPointerException.class,
                () -> port("input", "text", true, null));

        PluginCapabilityDescriptor.Port duplicate = port(
                "same", "text", true, PluginCapabilityDescriptor.Multiplicity.SINGLE);
        expectThrows(IllegalArgumentException.class,
                () -> descriptor(List.of(duplicate, duplicate), List.of()));
    }

    @Test
    public void samePortIdentityMayExistInOppositeDirections() {
        PluginCapabilityDescriptor.Port input = port(
                "value", "text", true, PluginCapabilityDescriptor.Multiplicity.SINGLE);
        PluginCapabilityDescriptor.Port output = port(
                "value", "text", true, PluginCapabilityDescriptor.Multiplicity.SINGLE);

        PluginCapabilityDescriptor descriptor = descriptor(List.of(input), List.of(output));

        assertEquals(descriptor.inputPorts(), List.of(input));
        assertEquals(descriptor.outputPorts(), List.of(output));
    }

    private static PluginCapabilityDescriptor descriptor(
            List<PluginCapabilityDescriptor.Port> inputs,
            List<PluginCapabilityDescriptor.Port> outputs) {
        return new PluginCapabilityDescriptor("provider", "plugin", "capability", "role",
                inputs, outputs);
    }

    private static PluginCapabilityDescriptor.Port port(
            String id, String type, boolean required, PluginCapabilityDescriptor.Multiplicity multiplicity) {
        return new PluginCapabilityDescriptor.Port(id, type, required, multiplicity);
    }

    private static <T extends Throwable> void expectThrows(Class<T> expectedType, Runnable action) {
        Throwable actual = null;
        try {
            action.run();
        } catch (Throwable thrown) {
            actual = thrown;
        }
        if (actual == null) {
            fail("Expected " + expectedType.getName() + " to be thrown");
        }
        assertTrue(expectedType.isInstance(actual),
                "Expected " + expectedType.getName() + " but caught " + actual.getClass().getName());
    }
}
