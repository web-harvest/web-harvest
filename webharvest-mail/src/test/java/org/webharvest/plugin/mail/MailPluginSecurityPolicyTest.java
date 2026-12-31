/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.ScraperContext;

import java.security.cert.CertPathValidatorException;
import javax.net.ssl.SSLHandshakeException;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class MailPluginSecurityPolicyTest {

    @Test
    public void legacyUsernameIsAcceptedWithWarningOnly() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("username", "legacy-user");
        new MailPlugin().initialize(configuration);
    }

    @Test
    public void legacySslMapsToImplicitTlsWhenTransportAbsent() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("ssl", "true");
        SmtpResolvedSecuritySettings settings =
                SmtpMailSessionConfigurer.resolveAndValidate(configuration, "localhost");
        assertEquals(settings.transportMode(), SmtpTransportMode.TLS);
    }

    @Test
    public void legacyStarttlsMapsWhenTransportAbsent() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("starttls", "true");
        SmtpResolvedSecuritySettings settings =
                SmtpMailSessionConfigurer.resolveAndValidate(configuration, "localhost");
        assertEquals(settings.transportMode(), SmtpTransportMode.STARTTLS);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void contradictoryLegacySslAndStarttlsRejected() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("ssl", "true");
        configuration.setProperty("starttls", "true");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "localhost");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void plainAuthRejectedForHostnameThatRequiresDns() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-host", "my-loopback.example");
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "secret-ref");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "my-loopback.example");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void plainAuthRejectedForRemoteHost() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-host", "smtp.remote.example");
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "secret-ref");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "smtp.remote.example");
    }

    @Test
    public void plainAuthAllowedForLoopbackHost() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "secret-ref");
        SmtpResolvedSecuritySettings settings =
                SmtpMailSessionConfigurer.resolveAndValidate(configuration, "127.0.0.1");
        assertTrue(settings.smtpAuthRequested());
        assertEquals(settings.transportMode(), SmtpTransportMode.PLAIN);

        configuration.setProperty("smtp-host", "::1");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "::1");
        configuration.setProperty("smtp-host", "127.0.0.2");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "127.0.0.2");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void trustCertificateWithRemoteAuthRejected() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-host", "smtp.remote.example");
        configuration.setProperty("smtp-transport", "starttls");
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "secret-ref");
        configuration.setProperty("smtp-trust-server-certificate", "true");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "smtp.remote.example");
    }

    @Test
    public void authenticationFailureMessageOmitsSecrets() throws Exception {
        String credentialRef = "vault://mail/super-secret-ref";
        String password = "not-in-messages";
        try (LocalSmtpTestServer server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.PLAIN, "sender@example.com", "expected")) {
            ScraperContext authContext = new CredentialSupplierContext(
                    "sender@example.com", password.toCharArray());
            MailPlugin plugin = configuredPlugin(server, "plain", false, true, credentialRef);
            plugin.execute(authContext);
            fail("Expected authentication failure");
        } catch (Exception failure) {
            String combined = collectMessages(failure);
            assertFalse(combined.contains(password), "password leaked: " + combined);
            assertFalse(combined.contains(credentialRef), "credential ref leaked: " + combined);
        }
    }

    @Test
    public void tlsWithoutTrustRejectsUntrustedServerCertificate() throws Exception {
        LocalSmtpTestServer server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.IMPLICIT_TLS);
        try {
            MailPlugin plugin = configuredPlugin(server, "tls", false, false, null);
            try {
                plugin.execute(new ScraperContext());
                fail("Expected TLS verification failure");
            } catch (Exception failure) {
                assertTrue(hasCauseInChain(failure, SSLHandshakeException.class)
                        || hasCauseInChain(failure, CertPathValidatorException.class),
                        "expected TLS handshake or cert path failure: " + collectMessages(failure));
            }
        } finally {
            try {
                server.close();
            } catch (Exception ignored) {
                // Server may record client handshake failure during negative TLS tests.
            }
        }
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

    private static MailPlugin configuredPlugin(
            LocalSmtpTestServer server,
            String transport,
            boolean trust,
            boolean auth,
            String credentialRef) throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-port", Integer.toString(server.getPort()));
        configuration.setProperty("smtp-transport", transport);
        if (trust) {
            configuration.setProperty("smtp-trust-server-certificate", "true");
        }
        if (auth) {
            configuration.setProperty("smtp-auth", "true");
            configuration.setProperty("smtp-credential-ref", credentialRef);
        }
        MailPlugin plugin = new BodyCapturingMailPlugin("security policy test");
        plugin.initialize(configuration);
        return plugin;
    }

    private static DefaultPluginConfiguration baseConfig() {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        configuration.setProperty("smtp-host", "127.0.0.1");
        configuration.setProperty("smtp-port", "25");
        configuration.setProperty("from", "sender@example.com");
        configuration.setProperty("to", "recipient@example.com");
        configuration.setProperty("subject", "security");
        return configuration;
    }

    private static final class CredentialSupplierContext extends org.webharvest.runtime.ScraperContext
            implements SmtpCredentialSupplier {
        private final String username;
        private final char[] password;

        private CredentialSupplierContext(String username, char[] password) {
            this.username = username;
            this.password = password.clone();
        }

        @Override
        public SmtpCredentials resolveSmtpCredentials(
                org.webharvest.runtime.DynamicScopeContext context, String secretReference) {
            return new SmtpCredentials(username, password);
        }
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