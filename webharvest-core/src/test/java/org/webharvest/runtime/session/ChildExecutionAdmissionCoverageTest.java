/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.ResourceLedger;

import com.google.common.eventbus.EventBus;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.*;

/**
 * Additional branch coverage for async child-execution admission contracts.
 */
public class ChildExecutionAdmissionCoverageTest {

    @Test
    public void immutableInputsAcceptAllScalarShapesAndRejectBlankNames() {
        ImmutableExecutionInputs inputs = ImmutableExecutionInputs.of(mapOf(
            "s", "text",
            "b", Boolean.TRUE,
            "c", Character.valueOf('x'),
            "by", Byte.valueOf((byte) 1),
            "sh", Short.valueOf((short) 2),
            "i", Integer.valueOf(3),
            "l", Long.valueOf(4L),
            "f", Float.valueOf(1.5f),
            "d", Double.valueOf(2.5d),
            "bi", BigInteger.TEN,
            "bd", BigDecimal.ONE,
            "n", null));
        assertEquals(inputs.asMap().size(), 12);
        assertEquals(ImmutableExecutionInputs.of(null), ImmutableExecutionInputs.empty());
        assertEquals(ImmutableExecutionInputs.of(Collections.emptyMap()), ImmutableExecutionInputs.empty());
        assertEquals(inputs, ImmutableExecutionInputs.of(inputs.asMap()));
        assertEquals(inputs.hashCode(), ImmutableExecutionInputs.of(inputs.asMap()).hashCode());
        assertFalse(inputs.equals(null));
        assertFalse(inputs.equals("other"));
        assertFalse(inputs.equals(ImmutableExecutionInputs.builder().put("s", "other").build()));

        try {
            ImmutableExecutionInputs.builder().put(" ", "x");
            fail("Blank names must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("name"));
        }
    }

    @Test
    public void admissionRejectsNullOwnerAndNegativeAwaitTimeout() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        assertTrue(admission.isAdmissionOpen());
        try {
            admission.tryAdmit(null);
            fail("Null expected owner must be rejected");
        } catch (NullPointerException expected) {
            // required
        }
        try {
            admission.awaitQuiescence(Duration.ofSeconds(-1));
            fail("Negative timeout must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("negative"));
        }
        assertFalse(admission.awaitQuiescence(Duration.ZERO));

        ChildExecutionLease lease = admission.tryAdmit(owner);
        admission.closeAdmission();
        admission.closeAdmission();
        assertFalse(admission.isAdmissionOpen());
        assertFalse(admission.awaitQuiescence(Duration.ZERO));
        lease.close();
        lease.close();
        assertTrue(admission.awaitQuiescence(Duration.ZERO));
        admission.closeAdmission();
        assertTrue(admission.awaitQuiescence(Duration.ofMillis(1)));
    }

    @Test
    public void awaitQuiescenceTimesOutWhileChildRemainsActive() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread child = new Thread(() -> {
            try (ChildExecutionLease lease = admission.tryAdmit(owner)) {
                started.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "await-timeout-child");
        child.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));
        admission.closeAdmission();
        assertFalse(admission.awaitQuiescence(Duration.ofMillis(20)));
        release.countDown();
        child.join(5_000L);
        assertTrue(admission.awaitQuiescence(Duration.ZERO));
    }

