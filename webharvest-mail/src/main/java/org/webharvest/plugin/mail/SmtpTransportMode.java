/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.webharvest.plugin.exceptions.PluginValidationException;

/**
 * Explicit SMTP transport security modes. Port numbers do not imply a mode;
 * {@link #PLAIN} remains cleartext even on submission-style ports unless
 * {@code smtp-transport} requests encryption.
 */
enum SmtpTransportMode {

    /** Cleartext SMTP; STARTTLS and implicit TLS are disabled. */
    PLAIN("plain"),

    /** Opportunistic socket, then required STARTTLS upgrade (fail-closed). */
    STARTTLS("starttls"),

    /** Implicit TLS from the first byte (SMTPS-style). */
    TLS("tls");

    private final String configToken;

    SmtpTransportMode(String configToken) {
        this.configToken = configToken;
    }

    String configToken() {
        return configToken;
    }

    static SmtpTransportMode fromConfiguration(String rawValue) throws PluginValidationException {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return PLAIN;
        }
        String normalized = rawValue.trim().toLowerCase();
        for (SmtpTransportMode mode : values()) {
            if (mode.configToken.equals(normalized)) {
                return mode;
            }
        }
        throw new PluginValidationException(
                "Unsupported smtp-transport value '" + rawValue + "'. "
                        + "Use plain, starttls, or tls.");
    }
}