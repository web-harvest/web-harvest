/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

public class SmtpTlsTrustSupportTest {

    @Test
    public void normalizesPinWithColons() throws Exception {
        String normalized = SmtpTlsTrustSupport.normalizePinSha256(
                "cd:9a:45:55fd39c12fa8345cb4e683be2031a2260ffaa23489e5fac6975c2c7dfb");
        assertEquals(normalized, "cd9a4555fd39c12fa8345cb4e683be2031a2260ffaa23489e5fac6975c2c7dfb");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsShortPin() throws Exception {
        SmtpTlsTrustSupport.normalizePinSha256("abc");
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsTrustStoreWithoutType() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-trust-store-path", "/tmp/trust.p12");
        SmtpTlsTrustSupport.resolveTrustConfiguration(configuration);
    }

    @Test
    public void emptyPinIsIgnored() throws Exception {
        assertNull(SmtpTlsTrustSupport.normalizePinSha256("  "));
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void explicitTrustRequiresEncryptedTransport() throws Exception {
        SmtpTlsTrustConfiguration trustConfiguration = new SmtpTlsTrustConfiguration(
                false, "/tmp/trust.p12", "PKCS12", null, null);
        SmtpTlsTrustSupport.validateTrustRequiresEncryptedTransport(SmtpTransportMode.PLAIN, trustConfiguration);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsTrustStorePasswordWithoutPath() throws Exception {
        DefaultPluginConfiguration configuration = baseConfig();
        configuration.setProperty("smtp-trust-store-password", "secret");
        SmtpTlsTrustSupport.resolveTrustConfiguration(configuration);
    }

    private static DefaultPluginConfiguration baseConfig() {
        return new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
    }
}