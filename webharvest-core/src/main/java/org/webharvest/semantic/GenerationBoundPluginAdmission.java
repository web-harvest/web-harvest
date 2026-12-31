/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.semantic;

import java.util.Objects;

/**
 * Admission rules for generation-bound structural validation and configuration loading.
 */
public final class GenerationBoundPluginAdmission {

    private GenerationBoundPluginAdmission() {
    }

    /**
     * @param resolution element resolution from a generation-bound {@link PluginDescriptorIndex}
     * @return whether the element is admitted for execution on the pinned generation
     */
    public static boolean isRuntimeExecutable(PluginResolution resolution) {
        Objects.requireNonNull(resolution, "resolution");
        return resolution.getStatus() == PluginResolutionStatus.RESOLVED
                && resolution.getRuntimeAvailabilityStatus()
                        == RuntimeAvailabilityStatus.QUALIFIED_DISPATCH_ADMITTED;
    }
}