    @Test
    public void awaitQuiescencePropagatesInterruption() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ChildExecutionLease lease = admission.tryAdmit(owner);
        admission.closeAdmission();
        CountDownLatch blocked = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread waiter = new Thread(() -> {
            try {
                blocked.countDown();
                admission.awaitQuiescence(Duration.ofSeconds(30));
            } catch (Throwable error) {
                failure.set(error);
            }
        }, "await-interrupt");
        waiter.start();
        assertTrue(blocked.await(5, TimeUnit.SECONDS));
        waiter.interrupt();
        waiter.join(5_000L);
        assertTrue(failure.get() instanceof InterruptedException);
        lease.close();
    }

    @Test
    public void tokenCaptureAndHelpersCoverSuccessAndRejectionPaths() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ResourceLedger ledger = new ResourceLedger("runtime-a");
        LedgerExecutionResourceCoordinator coordinator =
            new LedgerExecutionResourceCoordinator(ledger, owner);
        ExecutionResourceAccess access = coordinator.getAccess();
        EventBus eventBus = new EventBus();
        Config config = mock(Config.class);
        ScraperSession session = mock(ScraperSession.class);
        when(session.getSessionId()).thenReturn("session-a");

        ScraperContext context = new ScraperContext();
        context.setConfig(config);
        context.setEventBus(eventBus);
        context.setSession(session);
        context.setExecutionOwner(owner);
        context.setExecutionDeadline(ExecutionDeadline.unbounded(owner));
        context.setResourceAccess(access);
        context.setChildExecutionAdmission(admission);
        context.freezeExecutionBindings();

        ExecutionContextToken emptyCapture = ExecutionContextToken.capture(context);
        assertSame(emptyCapture.getOwner(), owner);
        assertSame(emptyCapture.getDeadline(), context.getExecutionDeadline());
        assertSame(emptyCapture.getResourceAccess(), access);
        assertTrue(emptyCapture.getInputs().isEmpty());

        ExecutionContextToken token = ExecutionContextToken.capture(
            context, ImmutableExecutionInputs.builder().put("k", "v").build());
        token.wrap(() -> assertEquals(ChildExecutionScope.current().getContext().getVar("k").toString(), "v")).run();
        Integer value = token.wrap((Callable<Integer>) () -> 7).call();
        assertEquals(value.intValue(), 7);
        assertEquals(token.call(scope -> scope.getLease().getOwner()), owner);

        try {
            ExecutionContextToken.of(
                owner,
                ExecutionDeadline.unbounded(owner),
                new LedgerExecutionResourceCoordinator(ledger, new ExecutionOwner("runtime-a", "other", 1L)).getAccess(),
                admission,
                null);
            fail("Mismatched resource owner must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Resource access owner"));
        }

        ScraperContext incomplete = new ScraperContext();
        try {
            ExecutionContextToken.capture(incomplete);
            fail("Capture without owner/deadline must fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("owner-bound"));
        }

        ScraperContext noAdmission = new ScraperContext();
        noAdmission.setExecutionOwner(owner);
        noAdmission.setExecutionDeadline(ExecutionDeadline.unbounded(owner));
        try {
            ExecutionContextToken.capture(noAdmission);
            fail("Capture without admission must fail");
        } catch (ChildExecutionAdmissionException expected) {
            assertEquals(expected.getReason(), ChildExecutionAdmissionException.Reason.MISSING_ADMISSION);
        }
    }

    @Test
    public void childScopeCloseGuardsAndSetterValidation() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionContextToken token = ExecutionContextToken.of(
            owner, ExecutionDeadline.unbounded(owner), null, admission, ImmutableExecutionInputs.empty());

        ChildExecutionScope outer = token.install();
        ChildExecutionScope inner = token.install();
        assertSame(ChildExecutionScope.current(), inner);
        try {
            outer.close();
            fail("Out-of-order close must fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("LIFO"));
        }
        inner.close();
        outer.close();
        outer.close();
        assertNull(ChildExecutionScope.current());

        ChildExecutionScope foreign = token.install();
        Thread closer = new Thread(() -> foreign.close(), "foreign-close");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        closer.setUncaughtExceptionHandler((thread, error) -> failure.set(error));
        closer.start();
        try {
            closer.join(5_000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fail("Interrupted while joining foreign closer");
        }
        assertTrue(failure.get() instanceof IllegalStateException);
        foreign.close();

        ScraperContext context = new ScraperContext();
        try {
            context.setChildExecutionAdmission(null);
            fail("Null admission must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("cannot be null"));
        }
        context.setExecutionOwner(owner);
        try {
            context.setChildExecutionAdmission(new ChildExecutionAdmission(
                new ExecutionOwner("runtime-a", "session-a", 2L)));
            fail("Foreign admission must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
        context.setChildExecutionAdmission(admission);
        try {
            context.setChildExecutionAdmission(admission);
            fail("Rebinding admission must be rejected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }

        ScraperContext childBindings = new ScraperContext();
        try {
            childBindings.freezeChildExecutionBindings();
            fail("Owner/deadline are required");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("owner and deadline"));
        }
        childBindings.setExecutionOwner(owner);
        childBindings.setExecutionDeadline(ExecutionDeadline.unbounded(owner));
        childBindings.setChildExecutionAdmission(admission);
        childBindings.freezeChildExecutionBindings();
        childBindings.freezeChildExecutionBindings();
    }

    @Test
    public void admissionExceptionPreservesNullReasonFallback() {
        ChildExecutionAdmissionException exception =
            new ChildExecutionAdmissionException(null, null, "fallback");
        assertEquals(exception.getReason(), ChildExecutionAdmissionException.Reason.ADMISSION_CLOSED);
        assertNull(exception.getOwner());
        assertEquals(exception.getMessage(), "fallback");
    }

    private static Map<String, Object> mapOf(Object... keysAndValues) {
        Map<String, Object> values = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            values.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return values;
    }
}
