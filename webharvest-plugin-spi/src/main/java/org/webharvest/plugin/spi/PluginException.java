package org.webharvest.plugin.spi;

import java.util.Objects;

/**
 * Checked failure reported by a provider or instance for a non-interruption
 * lifecycle or execution error.
 */
public final class PluginException extends Exception {
    private static final long serialVersionUID = 1L;

    /** Stable machine-readable failure code carried by this exception. */
    private final String code;

    /**
     * Creates a plugin failure with a stable diagnostic code.
     *
     * @param code non-blank machine-readable code
     * @param message human-readable detail
     */
    public PluginException(String code, String message) {
        super(Objects.requireNonNull(message, "message"));
        this.code = requireCode(code);
    }

    /**
     * Creates a plugin failure with a stable diagnostic code and cause.
     *
     * @param code non-blank machine-readable code
     * @param message human-readable detail
     * @param cause original failure
     */
    public PluginException(String code, String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"),
                Objects.requireNonNull(cause, "cause"));
        this.code = requireCode(code);
    }

    /**
     * Returns the stable machine-readable failure code.
     *
     * @return failure code
     */
    public String code() {
        return code;
    }

    private static String requireCode(String value) {
        Objects.requireNonNull(value, "code");
        if (value.isBlank()) {
            throw new IllegalArgumentException("code must not be blank");
        }
        return value;
    }
}
