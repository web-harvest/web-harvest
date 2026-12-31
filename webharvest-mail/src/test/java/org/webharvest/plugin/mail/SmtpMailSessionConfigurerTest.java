/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.apache.commons.mail.SimpleEmail;
import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.ScraperContext;

import java.util.Properties;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class SmtpMailSessionConfigurerTest {

    @Test
    public void parsesTransportModes() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "starttls");
        assertEquals(SmtpMailSessionConfigurer.resolveTransportMode(configuration), SmtpTransportMode.STARTTLS);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsUnknownTransportMode() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "ssl");
        SmtpMailSessionConfigurer.resolveTransportMode(configuration);
    }

    @Test
    public void enablesHostnameVerificationWhenTrustIsDisabled() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.STARTTLS, "localhost", 587, deprecatedTrust(false), factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.ssl.checkserveridentity"), "true");
        assertEquals(properties.getProperty("mail.smtps.ssl.checkserveridentity"), "true");
    }

    @Test
    public void configuresStarttlsAsRequired() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.STARTTLS, "localhost", 587, deprecatedTrust(true), factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.starttls.enable"), "true");
        assertEquals(properties.getProperty("mail.smtp.starttls.required"), "true");
        assertEquals(properties.getProperty("mail.smtp.ssl.checkserveridentity"), "false");
    }

    @Test
    public void rejectsLegacyPasswordAttributes() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("password", "secret");
        try {
            SmtpMailSessionConfigurer.rejectLegacyPassword(configuration);
        } catch (PluginValidationException validationException) {
            assertTrue(validationException.getMessage().contains("password"));
            return;
        }
        throw new AssertionError("Expected legacy password rejection");
    }

    @Test
    public void validatesAuthReferencePairing() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "test-ref");
        SmtpMailSessionConfigurer.validateAuthReference(configuration, true);
        assertTrue(SmtpMailSessionConfigurer.validateAuthRequested(configuration));
    }

    @Test
    public void defaultsTrustFlagToFalse() throws Exception {
        assertFalse(SmtpMailSessionConfigurer.validateTrustServerCertificate(baseConfig()));
    }

    @Test
    public void resolveAndValidateReturnsAggregateSettings() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "tls");
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "test-ref");
        SmtpResolvedSecuritySettings settings =
                SmtpMailSessionConfigurer.resolveAndValidate(configuration, "127.0.0.1");
        assertEquals(settings.transportMode(), SmtpTransportMode.TLS);
        assertTrue(settings.smtpAuthRequested());
        assertEquals(settings.smtpCredentialRef(), "test-ref");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsCredentialReferenceWithoutAuth() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-credential-ref", "orphan-ref");
        SmtpMailSessionConfigurer.validateAuthReference(configuration, false);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsInvalidSmtpAuthValue() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-auth", "maybe");
        SmtpMailSessionConfigurer.validateAuthRequested(configuration);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsInvalidTrustFlagValue() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-trust-server-certificate", "sometimes");
        SmtpMailSessionConfigurer.validateTrustServerCertificate(configuration);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void legacyStarttlsContradictsExplicitPlainTransport() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "plain");
        configuration.setProperty("starttls", "true");
        SmtpMailSessionConfigurer.resolveTransportMode(configuration);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void legacyTransportContradictsExplicitSmtpTransport() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "plain");
        configuration.setProperty("ssl", "true");
        SmtpMailSessionConfigurer.resolveTransportMode(configuration);
    }

    @Test
    public void appliesPlainTransportProperties() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.PLAIN, "localhost", 25, deprecatedTrust(false), factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.starttls.enable"), "false");
        assertEquals(properties.getProperty("mail.smtp.ssl.enable"), "false");
    }

    @Test
    public void resolvesCredentialsThroughSupplier() throws Exception {
        StubCredentialSupplier context = new StubCredentialSupplier();
        assertNotNull(SmtpMailSessionConfigurer.resolveCredentials(context, "ref"));
    }

    @Test(expectedExceptions = SmtpCredentialResolutionException.class)
    public void rejectsMissingSupplier() throws Exception {
        SmtpMailSessionConfigurer.resolveCredentials(new ScraperContext(), "ref");
    }

    @Test(expectedExceptions = SmtpCredentialResolutionException.class)
    public void rejectsBlankCredentialReference() throws Exception {
        SmtpMailSessionConfigurer.resolveCredentials(new StubCredentialSupplier(), "  ");
    }

    @Test
    public void parsesAuthAndTrustBooleanAliases() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-auth", "no");
        assertFalse(SmtpMailSessionConfigurer.validateAuthRequested(configuration));
        configuration.setProperty("smtp-auth", "1");
        assertTrue(SmtpMailSessionConfigurer.validateAuthRequested(configuration));
        configuration.setProperty("smtp-auth", "0");
        assertFalse(SmtpMailSessionConfigurer.validateAuthRequested(configuration));

        configuration = baseConfig();
        configuration.setProperty("smtp-trust-server-certificate", "0");
        assertFalse(SmtpMailSessionConfigurer.validateTrustServerCertificate(configuration));
        configuration.setProperty("smtp-trust-server-certificate", "yes");
        assertTrue(SmtpMailSessionConfigurer.validateTrustServerCertificate(configuration));
    }

    @Test
    public void trustCertificateFlagSkipsBlankHostTrustList() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.STARTTLS, "  ", 587, deprecatedTrust(true), factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.ssl.checkserveridentity"), "false");
        assertFalse(properties.containsKey("mail.smtp.ssl.trust"));
    }

    @Test
    public void loopbackTrustWithAuthIsAllowed() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "test-ref");
        configuration.setProperty("smtp-trust-server-certificate", "true");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "localhost");
    }

    @Test
    public void legacyTlsAttributeMapsToImplicitTls() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("tls", "yes");
        assertEquals(SmtpMailSessionConfigurer.resolveTransportMode(configuration), SmtpTransportMode.TLS);
    }

    @Test
    public void legacyUserAttributeDoesNotBreakValidation() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("user", "legacy-user");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "localhost");
    }

    @Test
    public void legacyStarttlsAlignsWithExplicitStarttlsTransport() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "starttls");
        configuration.setProperty("starttls", "true");
        assertEquals(SmtpMailSessionConfigurer.resolveTransportMode(configuration), SmtpTransportMode.STARTTLS);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsAuthWithoutCredentialReference() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        SmtpMailSessionConfigurer.validateAuthReference(configuration, true);
    }

    @Test
    public void configuresTlsTrustHostWhenTrustEnabled() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.TLS, "localhost", 465, deprecatedTrust(true), factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.ssl.trust"), "localhost");
        assertEquals(properties.getProperty("mail.smtps.ssl.trust"), "localhost");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void contradictoryLegacyStarttlsAndTlsRejected() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("starttls", "true");
        configuration.setProperty("tls", "true");
        SmtpMailSessionConfigurer.resolveTransportMode(configuration);
    }

    @Test
    public void legacySslAlignsWithExplicitTlsTransport() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "tls");
        configuration.setProperty("ssl", "true");
        assertEquals(SmtpMailSessionConfigurer.resolveTransportMode(configuration), SmtpTransportMode.TLS);
    }

    @Test
    public void deprecatedLegacyAttributesWarnDuringResolveAndValidate() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "tls");
        configuration.setProperty("ssl", "true");
        configuration.setProperty("user", "legacy-user");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "localhost");
    }

    @Test
    public void applyImplicitTlsWithHostnameVerificationEnabled() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.TLS, "localhost", 465, deprecatedTrust(false), factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.ssl.checkserveridentity"), "true");
    }

    @Test
    public void legacyFalseFlagsDoNotChangeDefaultPlainTransport() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("ssl", "false");
        configuration.setProperty("starttls", "no");
        assertEquals(SmtpMailSessionConfigurer.resolveTransportMode(configuration), SmtpTransportMode.PLAIN);
    }

    @Test
    public void usernameWithCredentialReferenceSkipsLegacyIgnoreWarningPath() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("username", "legacy-user");
        configuration.setProperty("smtp-auth", "true");
        configuration.setProperty("smtp-credential-ref", "test-ref");
        SmtpMailSessionConfigurer.resolveAndValidate(configuration, "127.0.0.1");
    }

    private static final class StubCredentialSupplier extends ScraperContext implements SmtpCredentialSupplier {
        @Override
        public SmtpCredentials resolveSmtpCredentials(
                org.webharvest.runtime.DynamicScopeContext ignored, String secretReference) {
            return new SmtpCredentials("user", "pass".toCharArray());
        }
    }

    @Test
    public void explicitTrustConfigKeepsHostnameChecksAndInstallsSslSocketFactory() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        javax.net.ssl.SSLSocketFactory sslSocketFactory =
                (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault();
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory(null, sslSocketFactory);
        SmtpTlsTrustConfiguration trustConfiguration = new SmtpTlsTrustConfiguration(
                false, "/tmp/trust.p12", "PKCS12", "secret", null);
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.TLS, "localhost", 465, trustConfiguration, factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.ssl.checkserveridentity"), "true");
        assertEquals(properties.get("mail.smtp.ssl.socketFactory"), sslSocketFactory);
    }

    private static SmtpTlsTrustConfiguration deprecatedTrust(boolean enabled) {
        return new SmtpTlsTrustConfiguration(enabled, null, null, null, null);
    }

    private static DefaultPluginConfiguration baseConfig() {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        configuration.setProperty("smtp-host", "localhost");
        configuration.setProperty("from", "a@example.com");
        configuration.setProperty("to", "b@example.com");
        configuration.setProperty("subject", "subject");
        return configuration;
    }
}