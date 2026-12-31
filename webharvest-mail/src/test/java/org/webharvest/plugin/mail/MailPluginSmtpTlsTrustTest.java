/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.io.IOException;
import java.net.URL;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateExpiredException;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/**
 * Integration tests for explicit SMTP TLS trust configuration (issue #823).
 */
public class MailPluginSmtpTlsTrustTest {

    private static final String LOCALHOST_KEYSTORE = resourcePath("tls/localhost-smtp.p12");
    private static final String VALID_PIN =
            "cd9a4555fd39c12fa8345cb4e683be2031a2260ffaa23489e5fac6975c2c7dfb";

    @Test
    public void trustStoreAllowsTlsWithHostnameVerification() throws Exception {
        try (LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/localhost-smtp.p12", null, null)) {
            MailPlugin plugin = configuredPlugin(server, trustStoreOnly(LOCALHOST_KEYSTORE));
            Variable result = plugin.execute(new ScraperContext());
            assertNotNull(result);
            assertTrue(result.toString().contains("Email sent successfully"));
        }
    }

    @Test
    public void trustStoreRejectsHostnameMismatchWhenPeerIsIpLiteral() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/localhost-smtp.p12", null, null);
        try {
            MailPlugin plugin = configuredPlugin(server, trustStoreOnly(LOCALHOST_KEYSTORE), "127.0.0.1");
            try {
                plugin.execute(new ScraperContext());
                fail("Expected hostname verification failure for trust-store TLS mode");
            } catch (Exception failure) {
                assertTrue(hostnameVerificationFailure(failure),
                        "expected hostname verification failure: " + collectMessages(failure));
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // expected for failed handshakes
            }
        }
    }

    @Test
    public void certificatePinRejectsHostnameMismatchWhenPeerIsIpLiteral() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/localhost-smtp.p12", null, null);
        try {
            MailPlugin plugin = configuredPlugin(server, pinOnly(VALID_PIN), "127.0.0.1");
            try {
                plugin.execute(new ScraperContext());
                fail("Expected hostname verification failure for certificate-pin TLS mode");
            } catch (Exception failure) {
                assertTrue(hostnameVerificationFailure(failure),
                        "expected hostname verification failure: " + collectMessages(failure));
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // expected for failed handshakes
            }
        }
    }

    private static boolean hostnameVerificationFailure(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof SSLPeerUnverifiedException || current instanceof SSLHandshakeException) {
                return true;
            }
            if (current instanceof IOException io
                    && io.getMessage() != null
                    && io.getMessage().startsWith("Can't verify identity of server:")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    @Test
    public void certificatePinAllowsTlsWithHostnameVerification() throws Exception {
        try (LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/localhost-smtp.p12", null, null)) {
            MailPlugin plugin = configuredPlugin(server, pinOnly(VALID_PIN));
            Variable result = plugin.execute(new ScraperContext());
            assertNotNull(result);
            assertTrue(result.toString().contains("Email sent successfully"));
        }
    }

    @Test
    public void wrongPinIsRejected() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/localhost-smtp.p12", null, null);
        try {
            MailPlugin plugin = configuredPlugin(server, pinOnly(
                    "0000000000000000000000000000000000000000000000000000000000000000"));
            try {
                plugin.execute(new ScraperContext());
                fail("Expected wrong certificate pin to fail TLS handshake");
            } catch (Exception failure) {
                assertTrue(hasCauseInChain(failure, SSLHandshakeException.class)
                        || hasCauseInChain(failure, CertPathValidatorException.class),
                        "expected SSLHandshakeException or CertPathValidatorException: " + collectMessages(failure));
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // negative TLS tests may abort the server session abruptly
            }
        }
    }

    @Test
    public void untrustedCaIsRejectedWithoutExplicitTrust() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/localhost-smtp.p12", null, null);
        try {
            MailPlugin plugin = configuredPlugin(server, new SmtpTlsTrustConfiguration(false, null, null, null, null));
            try {
                plugin.execute(new ScraperContext());
                fail("Expected untrusted CA failure");
            } catch (Exception failure) {
                assertTrue(hasCauseInChain(failure, SSLHandshakeException.class)
                        || hasCauseInChain(failure, CertPathValidatorException.class),
                        "expected SSL handshake or cert path failure: " + collectMessages(failure));
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // expected for failed handshakes
            }
        }
    }

    @Test
    public void expiredLeafCertificateIsRejectedWhenPinMatches() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.IMPLICIT_TLS, "tls/expired-trust.p12", null, null);
        try {
            MailPlugin plugin = configuredPlugin(server, pinOnly(
                    "8b68e500c0a2ae167b9f1f9266ce84fc949bf00ccb12919ba6c0953450a6585d"));
            try {
                plugin.execute(new ScraperContext());
                fail("Expected expired leaf certificate rejection during TLS handshake");
            } catch (Exception failure) {
                assertTrue(
                        hasCauseInChain(failure, CertificateExpiredException.class),
                        "expected CertificateExpiredException for expired leaf with matching pin: "
                                + collectMessages(failure));
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // expected for failed handshakes
            }
        }
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsDeprecatedTrustFlagCombinedWithTrustStore() throws Exception {
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-trust-server-certificate", "true");
        configuration.setProperty("smtp-trust-store-path", LOCALHOST_KEYSTORE);
        configuration.setProperty("smtp-trust-store-type", "PKCS12");
        new MailPlugin().initialize(configuration);
    }

    private static SmtpTlsTrustConfiguration trustStoreOnly(String path) {
        return new SmtpTlsTrustConfiguration(false, path, "PKCS12", "changeit", null);
    }

    private static SmtpTlsTrustConfiguration pinOnly(String pin) {
        return new SmtpTlsTrustConfiguration(false, null, null, null, pin);
    }

    private static MailPlugin configuredPlugin(LocalSmtpTestServer server, SmtpTlsTrustConfiguration trustConfiguration)
            throws Exception {
        return configuredPlugin(server, trustConfiguration, "localhost");
    }

    private static MailPlugin configuredPlugin(
            LocalSmtpTestServer server, SmtpTlsTrustConfiguration trustConfiguration, String smtpHost)
            throws Exception {
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-port", Integer.toString(server.getPort()));
        configuration.setProperty("smtp-transport", "tls");
        configuration.setProperty("smtp-host", smtpHost);
        if (trustConfiguration.hasTrustStore()) {
            configuration.setProperty(
                    SmtpTlsTrustConfiguration.TRUST_STORE_PATH_ATT_NAME, trustConfiguration.trustStorePath());
            configuration.setProperty(
                    SmtpTlsTrustConfiguration.TRUST_STORE_TYPE_ATT_NAME, trustConfiguration.trustStoreType());
            if (trustConfiguration.trustStorePassword() != null) {
                configuration.setProperty(
                        SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME,
                        trustConfiguration.trustStorePassword());
            }
        }
        if (trustConfiguration.hasCertificatePin()) {
            configuration.setProperty(
                    SmtpTlsTrustConfiguration.CERTIFICATE_PIN_SHA256_ATT_NAME,
                    trustConfiguration.certificatePinSha256Hex());
        }
        MailPlugin plugin = new BodyCapturingMailPlugin("tls trust body");
        plugin.initialize(configuration);
        return plugin;
    }

    private static DefaultPluginConfiguration baseConfiguration() {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        configuration.setProperty("smtp-host", "localhost");
        configuration.setProperty("smtp-port", "465");
        configuration.setProperty("from", "sender@example.com");
        configuration.setProperty("to", "recipient@example.com");
        configuration.setProperty("subject", "tls trust");
        return configuration;
    }

    private static String resourcePath(String classpathResource) {
        URL url = MailPluginSmtpTlsTrustTest.class.getClassLoader().getResource(classpathResource);
        if (url == null) {
            throw new IllegalStateException("Missing test resource " + classpathResource);
        }
        return url.getPath();
    }

    private static boolean hasCauseInChain(Throwable failure, Class<? extends Throwable> type) {
        Throwable current = failure;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String collectMessages(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        Throwable current = failure;
        while (current != null) {
            if (current.getMessage() != null) {
                messages.append(current.getMessage()).append(' ');
            }
            current = current.getCause();
        }
        return messages.toString();
    }

    private static final class BodyCapturingMailPlugin extends MailPlugin {
        private final String body;

        private BodyCapturingMailPlugin(String body) {
            this.body = body;
        }

        @Override
        protected Variable executeBody(org.webharvest.runtime.DynamicScopeContext context) {
            return new NodeVariable(body);
        }
    }
}