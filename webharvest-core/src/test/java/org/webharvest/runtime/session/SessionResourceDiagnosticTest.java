/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.session;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.fail;

/** Validation coverage for the host-visible resource diagnostic value. */
public class SessionResourceDiagnosticTest {

    @Test
    public void rejectsMissingResourceId() {
        assertInvalid(null, "CLOSED", "NOT_REQUIRED");
    }

    @Test
    public void rejectsMissingState() {
        assertInvalid("resource", null, "NOT_REQUIRED");
    }

    @Test
    public void rejectsMissingAbortState() {
        assertInvalid("resource", "CLOSED", null);
    }

    @Test
    public void retainsSeparateDrainFailureType() {
        SessionResourceDiagnostic diagnostic = new SessionResourceDiagnostic(
            "<owner-drain>", "DRAIN_INTERRUPTED", -1, "UNKNOWN", null, null, "InterruptedException");
        assertEquals(diagnostic.getDrainFailureType(), "InterruptedException");
        assertEquals(diagnostic.getCloseFailureType(), null);
    }

    private void assertInvalid(String resourceId, String state, String abortState) {
        try {
            new SessionResourceDiagnostic(resourceId, state, 0, abortState, null, null);
            fail("Missing resource diagnostic identity/state must be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected validation failure.
        }
    }
}
