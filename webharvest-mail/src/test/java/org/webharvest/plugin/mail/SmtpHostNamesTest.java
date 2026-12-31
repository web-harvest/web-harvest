/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class SmtpHostNamesTest {

    @Test
    public void recognizesLoopbackLiterals() {
        assertTrue(SmtpHostNames.isLoopbackHost("127.0.0.1"));
        assertTrue(SmtpHostNames.isLoopbackHost("localhost"));
        assertTrue(SmtpHostNames.isLoopbackHost("::1"));
        assertTrue(SmtpHostNames.isLoopbackHost("  LOCALHOST  "));
    }

    @Test
    public void rejectsNullBlankAndUnknownHosts() {
        assertFalse(SmtpHostNames.isLoopbackHost(null));
        assertFalse(SmtpHostNames.isLoopbackHost(""));
        assertFalse(SmtpHostNames.isLoopbackHost("not-a-real-host.invalid"));
        assertFalse(SmtpHostNames.isLoopbackHost("smtp.remote.example"));
    }
}