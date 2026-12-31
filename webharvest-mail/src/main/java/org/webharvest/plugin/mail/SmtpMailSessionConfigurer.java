/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.util.Properties;

import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailException;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;

/**
 * Applies validated SMTP transport and authentication settings to a Commons Email instance.
 */
final class SmtpMailSessionConfigurer {

    static final String SMTP_TRANSPORT_ATT_NAME = "smtp-transport";
    static final String SMTP_AUTH_ATT_NAME = "smtp-auth";
    static final String SMTP_CREDENTIAL_REF_ATT_NAME = "smtp-credential-ref";
    static final String SMTP_TRUST_SERVER_CERT_ATT_NAME = "smtp-trust-server-certificate";

    private static final String[] LEGACY_UNSUPPORTED_ATTRIBUTES = {
            "username", "user", "password", "ssl", "starttls", "tls"
    };

    private SmtpMailSessionConfigurer() {
    }

    static void rejectLegacyUnsupportedAttributes(PluginConfiguration configuration)
            throws PluginValidationException {
        for (String legacy : LEGACY_UNSUPPORTED_ATTRIBUTES) {
            String value = configuration.getProperty(legacy);
            if (value != null && !value.trim().isEmpty()) {
                throw new PluginValidationException(
                        "Attribute '" + legacy + "' is not supported. Configure smtp-transport "
                                + "(plain, starttls, tls) and, for authenticated SMTP, smtp-auth "
                                + "with smtp-credential-ref resolved by a host secret capability.");
            }
        }
    }

    static SmtpTransportMode validateTransportMode(PluginConfiguration configuration)
            throws PluginValidationException {
        return SmtpTransportMode.fromConfiguration(configuration.getProperty(SMTP_TRANSPORT_ATT_NAME));
    }

    static boolean validateAuthRequested(PluginConfiguration configuration) throws PluginValidationException {
        String raw = configuration.getProperty(SMTP_AUTH_ATT_NAME);
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        String normalized = raw.trim().toLowerCase();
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
        String normalized = raw.trim().toLowerCase();
        if ("true".equals(normalized) || "yes".equals(normalized) || "1".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized) || "no".equals(normalized) || "0".equals(normalized)) {
            return false;
        }
        throw new PluginValidationException(
                "smtp-trust-server-certificate must be true or false when present (got '" + raw + "').");
    }

    static void applyTransport(
            Email email,
            SmtpTransportMode mode,
            String smtpHost,
            int smtpPort,
            boolean trustServerCertificate,
            TrackingSmtpSocketFactory socketFactory) throws EmailException {
        javax.mail.Session mailSession = email.getMailSession();
        Properties properties = mailSession.getProperties();

        properties.put("mail.smtp.socketFactory", socketFactory);
        properties.setProperty("mail.smtp.socketFactory.fallback", "false");
        properties.setProperty("mail.smtp.socketFactory.port", Integer.toString(smtpPort));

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

        if (trustServerCertificate && (mode == SmtpTransportMode.STARTTLS || mode == SmtpTransportMode.TLS)) {
            String trustHost = smtpHost == null ? "" : smtpHost.trim();
            if (!trustHost.isEmpty()) {
                properties.setProperty("mail.smtp.ssl.trust", trustHost);
                properties.setProperty("mail.smtp.ssl.checkserveridentity", "false");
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