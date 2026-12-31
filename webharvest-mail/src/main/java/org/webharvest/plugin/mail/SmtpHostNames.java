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
     * Returns whether {@code smtpHost} is a loopback literal acceptable for relaxed SMTP policies.
     *
     * <p>Only {@code localhost} (case-insensitive), IPv4 literals in {@code 127.0.0.0/8}, and IPv6
     * loopback literals (for example {@code ::1}) are accepted. Hostnames are never resolved via DNS.
     *
     * @param smtpHost configured SMTP host before or after template evaluation
     * @return true for loopback literals only
     */
    static boolean isLoopbackHost(String smtpHost) {
        if (smtpHost == null) {
            return false;
        }
        String trimmed = smtpHost.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        if ("localhost".equalsIgnoreCase(trimmed)) {
            return true;
        }
        String numeric = trimmed;
        if (numeric.startsWith("[") && numeric.endsWith("]") && numeric.length() > 2) {
            numeric = numeric.substring(1, numeric.length() - 1).trim();
        }
        if (!looksLikeIpLiteral(numeric)) {
            return false;
        }
        byte[] ipv4 = tryParseIpv4Literal(numeric);
        if (ipv4 != null) {
            return (ipv4[0] & 0xFF) == 127;
        }
        try {
            return InetAddress.getByName(numeric).isLoopbackAddress();
        } catch (UnknownHostException invalidLiteral) {
            return false;
        }
    }

    private static boolean looksLikeIpLiteral(String candidate) {
        if (candidate.indexOf(':') >= 0) {
            return candidate.matches("^[0-9A-Fa-f:.]+$");
        }
        return tryParseIpv4Literal(candidate) != null;
    }

    private static byte[] tryParseIpv4Literal(String candidate) {
        if (!candidate.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) {
            return null;
        }
        String[] parts = candidate.split("\\.");
        byte[] octets = new byte[4];
        for (int i = 0; i < 4; i++) {
            int value;
            try {
                value = Integer.parseInt(parts[i]);
            } catch (NumberFormatException overflow) {
                return null;
            }
            if (value < 0 || value > 255) {
                return null;
            }
            if (parts[i].length() > 1 && parts[i].charAt(0) == '0') {
                return null;
            }
            octets[i] = (byte) value;
        }
        return octets;
    }
}