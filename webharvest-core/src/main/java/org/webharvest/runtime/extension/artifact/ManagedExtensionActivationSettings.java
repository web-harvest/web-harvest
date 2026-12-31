/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Static host configuration for the managed extension directory (v2.3).
 *
 * <p>The directory feature is disabled unless {@value #ENABLED_PROPERTY} is {@code true}.
 * Broader layered configuration is tracked in #424.</p>
 */
public final class ManagedExtensionActivationSettings {

    /**
     * When {@code true}, the host scans the managed extension directory at service startup.
     */
    public static final String ENABLED_PROPERTY = "webharvest.extensions.managed.enabled";

    /**
     * Optional override for the managed extension root directory.
     */
    public static final String DIRECTORY_PROPERTY = "webharvest.extensions.managed.directory";

    /**
     * Documented default relative to the user home: {@code ~/.webharvest/extensions/managed}.
     */
    public static final String DEFAULT_RELATIVE_DIRECTORY = ".webharvest/extensions/managed";

    private final boolean enabled;
    private final Path directoryRoot;

    private ManagedExtensionActivationSettings(boolean enabled, Path directoryRoot) {
        this.enabled = enabled;
        this.directoryRoot = directoryRoot;
    }

    /**
     * Resolves activation settings from JVM system properties.
     *
     * @return resolved settings
     */
    public static ManagedExtensionActivationSettings fromSystemProperties() {
        boolean enabled = Boolean.parseBoolean(System.getProperty(ENABLED_PROPERTY, "false").trim());
        String configured = System.getProperty(DIRECTORY_PROPERTY);
        Path root;
        if (configured == null || configured.isBlank()) {
            String home = System.getProperty("user.home", ".").trim();
            root = Path.of(home, ".webharvest", "extensions", "managed").normalize();
        } else {
            root = Path.of(configured.trim()).normalize();
        }
        return new ManagedExtensionActivationSettings(enabled, root);
    }

    /**
     * Creates explicit settings for tests.
     *
     * @param enabled whether managed extensions are enabled
     * @param directoryRoot directory root
     * @return settings instance
     */
    public static ManagedExtensionActivationSettings of(boolean enabled, Path directoryRoot) {
        return new ManagedExtensionActivationSettings(enabled, Objects.requireNonNull(directoryRoot));
    }

  /**
     * Whether managed-extension reconciliation runs at service startup.
     *
     * @return {@code true} when enabled
     */
    public boolean enabled() {
        return enabled;
    }

    /**
     * Root path of the managed directory tree.
     *
     * @return absolute or relative directory root as configured
     */
    public Path directoryRoot() {
        return directoryRoot;
    }
}