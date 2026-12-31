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
    private final SmtpTlsTrustConfiguration tlsTrustConfiguration;
    private final String smtpCredentialRef;

    SmtpResolvedSecuritySettings(
            SmtpTransportMode transportMode,
            boolean smtpAuthRequested,
            SmtpTlsTrustConfiguration tlsTrustConfiguration,
            String smtpCredentialRef) {
        this.transportMode = transportMode;
        this.smtpAuthRequested = smtpAuthRequested;
        this.tlsTrustConfiguration = tlsTrustConfiguration;
        this.smtpCredentialRef = smtpCredentialRef;
    }

    SmtpTransportMode transportMode() {
        return transportMode;
    }

    boolean smtpAuthRequested() {
        return smtpAuthRequested;
    }

    SmtpTlsTrustConfiguration tlsTrustConfiguration() {
        return tlsTrustConfiguration;
    }

    boolean trustServerCertificate() {
        return tlsTrustConfiguration.deprecatedTrustServerCertificate();
    }

    String smtpCredentialRef() {
        return smtpCredentialRef;
    }
}