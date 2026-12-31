/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.util.Arrays;

/**
 * Short-lived SMTP username/password material resolved through a host capability.
 * Callers must {@link #close()} when finished so password bytes can be cleared.
 */
public final class SmtpCredentials implements AutoCloseable {

    private final String username;
    private final char[] password;

    SmtpCredentials(String username, char[] password) {
        if (username == null || username.isEmpty()) {
            throw new IllegalArgumentException("SMTP username must not be empty");
        }
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("SMTP password must not be empty");
        }
        this.username = username;
        this.password = password.clone();
    }

    String username() {
        return username;
    }

    char[] password() {
        return password.clone();
    }

    /**
     * Clears the in-memory password copy held by this credential handle.
     */
    @Override
    public void close() {
        Arrays.fill(password, '\0');
    }
}