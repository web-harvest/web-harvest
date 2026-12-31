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
        assertTrue(SmtpHostNames.isLoopbackHost("127.0.0.2"));
        assertTrue(SmtpHostNames.isLoopbackHost("localhost"));
        assertTrue(SmtpHostNames.isLoopbackHost("::1"));
        assertTrue(SmtpHostNames.isLoopbackHost("[::1]"));
        assertTrue(SmtpHostNames.isLoopbackHost("0:0:0:0:0:0:0:1"));
        assertTrue(SmtpHostNames.isLoopbackHost("  LOCALHOST  "));
    }

    @Test
    public void rejectsNonLoopbackIpLiterals() {
        assertFalse(SmtpHostNames.isLoopbackHost("10.0.0.1"));
        assertFalse(SmtpHostNames.isLoopbackHost("192.168.0.1"));
        assertFalse(SmtpHostNames.isLoopbackHost("08.8.8.8"));
    }

    @Test
    public void rejectsHostnamesThatWouldRequireDns() {
        assertFalse(SmtpHostNames.isLoopbackHost(null));
        assertFalse(SmtpHostNames.isLoopbackHost(""));
        assertFalse(SmtpHostNames.isLoopbackHost("not-a-real-host.invalid"));
        assertFalse(SmtpHostNames.isLoopbackHost("smtp.remote.example"));
        assertFalse(SmtpHostNames.isLoopbackHost("my-loopback.example"));
    }
}