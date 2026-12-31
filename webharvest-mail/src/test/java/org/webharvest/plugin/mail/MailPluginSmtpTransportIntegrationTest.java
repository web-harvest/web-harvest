/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/**
 * Loopback SMTP integration proving negotiated transport/auth behavior.
 */
public class MailPluginSmtpTransportIntegrationTest {

    private LocalSmtpTestServer server;
    private ScraperContext context;

    @BeforeMethod
    public void setUp() {
        context = new ScraperContext();
    }

    @AfterMethod
    public void tearDown() throws Exception {
        if (server != null) {
            try {
                server.close();
            } catch (Exception closeFailure) {
                if (closeFailure.getMessage() == null
                        || !closeFailure.getMessage().contains("Local SMTP test server failed")) {
                    throw closeFailure;
                }
            }
            server = null;
        }
    }

    @Test
    public void plainTransportDeliversToLocalServer() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN);
        executeSuccessfulSend("plain", false, false, null);
    }

    @Test
    public void plainTextFromNameDeliversToLocalServer() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN);
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-transport", "plain");
        configuration.setProperty("from-name", "Notifier");
        configuration.setProperty("smtp-port", Integer.toString(server.getPort()));
        MailPlugin plugin = new BodyCapturingMailPlugin("named sender body");
        plugin.initialize(configuration);
        plugin.execute(context);
    }

    @Test
    public void starttlsRequiredNegotiatesWithLocalServer() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.STARTTLS);
        executeSuccessfulSend("starttls", true, false, null);
    }

    @Test
    public void starttlsRequiredFailsWhenServerOffersNoUpgrade() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN);
        MailPlugin plugin = configuredPlugin("starttls", false, false, null);
        try {
            plugin.execute(context);
            fail("Expected STARTTLS-required send to fail against a plain server");
        } catch (Exception failure) {
            assertTrue(failure.getMessage().contains("Failed to send email")
                    || failure.getMessage().contains("STARTTLS")
                    || failure.getMessage().contains("Mail operation failed"));
        }
    }

    @Test
    public void implicitTlsDeliversWhenServerSupportsSmtps() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.IMPLICIT_TLS);
        executeSuccessfulSend("tls", true, false, null);
    }

    @Test
    public void htmlMessageWithFromNameDeliversOverPlainTransport() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN);
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-transport", "plain");
        configuration.setProperty("type", "html");
        configuration.setProperty("from-name", "Web-Harvest Demo");
        configuration.setProperty("smtp-port", Integer.toString(server.getPort()));
        MailPlugin plugin = new BodyCapturingMailPlugin("<p>html integration</p>");
        plugin.initialize(configuration);
        plugin.execute(context);
    }

    @Test
    public void authWithoutCredentialSupplierDoesNotExposeReference() throws Exception {
        server = new LocalSmtpTestServer(LocalSmtpTestServer.Mode.PLAIN, "sender@example.com", "secret");
        String credentialRef = "vault://mail/hidden-ref";
        MailPlugin plugin = configuredPlugin("plain", false, true, credentialRef);
        try {
            plugin.execute(context);
            fail("Expected missing credential supplier failure");
        } catch (Exception failure) {
            String messages = collectMessages(failure);
            assertFalse(messages.contains(credentialRef));
            assertTrue(messages.contains("SmtpCredentialSupplier") || messages.contains("secret capability"));
        }
    }

    @Test
    public void authenticatedSendUsesHostCredentialSupplier() throws Exception {
        server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.PLAIN, "sender@example.com", "smtp-test-secret");
        ScraperContext authContext = new CredentialSupplierContext(
                "sender@example.com", "smtp-test-secret".toCharArray());
        MailPlugin plugin = configuredPlugin("plain", false, true, "test-secret-ref");
        plugin.execute(authContext);
    }

    @Test
    public void loopbackStarttlsAllowsTrustCertificateWithAuthentication() throws Exception {
        server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.STARTTLS, "sender@example.com", "smtp-test-secret");
        ScraperContext authContext = new CredentialSupplierContext(
                "sender@example.com", "smtp-test-secret".toCharArray());
        MailPlugin plugin = configuredPlugin("starttls", true, true, "test-secret-ref");
        plugin.execute(authContext);
    }

    @Test
    public void authenticationFailsWithWrongPassword() throws Exception {
        server = new LocalSmtpTestServer(
                LocalSmtpTestServer.Mode.PLAIN, "sender@example.com", "expected-secret");
        ScraperContext authContext = new CredentialSupplierContext(
                "sender@example.com", "wrong-secret".toCharArray());
        MailPlugin plugin = configuredPlugin("plain", false, true, "test-secret-ref");
        try {
            plugin.execute(authContext);
            fail("Expected SMTP authentication failure");
        } catch (Exception failure) {
            String messages = collectMessages(failure);
            assertTrue(messages.contains("Failed to send email")
                    || messages.toLowerCase().contains("authentication")
                    || messages.contains("535"));
            assertFalse(messages.contains("wrong-secret"));
            assertFalse(messages.contains("test-secret-ref"));
        }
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

    @Test(expectedExceptions = PluginValidationException.class)
    public void remotePlainAuthRejectedAtValidation() throws Exception {
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-host", "smtp.remote.example");
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "test-ref");
        new MailPlugin().initialize(configuration);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void legacyPasswordAttributeIsRejectedAtValidation() throws Exception {
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("password", "secret");
        new MailPlugin().initialize(configuration);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void authWithoutCredentialReferenceIsRejected() throws Exception {
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-auth", "true");
        new MailPlugin().initialize(configuration);
    }

    private void executeSuccessfulSend(
            String transport, boolean trustServerCertificate, boolean auth, String credentialRef)
            throws Exception {
        MailPlugin plugin = configuredPlugin(transport, trustServerCertificate, auth, credentialRef);
        Variable result = plugin.execute(context);
        assertNotNull(result);
        assertTrue(result.toString(context.getCharset()).contains("Email sent successfully"));
    }

    private MailPlugin configuredPlugin(
            String transport, boolean trustServerCertificate, boolean auth, String credentialRef)
            throws Exception {
        DefaultPluginConfiguration configuration = baseConfiguration();
        configuration.setProperty("smtp-transport", transport);
        configuration.setProperty("smtp-port", Integer.toString(server.getPort()));
        if (trustServerCertificate) {
            configuration.setProperty("smtp-trust-server-certificate", "true");
        }
        if (auth) {
            configuration.setProperty("smtp-auth", "true");
            configuration.setProperty("smtp-credential-ref", credentialRef);
        }
        MailPlugin plugin = new BodyCapturingMailPlugin("transport integration body");
        plugin.initialize(configuration);
        return plugin;
    }

    private static DefaultPluginConfiguration baseConfiguration() {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        configuration.setProperty("smtp-host", "127.0.0.1");
        configuration.setProperty("smtp-port", "25");
        configuration.setProperty("from", "sender@example.com");
        configuration.setProperty("to", "recipient@example.com");
        configuration.setProperty("subject", "transport integration");
        return configuration;
    }

    private static final class CredentialSupplierContext extends ScraperContext implements SmtpCredentialSupplier {
        private final String username;
        private final char[] password;

        private CredentialSupplierContext(String username, char[] password) {
            this.username = username;
            this.password = password.clone();
        }

        @Override
        public SmtpCredentials resolveSmtpCredentials(DynamicScopeContext context, String secretReference) {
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