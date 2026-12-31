/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

/**
 * Effective SMTP transport and authentication settings after legacy migration.
 */
final class SmtpResolvedSecuritySettings {

    private final SmtpTransportMode transportMode;
    private final boolean smtpAuthRequested;
    private final boolean trustServerCertificate;
    private final String smtpCredentialRef;

    SmtpResolvedSecuritySettings(
            SmtpTransportMode transportMode,
            boolean smtpAuthRequested,
            boolean trustServerCertificate,
            String smtpCredentialRef) {
        this.transportMode = transportMode;
        this.smtpAuthRequested = smtpAuthRequested;
        this.trustServerCertificate = trustServerCertificate;
        this.smtpCredentialRef = smtpCredentialRef;
    }

    SmtpTransportMode transportMode() {
        return transportMode;
    }

    boolean smtpAuthRequested() {
        return smtpAuthRequested;
    }

    boolean trustServerCertificate() {
        return trustServerCertificate;
    }

    String smtpCredentialRef() {
        return smtpCredentialRef;
    }
}