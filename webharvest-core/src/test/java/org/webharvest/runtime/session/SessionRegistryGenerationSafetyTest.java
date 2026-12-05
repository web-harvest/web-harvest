/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;

import static org.testng.Assert.*;

/**
 * Generation-safety regression tests for session registry ownership.
 */
public class SessionRegistryGenerationSafetyTest {

    @Test
    public void duplicateSessionIdIsRejectedAndStaleOwnerCannotUnregisterCurrentSession() {
        String sessionId = "reused-session-id";
        ExecutionOwner originalOwner = new ExecutionOwner("runtime-a", sessionId, 1L);
        ExecutionOwner replacementOwner = new ExecutionOwner("runtime-a", sessionId, 2L);
        ScraperSessionImpl original = new ScraperSessionImpl(
            sessionId, null, Mockito.mock(Config.class), new org.webharvest.runtime.composition.SynchronousRuntimeEventPort(), originalOwner);
        ScraperSessionImpl replacement = new ScraperSessionImpl(
            sessionId, null, Mockito.mock(Config.class), new org.webharvest.runtime.composition.SynchronousRuntimeEventPort(), replacementOwner);
        SessionRegistryImpl registry = new SessionRegistryImpl();

        registry.register(original);

        try {
            registry.register(replacement);
            fail("A duplicate session ID must not replace the registered generation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains(sessionId));
        }

        assertFalse(registry.unregisterIfOwner(replacement),
            "A stale session object must not unregister the currently registered generation");
        assertSame(registry.getSession(sessionId).orElse(null), original);
        assertEquals(((ExecutionTrackedSession) registry.getSession(sessionId).get()).getExecutionOwner(),
            originalOwner);

        assertTrue(registry.unregisterIfOwner(original));
        assertTrue(registry.isEmpty());
    }
}
