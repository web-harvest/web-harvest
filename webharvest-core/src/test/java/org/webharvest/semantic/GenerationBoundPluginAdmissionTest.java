package org.webharvest.semantic;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

public class GenerationBoundPluginAdmissionTest {

    @Test
    public void admitsOnlyQualifiedDispatchForResolvedElements() {
        PluginResolution admitted = PluginResolution.resolved(
                Stage1PluginDescriptor.builder()
                        .id("probe")
                        .namespaceUri("urn:probe")
                        .localName("probe")
                        .className("x")
                        .build(),
                RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_ADMITTED);
        PluginResolution rejected = PluginResolution.resolved(
                admitted.getDescriptor().orElseThrow(),
                RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_REJECTED);
        PluginResolution unknown = PluginResolution.unknown("urn:probe", "missing");

        assertTrue(GenerationBoundPluginAdmission.isRuntimeExecutable(admitted));
        assertFalse(GenerationBoundPluginAdmission.isRuntimeExecutable(rejected));
        assertFalse(GenerationBoundPluginAdmission.isRuntimeExecutable(unknown));
    }
}