/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.fail;

public class SmtpCredentialsTest {

    @Test
    public void closeZeroesPasswordBuffer() {
        try (SmtpCredentials credentials = new SmtpCredentials("user", "secret".toCharArray())) {
            credentials.close();
            assertEquals(credentials.password()[0], '\0');
        }
    }

    @Test
    public void rejectsBlankUsernameOrPassword() {
        try {
            new SmtpCredentials("", "x".toCharArray());
            fail("Expected blank username rejection");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            new SmtpCredentials("user", new char[0]);
            fail("Expected blank password rejection");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            new SmtpCredentials("user", null);
            fail("Expected null password rejection");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}