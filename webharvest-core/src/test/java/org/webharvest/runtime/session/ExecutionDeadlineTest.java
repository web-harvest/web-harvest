package org.webharvest.runtime.session;

import java.time.Duration;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class ExecutionDeadlineTest {

    @Test
    public void unboundedDeadlineNeverExpiresAndDoesNotCapProviderTimeout() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(owner);

        assertSame(deadline.getOwner(), owner);
        assertFalse(deadline.isBounded());
        assertFalse(deadline.isExpired());
        assertEquals(deadline.remainingNanos(), Long.MAX_VALUE);
        assertEquals(deadline.cap(Duration.ofSeconds(30)), Duration.ofSeconds(30));
        assertFalse(deadline.remainingDuration().isPresent());
    }

    @Test
    public void boundedDeadlineUsesOneMonotonicBudgetAndCapsProviderTimeout() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionDeadline deadline = ExecutionDeadline.after(owner, Duration.ofSeconds(5));

        long initial = deadline.remainingNanos();
        assertTrue(initial > 0L);
        assertTrue(initial <= Duration.ofSeconds(5).toNanos());
        assertTrue(deadline.remainingNanos() <= initial);
        assertTrue(deadline.remainingDuration().isPresent());
        assertTrue(deadline.cap(Duration.ofSeconds(30)).toNanos() <= initial);
        assertEquals(deadline.cap(Duration.ofMillis(10)), Duration.ofMillis(10));
    }

    @Test
    public void zeroDurationIsImmediatelyExpired() {
        ExecutionDeadline deadline = ExecutionDeadline.after(
            new ExecutionOwner("runtime-a", "session-a", 1L), Duration.ZERO);

        assertTrue(deadline.isBounded());
        assertTrue(deadline.isExpired());
        assertEquals(deadline.remainingNanos(), 0L);
        assertEquals(deadline.cap(Duration.ofSeconds(1)), Duration.ZERO);
    }

    @Test
    public void saturatesTimeoutAndProviderMaximumWhenDurationNanosOverflow() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-overflow", 1L);
        Duration tooLargeForNanos = Duration.ofSeconds(Long.MAX_VALUE);

        ExecutionDeadline deadline = ExecutionDeadline.after(owner, tooLargeForNanos);
        assertTrue(deadline.isBounded());
        assertTrue(deadline.remainingNanos() > 0L);
        Duration capped = deadline.cap(tooLargeForNanos);
        assertTrue(!capped.isNegative());
        assertTrue(capped.compareTo(tooLargeForNanos) <= 0);
    }

    @Test
    public void rejectsForeignExecutionOwner() {
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(
            new ExecutionOwner("runtime-a", "session-a", 1L));

        try {
            deadline.requireOwner(new ExecutionOwner("runtime-a", "session-a", 2L));
            fail("A deadline must not be reused across execution generations");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsNegativeTimeout() {
        ExecutionDeadline.after(
            new ExecutionOwner("runtime-a", "session-a", 1L), Duration.ofNanos(-1));
    }
}
