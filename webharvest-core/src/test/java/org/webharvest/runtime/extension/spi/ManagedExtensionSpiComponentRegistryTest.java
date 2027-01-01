package org.webharvest.runtime.extension.spi;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

import java.util.Map;
import org.testng.annotations.Test;
import org.webharvest.runtime.extension.spi.fixture.TestSpiProvider;

public class ManagedExtensionSpiComponentRegistryTest {

    @Test
    public void replaceAll_and_bindingFor_roundTrip() throws Exception {
        TestSpiProvider provider = new TestSpiProvider();
        ManagedExtensionSpiComponentRegistry registry = ManagedExtensionSpiComponentRegistry.getInstance();
        registry.replaceAll(Map.of(
                "csv.read",
                new ManagedExtensionSpiComponentRegistry.SpiComponentBinding(
                        TestSpiProvider.PROVIDER_ID,
                        "csv.read.factory",
                        "urn:example:csv",
                        "csv",
                        provider)));
        assertEquals(registry.bindingFor("csv.read").providerId(), TestSpiProvider.PROVIDER_ID);
        assertEquals(
                registry.bindingForQualifiedXml("urn:example:csv", "csv").providerId(),
                TestSpiProvider.PROVIDER_ID);
        registry.replaceAll(Map.of());
        assertNull(registry.bindingFor("csv.read"));
    }
}