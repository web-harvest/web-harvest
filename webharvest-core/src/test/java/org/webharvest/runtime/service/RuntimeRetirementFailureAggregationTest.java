package org.webharvest.runtime.service;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.fail;

/**
 * Verifies the failure-precedence contract used while retiring runtime components.
 *
 * <p>These tests deliberately cover identity, suppression and fatal-error precedence:
 * cleanup must retain every distinct failure without self-suppression.</p>
 */
public class RuntimeRetirementFailureAggregationTest {

    @Test
    public void appendRetirementFailurePreservesPrimaryAndFatalFailurePrecedence() throws Exception {
        Method append = WebHarvestServiceImpl.class.getDeclaredMethod(
                "appendRetirementFailure", Throwable.class, Throwable.class);
        append.setAccessible(true);

        assertNull(append.invoke(null, null, null));

        RuntimeException first = new RuntimeException("first");
        assertSame(append.invoke(null, null, first), first);

        RuntimeException second = new RuntimeException("second");
        assertSame(append.invoke(null, first, second), first);
        assertEquals(first.getSuppressed().length, 1);
        assertSame(first.getSuppressed()[0], second);

        assertSame(append.invoke(null, first, first), first);
        assertEquals(first.getSuppressed().length, 1,
                "The same throwable must never be added as its own suppressed failure");

        Error fatal = new AssertionError("fatal");
        RuntimeException prior = new RuntimeException("prior");
        assertSame(append.invoke(null, prior, fatal), fatal);
        assertEquals(fatal.getSuppressed().length, 1);
        assertSame(fatal.getSuppressed()[0], prior);

        Error primaryFatal = new AssertionError("primary");
        RuntimeException later = new RuntimeException("later");
        assertSame(append.invoke(null, primaryFatal, later), primaryFatal);
        assertEquals(primaryFatal.getSuppressed().length, 1);
        assertSame(primaryFatal.getSuppressed()[0], later);

        assertSame(append.invoke(null, primaryFatal, primaryFatal), primaryFatal);
        assertEquals(primaryFatal.getSuppressed().length, 1);
    }

    @Test
    public void rethrowRetirementFailurePreservesRuntimeFatalAndCheckedFailureSemantics() throws Exception {
        Method rethrow = WebHarvestServiceImpl.class.getDeclaredMethod(
                "rethrowRetirementFailure", Throwable.class);
        rethrow.setAccessible(true);

        rethrow.invoke(null, new Object[] {null});

        RuntimeException runtime = new IllegalStateException("runtime");
        assertInvocationCause(rethrow, runtime, runtime);

        Error fatal = new AssertionError("fatal");
        assertInvocationCause(rethrow, fatal, fatal);

        IOException checked = new IOException("checked");
        try {
            rethrow.invoke(null, checked);
            fail("A checked retirement failure must be wrapped");
        } catch (InvocationTargetException actual) {
            assertEquals(actual.getCause().getClass(), IllegalStateException.class);
            assertSame(actual.getCause().getCause(), checked);
        }
    }

    private static void assertInvocationCause(Method method, Throwable expected, Throwable argument)
            throws Exception {
        try {
            method.invoke(null, argument);
            fail("Expected retirement failure to be rethrown");
        } catch (InvocationTargetException actual) {
            assertSame(actual.getCause(), expected);
        }
    }
}
