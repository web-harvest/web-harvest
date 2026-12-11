package org.webharvest.plugin.spi;

import java.util.Objects;

/**
 * Immutable, non-secret diagnostic emitted by a plugin.
 *
 * @param level severity
 * @param code stable diagnostic code
 * @param message human-readable message; implementations must not include
 *                secret plaintext
 */
public record PluginDiagnostic(Level level, String code, String message) {

    public PluginDiagnostic {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        if (code.isBlank()) {
            throw new IllegalArgumentException("code must not be blank");
        }
    }

    /** Diagnostic severity. */
    public enum Level {
        INFO,
        WARNING,
        ERROR
    }
}
