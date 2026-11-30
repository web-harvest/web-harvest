/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.service;

/** Optional host capability for a unified point-in-time runtime termination report. */
public interface RuntimeTerminationTracked {

    /**
     * Returns the current immutable view across session execution, registrations
     * and resource retirement. Call again to observe late lifecycle updates.
     *
     * @return current runtime termination snapshot
     */
    RuntimeTerminationReport getTerminationReport();
}
