package org.webharvest.plugin.spi;

import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class PluginCapabilityCatalogTest {

    @Test
    public void catalogOrdersDescriptorsIndependentlyOfInputOrder() {
        PluginCapabilityDescriptor first = descriptor("provider-b", "plugin", "capability");
        PluginCapabilityDescriptor second = descriptor("provider-a", "plugin-z", "capability");
        PluginCapabilityDescriptor third = descriptor("provider-a", "plugin-a", "capability");

        PluginCapabilityCatalog forward = new PluginCapabilityCatalog(List.of(first, second, third));
        PluginCapabilityCatalog reverse = new PluginCapabilityCatalog(List.of(third, second, first));

        assertEquals(forward.descriptors(), reverse.descriptors());
        assertEquals(forward.descriptors(), List.of(third, second, first));
        expectThrows(UnsupportedOperationException.class,
                () -> forward.descriptors().clear());
    }

    @Test
    public void catalogDefensivelyCopiesInputCollection() {
        List<PluginCapabilityDescriptor> source = new ArrayList<>();
        PluginCapabilityDescriptor descriptor = descriptor("provider", "plugin", "capability");
        source.add(descriptor);

        PluginCapabilityCatalog catalog = new PluginCapabilityCatalog(source);
        source.clear();

        assertEquals(catalog.descriptors(), List.of(descriptor));
    }

    @Test
    public void catalogRejectsDuplicateCompositeIdentity() {
        PluginCapabilityDescriptor first = descriptor("provider", "plugin", "capability");
        PluginCapabilityDescriptor duplicate = new PluginCapabilityDescriptor(
                "provider", "plugin", "capability", "different-role", List.of(), List.of());

        expectThrows(IllegalArgumentException.class,
                () -> new PluginCapabilityCatalog(List.of(first, duplicate)));
    }

    @Test
    public void catalogFindsByCompleteIdentityAndReturnsEmptyWhenMissing() {
        PluginCapabilityDescriptor descriptor = descriptor("provider", "plugin", "capability");
        PluginCapabilityCatalog catalog = new PluginCapabilityCatalog(List.of(descriptor));

        assertEquals(catalog.find("provider", "plugin", "capability").orElseThrow(), descriptor);
        assertEquals(catalog.find(new PluginCapabilityCatalog.Identity(
                "provider", "plugin", "capability")).orElseThrow(), descriptor);
        assertTrue(catalog.find("other-provider", "plugin", "capability").isEmpty());
        assertTrue(catalog.find("provider", "other-plugin", "capability").isEmpty());
        assertTrue(catalog.find("provider", "plugin", "other-capability").isEmpty());
    }

    @Test
    public void identityRejectsNullAndBlankParts() {
        expectThrows(NullPointerException.class,
                () -> new PluginCapabilityCatalog.Identity(null, "plugin", "capability"));
        expectThrows(IllegalArgumentException.class,
                () -> new PluginCapabilityCatalog.Identity("provider", " ", "capability"));
    }

    @Test
    public void catalogIsDescriptorOnlyAndDoesNotResolveImplementations() {
        PluginCapabilityDescriptor descriptor = descriptor("provider", "plugin", "capability");
        PluginCapabilityCatalog catalog = new PluginCapabilityCatalog(List.of(descriptor));

        assertEquals(catalog.descriptors().get(0), descriptor);
        assertEquals(PluginCapabilityCatalog.class.getDeclaredFields().length, 2);
        assertEquals(PluginCapabilityCatalog.class.getDeclaredConstructors().length, 1);
    }

    private static PluginCapabilityDescriptor descriptor(
            String provider, String plugin, String capability) {
        return new PluginCapabilityDescriptor(provider, plugin, capability, "role", List.of(), List.of());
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
