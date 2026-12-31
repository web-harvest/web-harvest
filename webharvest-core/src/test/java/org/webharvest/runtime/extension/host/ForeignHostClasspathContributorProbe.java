/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Observes whether a foreign host-classpath contributor constructor ran.
 */
public final class ForeignHostClasspathContributorProbe {

    public static final AtomicBoolean CONTRIBUTOR_CONSTRUCTED = new AtomicBoolean(false);

    private ForeignHostClasspathContributorProbe() {
    }
}