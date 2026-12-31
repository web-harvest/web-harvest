/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Closed vocabulary of host-understood plugin permission identifiers.
 *
 * <p>Descriptors may declare these permissions; unknown permissions fail closed at activation.</p>
 */
public final class CanonicalPluginPermissions {

    /** Read files through host file APIs. */
    public static final String FS_READ = "fs.read";
    /** Write files through host file APIs. */
    public static final String FS_WRITE = "fs.write";
    /** Outbound network connections initiated by the plugin. */
    public static final String NET_OUTBOUND = "net.outbound";
    /** Database access through host-managed connections. */
    public static final String DB = "db";
    /** Embedded or driven browser automation. */
    public static final String BROWSER = "browser";
    /** Script evaluation (for example JSR-223) under host policy. */
    public static final String SCRIPT = "script";
    /** Execute external processes. */
    public static final String PROCESS_EXEC = "process.exec";

  private static final Set<String> ALL = Set.of(
            FS_READ,
            FS_WRITE,
            NET_OUTBOUND,
            DB,
            BROWSER,
            SCRIPT,
            PROCESS_EXEC);

    private CanonicalPluginPermissions() {
    }

    /**
     * Returns the immutable set of canonical permission identifiers.
     *
     * @return closed permission vocabulary
     */
    public static Set<String> all() {
        return ALL;
    }

    /**
     * Returns a mutable copy suitable for policy construction.
     *
     * @return new linked set containing every canonical permission
     */
    public static Set<String> copySet() {
        return new LinkedHashSet<>(ALL);
    }
}