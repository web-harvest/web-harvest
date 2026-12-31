/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;
import org.webharvest.plugin.exceptions.PluginValidationException;

import static org.testng.Assert.assertEquals;

public class SmtpTransportModeTest {

    @Test
    public void parsesKnownModesCaseInsensitively() throws Exception {
        assertEquals(SmtpTransportMode.fromConfiguration("PLAIN"), SmtpTransportMode.PLAIN);
        assertEquals(SmtpTransportMode.fromConfiguration("Tls"), SmtpTransportMode.TLS);
        assertEquals(SmtpTransportMode.fromConfiguration("STARTTLS"), SmtpTransportMode.STARTTLS);
    }

    @Test
    public void blankTransportModeDefaultsToPlain() throws Exception {
        assertEquals(SmtpTransportMode.fromConfiguration("   "), SmtpTransportMode.PLAIN);
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void rejectsUnknownTransportMode() throws Exception {
        SmtpTransportMode.fromConfiguration("ssl");
    }
}