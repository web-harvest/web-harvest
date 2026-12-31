/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * SMTP host classification helpers.
 */
final class SmtpHostNames {

    private SmtpHostNames() {
    }

    /**
     * Returns whether {@code smtpHost} names the local loopback interface.
     *
     * @param smtpHost configured SMTP host before or after template evaluation
     * @return true for localhost/loopback literals and addresses
     */
    static boolean isLoopbackHost(String smtpHost) {
        if (smtpHost == null) {
            return false;
        }
        String normalized = smtpHost.trim().toLowerCase();
        if (normalized.isEmpty()) {
            return false;
        }
        if ("localhost".equals(normalized) || "127.0.0.1".equals(normalized) || "::1".equals(normalized)) {
            return true;
        }
        try {
            return InetAddress.getByName(smtpHost.trim()).isLoopbackAddress();
        } catch (UnknownHostException unresolved) {
            return false;
        }
    }
}