/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;

public class SmtpCredentialResolutionExceptionTest {

    @Test
    public void preservesMessageAndCauseWithoutSecretMaterial() {
        RuntimeException cause = new IllegalStateException("boom");
        SmtpCredentialResolutionException failure =
                new SmtpCredentialResolutionException("resolution failed", cause);
        assertEquals(failure.getMessage(), "resolution failed");
        assertSame(failure.getCause(), cause);

        SmtpCredentialResolutionException messageOnly = new SmtpCredentialResolutionException("missing supplier");
        assertEquals(messageOnly.getMessage(), "missing supplier");
    }
}