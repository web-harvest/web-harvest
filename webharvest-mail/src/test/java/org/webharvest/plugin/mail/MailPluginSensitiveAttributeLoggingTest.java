/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;
import org.webharvest.runtime.DynamicScopeContext;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/**
 * Ensures failed template evaluation for sensitive mail attributes never logs secret values.
 */
public class MailPluginSensitiveAttributeLoggingTest {

    private static final String TRUST_STORE_PASSWORD_PROBE = "LEAK_PROBE_TRUST_STORE_SECRET";

    @Test
    public void failedTrustStorePasswordTemplateOmitsSecretFromWarnLog() throws Exception {
        MailPlugin plugin = new MailPlugin();
        Method evaluateTemplate = MailPlugin.class.getDeclaredMethod(
                "evaluateTemplate", String.class, DynamicScopeContext.class, String.class);
        evaluateTemplate.setAccessible(true);

        PrintStream originalErr = System.err;
        ByteArrayOutputStream capturedErr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(capturedErr, true, StandardCharsets.UTF_8));
        try {
            evaluateTemplate.invoke(
                    plugin,
                    TRUST_STORE_PASSWORD_PROBE + "${sys.datetime(",
                    null,
                    SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME);
        } finally {
            System.setErr(originalErr);
        }

        String logOutput = capturedErr.toString(StandardCharsets.UTF_8);
        assertFalse(
                logOutput.contains(TRUST_STORE_PASSWORD_PROBE),
                "trust store password value leaked to logs: " + logOutput);
        assertTrue(
                logOutput.contains(SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME),
                "expected attribute name in warn log: " + logOutput);
    }
}