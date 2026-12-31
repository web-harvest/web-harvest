/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.util.Locale;
import java.util.Properties;

import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;

/**
 * Applies validated SMTP transport and authentication settings to a Commons Email instance.
 */
final class SmtpMailSessionConfigurer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SmtpMailSessionConfigurer.class);

    static final String SMTP_TRANSPORT_ATT_NAME = "smtp-transport";
    static final String SMTP_AUTH_ATT_NAME = "smtp-auth";
    static final String SMTP_CREDENTIAL_REF_ATT_NAME = "smtp-credential-ref";
    static final String SMTP_TRUST_SERVER_CERT_ATT_NAME = "smtp-trust-server-certificate";

    private static final String[] LEGACY_TRANSITION_ATTRIBUTES = {
            "username", "user", "ssl", "starttls", "tls"
    };

    private SmtpMailSessionConfigurer() {
    }

    static SmtpResolvedSecuritySettings resolveAndValidate(
            PluginConfiguration configuration, String smtpHost) throws PluginValidationException {
        rejectLegacyPassword(configuration);
        warnAndApplyLegacyMigration(configuration);
        SmtpTransportMode transportMode = resolveTransportMode(configuration);
        boolean smtpAuthRequested = validateAuthRequested(configuration);
        validateAuthReference(configuration, smtpAuthRequested);
        SmtpTlsTrustConfiguration tlsTrustConfiguration =
                SmtpTlsTrustSupport.resolveTrustConfiguration(configuration);
        validateTransportAuthPolicy(transportMode, smtpAuthRequested, smtpHost);
        validateTrustAuthPolicy(tlsTrustConfiguration, smtpAuthRequested, smtpHost);
        SmtpTlsTrustSupport.validateTrustRequiresEncryptedTransport(transportMode, tlsTrustConfiguration);
        if (tlsTrustConfiguration.deprecatedTrustServerCertificate()) {
            LOGGER.warn(
                    "Deprecated smtp-trust-server-certificate=true for host '{}': server authentication is disabled "
                            + "for this release only; use smtp-trust-store-path or smtp-certificate-pin-sha256 instead. "
                            + "This attribute will be rejected in the next major release.",
                    smtpHost);
        }
        return new SmtpResolvedSecuritySettings(
                transportMode,
                smtpAuthRequested,
                tlsTrustConfiguration,
                configuration.getProperty(SMTP_CREDENTIAL_REF_ATT_NAME));
    }

    static void rejectLegacyPassword(PluginConfiguration configuration) throws PluginValidationException {
        String password = configuration.getProperty("password");
        if (password != null && !password.trim().isEmpty()) {
            throw new PluginValidationException(
                    "Attribute 'password' is not supported. Remove the plaintext password and configure "
                            + "smtp-auth with smtp-credential-ref resolved by a host secret capability.");
        }
    }

    private static void warnAndApplyLegacyMigration(PluginConfiguration configuration)
            throws PluginValidationException {
        for (String legacy : LEGACY_TRANSITION_ATTRIBUTES) {
            String value = configuration.getProperty(legacy);
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            switch (legacy) {
                case "username", "user" -> {
                    if (configuration.getProperty(SMTP_CREDENTIAL_REF_ATT_NAME) == null
                            || configuration.getProperty(SMTP_CREDENTIAL_REF_ATT_NAME).trim().isEmpty()) {
                        LOGGER.warn(
                                "Deprecated mail attribute '{}' is ignored. Configure smtp-auth=true with "
                                        + "smtp-credential-ref instead of embedding credentials in XML.",
                                legacy);
                    }
                }
                case "ssl", "starttls", "tls" -> {
                    if (isExplicitTransportConfigured(configuration)) {
                        LOGGER.warn(
                                "Deprecated mail attribute '{}' is ignored when smtp-transport is set; "
                                        + "use smtp-transport (plain, starttls, tls) explicitly.",
                                legacy);
                    } else {
                        LOGGER.warn(
                                "Deprecated mail attribute '{}' is interpreted for this release only; "
                                        + "set smtp-transport explicitly before the next major release.",
                                legacy);
                    }
                }
                default -> {
                    // handled above
                }
            }
        }
    }

    private static boolean isExplicitTransportConfigured(PluginConfiguration configuration) {
        String explicit = configuration.getProperty(SMTP_TRANSPORT_ATT_NAME);
        return explicit != null && !explicit.trim().isEmpty();
    }

    static SmtpTransportMode resolveTransportMode(PluginConfiguration configuration)
            throws PluginValidationException {
        String explicit = configuration.getProperty(SMTP_TRANSPORT_ATT_NAME);
        boolean legacySsl = parseLegacyBoolean(configuration, "ssl");
        boolean legacyStartTls = parseLegacyBoolean(configuration, "starttls");
        boolean legacyTls = parseLegacyBoolean(configuration, "tls");

        int legacySecureFlags = (legacySsl ? 1 : 0) + (legacyStartTls ? 1 : 0) + (legacyTls ? 1 : 0);
        if (legacySsl && legacyStartTls) {
            throw new PluginValidationException(
                    "Contradictory legacy mail attributes ssl=true and starttls=true; "
                            + "use smtp-transport=starttls or smtp-transport=tls.");
        }
        if (legacySsl && legacyTls) {
            throw new PluginValidationException(
                    "Contradictory legacy mail attributes ssl=true and tls=true; use smtp-transport=tls.");
        }
        if (legacyStartTls && legacyTls) {
            throw new PluginValidationException(
                    "Contradictory legacy mail attributes starttls=true and tls=true; "
                            + "choose smtp-transport=starttls or smtp-transport=tls.");
        }

        SmtpTransportMode fromLegacy = null;
        if (legacySsl || legacyTls) {
            fromLegacy = SmtpTransportMode.TLS;
        } else if (legacyStartTls) {
            fromLegacy = SmtpTransportMode.STARTTLS;
        }

        if (explicit != null && !explicit.trim().isEmpty()) {
            SmtpTransportMode explicitMode = SmtpTransportMode.fromConfiguration(explicit);
            if (fromLegacy != null && fromLegacy != explicitMode) {
                throw new PluginValidationException(
                        "smtp-transport=" + explicitMode.configToken()
                                + " contradicts legacy transport attribute(s); remove legacy ssl/starttls/tls "
                                + "or align them with smtp-transport.");
            }
            return explicitMode;
        }
        if (fromLegacy != null) {
            return fromLegacy;
        }
        return SmtpTransportMode.PLAIN;
    }

    private static boolean parseLegacyBoolean(PluginConfiguration configuration, String attribute) {
        String raw = configuration.getProperty(attribute);
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return "true".equals(normalized) || "yes".equals(normalized) || "1".equals(normalized);
    }

    static boolean validateAuthRequested(PluginConfiguration configuration) throws PluginValidationException {
        String raw = configuration.getProperty(SMTP_AUTH_ATT_NAME);
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "yes".equals(normalized) || "1".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized) || "no".equals(normalized) || "0".equals(normalized)) {
            return false;
        }
        throw new PluginValidationException(
                "smtp-auth must be true or false when present (got '" + raw + "').");
    }

    static void validateAuthReference(PluginConfiguration configuration, boolean authRequested)
            throws PluginValidationException {
        String credentialRef = configuration.getProperty(SMTP_CREDENTIAL_REF_ATT_NAME);
        if (authRequested) {
            if (credentialRef == null || credentialRef.trim().isEmpty()) {
                throw new PluginValidationException(
                        "smtp-auth=true requires smtp-credential-ref (opaque secret reference; "
                                + "never a plaintext password attribute).");
            }
        } else if (credentialRef != null && !credentialRef.trim().isEmpty()) {
            throw new PluginValidationException(
                    "smtp-credential-ref is only allowed when smtp-auth=true.");
        }
    }

    static boolean validateTrustServerCertificate(PluginConfiguration configuration)
            throws PluginValidationException {
        String raw = configuration.getProperty(SMTP_TRUST_SERVER_CERT_ATT_NAME);
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "yes".equals(normalized) || "1".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized) || "no".equals(normalized) || "0".equals(normalized)) {
            return false;
        }
        throw new PluginValidationException(
                "smtp-trust-server-certificate must be true or false when present (got '" + raw + "').");
    }

    static void validateTransportAuthPolicy(
            SmtpTransportMode transportMode, boolean authRequested, String smtpHost)
            throws PluginValidationException {
        if (authRequested && transportMode == SmtpTransportMode.PLAIN && !SmtpHostNames.isLoopbackHost(smtpHost)) {
            throw new PluginValidationException(
                    "smtp-auth=true with smtp-transport=plain is permitted only for loopback SMTP hosts; "
                            + "use smtp-transport=starttls or smtp-transport=tls for remote servers.");
        }
    }

    static void validateTrustAuthPolicy(
            SmtpTlsTrustConfiguration tlsTrustConfiguration, boolean authRequested, String smtpHost)
            throws PluginValidationException {
        if (tlsTrustConfiguration.deprecatedTrustServerCertificate()
                && authRequested
                && !SmtpHostNames.isLoopbackHost(smtpHost)) {
            throw new PluginValidationException(
                    "smtp-trust-server-certificate cannot be combined with smtp-auth for non-loopback hosts.");
        }
    }

    static void applyTransport(
            Email email,
            SmtpTransportMode mode,
            String smtpHost,
            int smtpPort,
            SmtpTlsTrustConfiguration tlsTrustConfiguration,
            TrackingSmtpSocketFactory socketFactory) throws EmailException {
        boolean trustServerCertificate = tlsTrustConfiguration.deprecatedTrustServerCertificate();
        javax.mail.Session mailSession = email.getMailSession();
        Properties properties = mailSession.getProperties();

        properties.put("mail.smtp.socketFactory", socketFactory);
        properties.setProperty("mail.smtp.socketFactory.fallback", "false");
        properties.setProperty("mail.smtp.socketFactory.port", Integer.toString(smtpPort));
        if (tlsTrustConfiguration.hasExplicitTrust()) {
            properties.put("mail.smtp.ssl.socketFactory", socketFactory.sslSocketFactory());
            properties.put("mail.smtps.ssl.socketFactory", socketFactory.sslSocketFactory());
        }

        switch (mode) {
            case PLAIN -> {
                properties.setProperty("mail.smtp.starttls.enable", "false");
                properties.setProperty("mail.smtp.starttls.required", "false");
                properties.setProperty("mail.smtp.ssl.enable", "false");
            }
            case STARTTLS -> {
                properties.setProperty("mail.smtp.starttls.enable", "true");
                properties.setProperty("mail.smtp.starttls.required", "true");
                properties.setProperty("mail.smtp.ssl.enable", "false");
            }
            case TLS -> {
                properties.setProperty("mail.smtp.ssl.enable", "true");
                properties.setProperty("mail.smtp.starttls.enable", "false");
                properties.setProperty("mail.smtp.starttls.required", "false");
                socketFactory.enableImplicitTls();
            }
            default -> throw new IllegalStateException("Unhandled transport mode: " + mode);
        }

        boolean encryptedTransport = mode == SmtpTransportMode.STARTTLS || mode == SmtpTransportMode.TLS;
        boolean verifyServerHostname = encryptedTransport && !trustServerCertificate;
        socketFactory.setVerifyServerHostname(verifyServerHostname);
        if (encryptedTransport && tlsTrustConfiguration.hasExplicitTrust()) {
            properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
            properties.setProperty("mail.smtps.ssl.checkserveridentity", "true");
        }
        if (encryptedTransport) {
            if (trustServerCertificate) {
                String trustHost = smtpHost == null ? "" : smtpHost.trim();
                if (!trustHost.isEmpty()) {
                    properties.setProperty("mail.smtp.ssl.trust", trustHost);
                    properties.setProperty("mail.smtps.ssl.trust", trustHost);
                }
                properties.setProperty("mail.smtp.ssl.checkserveridentity", "false");
                properties.setProperty("mail.smtps.ssl.checkserveridentity", "false");
            } else {
                properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
                properties.setProperty("mail.smtps.ssl.checkserveridentity", "true");
            }
        }
    }

    static SmtpCredentials resolveCredentials(
            DynamicScopeContext context,
            String secretReference) throws SmtpCredentialResolutionException {
        if (secretReference == null || secretReference.trim().isEmpty()) {
            throw new SmtpCredentialResolutionException("SMTP credential reference is missing");
        }
        if (context instanceof SmtpCredentialSupplier supplier) {
            return supplier.resolveSmtpCredentials(context, secretReference.trim());
        }
        throw new SmtpCredentialResolutionException(
                "SMTP authentication requires a host secret capability (see issue #424); "
                        + "the active execution context does not implement SmtpCredentialSupplier.");
    }
}