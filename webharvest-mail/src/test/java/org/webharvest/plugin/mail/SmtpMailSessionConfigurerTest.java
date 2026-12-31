/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.apache.commons.mail.SimpleEmail;
import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;

import java.util.Properties;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class SmtpMailSessionConfigurerTest {

    @Test
    public void parsesTransportModes() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "starttls");
        assertEquals(SmtpMailSessionConfigurer.validateTransportMode(configuration), SmtpTransportMode.STARTTLS);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsUnknownTransportMode() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-transport", "ssl");
        SmtpMailSessionConfigurer.validateTransportMode(configuration);
    }

    @Test
    public void configuresStarttlsAsRequired() throws Exception {
        SimpleEmail email = new SimpleEmail();
        email.setHostName("localhost");
        TrackingSmtpSocketFactory factory = new TrackingSmtpSocketFactory();
        SmtpMailSessionConfigurer.applyTransport(
                email, SmtpTransportMode.STARTTLS, "localhost", 587, true, factory);
        Properties properties = email.getMailSession().getProperties();
        assertEquals(properties.getProperty("mail.smtp.starttls.enable"), "true");
        assertEquals(properties.getProperty("mail.smtp.starttls.required"), "true");
        assertEquals(properties.getProperty("mail.smtp.ssl.trust"), "localhost");
    }

    @Test
    public void rejectsLegacyPasswordAttributes() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("password", "secret");
        try {
            SmtpMailSessionConfigurer.rejectLegacyUnsupportedAttributes(configuration);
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