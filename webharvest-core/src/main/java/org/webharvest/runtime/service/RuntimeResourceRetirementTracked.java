/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.service;

import org.webharvest.runtime.resource.RuntimeResourceManager;

/**
 * Optional service capability exposing the asynchronous outcome of runtime-owned
 * resource retirement after the service has closed admission.
 *
 * <p>{@code isShutdown()} means that new work is rejected. It does not imply
 * that provider close actions have completed. Hosts that need to observe that
 * separate lifecycle phase can query this capability.</p>
 */
public interface RuntimeResourceRetirementTracked {

    /**
     * Returns the latest runtime-resource retirement outcome without waiting.
     * An incomplete result means one or more provider close actions may still
     * be running; it must not be interpreted as successful retirement.
     *
     * @return current immutable retirement outcome
     */
    RuntimeResourceManager.CloseResult getRuntimeResourceRetirementResult();
}
