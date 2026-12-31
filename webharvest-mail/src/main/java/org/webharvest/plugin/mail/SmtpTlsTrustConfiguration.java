/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

/**
 * Effective SMTP TLS trust material declared in configuration (paths may still contain
 * unevaluated templates until send time).
 */
final class SmtpTlsTrustConfiguration {

    static final String TRUST_STORE_PATH_ATT_NAME = "smtp-trust-store-path";
    static final String TRUST_STORE_TYPE_ATT_NAME = "smtp-trust-store-type";
    static final String TRUST_STORE_PASSWORD_ATT_NAME = "smtp-trust-store-password";
    static final String CERTIFICATE_PIN_SHA256_ATT_NAME = "smtp-certificate-pin-sha256";

    private final boolean deprecatedTrustServerCertificate;
    private final String trustStorePath;
    private final String trustStoreType;
    private final String trustStorePassword;
    private final String certificatePinSha256Hex;

    SmtpTlsTrustConfiguration(
            boolean deprecatedTrustServerCertificate,
            String trustStorePath,
            String trustStoreType,
            String trustStorePassword,
            String certificatePinSha256Hex) {
        this.deprecatedTrustServerCertificate = deprecatedTrustServerCertificate;
        this.trustStorePath = trustStorePath;
        this.trustStoreType = trustStoreType;
        this.trustStorePassword = trustStorePassword;
        this.certificatePinSha256Hex = certificatePinSha256Hex;
    }

    boolean deprecatedTrustServerCertificate() {
        return deprecatedTrustServerCertificate;
    }

    String trustStorePath() {
        return trustStorePath;
    }

    String trustStoreType() {
        return trustStoreType;
    }

    String trustStorePassword() {
        return trustStorePassword;
    }

    String certificatePinSha256Hex() {
        return certificatePinSha256Hex;
    }

    boolean hasExplicitTrust() {
        return hasTrustStore() || hasCertificatePin();
    }

    boolean hasTrustStore() {
        return trustStorePath != null && !trustStorePath.isBlank();
    }

    boolean hasCertificatePin() {
        return certificatePinSha256Hex != null && !certificatePinSha256Hex.isBlank();
    }
}