/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;

import javax.net.ssl.SSLSocketFactory;
import java.net.URL;

import static org.testng.Assert.assertNotNull;

public class SmtpTlsTrustMaterialLoadTest {

    @Test
    public void createSocketFactoryFromPkcs12TrustStore() throws Exception {
        String path = resourcePath("tls/localhost-smtp.p12");
        SmtpTlsTrustConfiguration configuration = new SmtpTlsTrustConfiguration(
                false, path, "PKCS12", "changeit", null);
        SSLSocketFactory factory = SmtpTlsTrustSupport.createSocketFactory(configuration, path, "changeit".toCharArray());
        assertNotNull(factory);
    }

    @Test
    public void createSocketFactoryFromPemBundle() throws Exception {
        String path = resourcePath("tls/localhost-smtp.pem");
        SmtpTlsTrustConfiguration configuration = new SmtpTlsTrustConfiguration(
                false, path, "PEM", null, null);
        SSLSocketFactory factory = SmtpTlsTrustSupport.createSocketFactory(configuration, path, null);
        assertNotNull(factory);
    }

    @Test
    public void createSocketFactoryWithTrustStoreAndPin() throws Exception {
        String path = resourcePath("tls/localhost-smtp.p12");
        SmtpTlsTrustConfiguration configuration = new SmtpTlsTrustConfiguration(
                false,
                path,
                "PKCS12",
                "changeit",
                "cd9a4555fd39c12fa8345cb4e683be2031a2260ffaa23489e5fac6975c2c7dfb");
        SSLSocketFactory factory = SmtpTlsTrustSupport.createSocketFactory(configuration, path, "changeit".toCharArray());
        assertNotNull(factory);
    }

    private static String resourcePath(String classpathResource) {
        URL url = SmtpTlsTrustMaterialLoadTest.class.getClassLoader().getResource(classpathResource);
        if (url == null) {
            throw new IllegalStateException("Missing test resource " + classpathResource);
        }
        return url.getPath();
    }
}