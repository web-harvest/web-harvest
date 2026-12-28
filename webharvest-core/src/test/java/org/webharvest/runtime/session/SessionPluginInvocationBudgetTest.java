package org.webharvest.runtime.session;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.service.SessionOptions;

public class SessionPluginInvocationBudgetTest {

    @Test
    public void unlimitedBudgetAdmitsAllInvocations() {
        SessionMetrics metrics = new SessionMetrics();
        SessionPluginInvocationBudget budget = new SessionPluginInvocationBudget(0, metrics);

        for (int i = 0; i < 5; i++) {
            assertEquals(budget.tryAdmit(), SessionPluginInvocationBudget.Admission.PROCEED);
        }
        assertEquals(metrics.getProcessedElements(), 5);
        assertFalse(budget.isInvocationLimitReached());
        assertFalse(metrics.isPluginInvocationLimitReached());
    }

    @Test
    public void exactLimitAllowsNthAndRejectsNext() {
        SessionMetrics metrics = new SessionMetrics();
        SessionPluginInvocationBudget budget = new SessionPluginInvocationBudget(2, metrics);

        assertEquals(budget.tryAdmit(), SessionPluginInvocationBudget.Admission.PROCEED);
        assertEquals(budget.tryAdmit(), SessionPluginInvocationBudget.Admission.PROCEED);
        assertEquals(budget.tryAdmit(), SessionPluginInvocationBudget.Admission.REJECTED_LIMIT);

        assertEquals(metrics.getProcessedElements(), 2);
        assertTrue(budget.isInvocationLimitReached());
        assertTrue(metrics.isPluginInvocationLimitReached());
    }

    @Test
    public void fromSessionOptionsUsesZeroDefaultAsUnlimited() {
        SessionMetrics metrics = new SessionMetrics();
        SessionPluginInvocationBudget budget =
                SessionPluginInvocationBudget.fromSessionOptions(SessionOptions.DEFAULT, metrics);
        assertEquals(budget.getLimit(), 0);
        assertEquals(budget.tryAdmit(), SessionPluginInvocationBudget.Admission.PROCEED);
        assertEquals(metrics.getProcessedElements(), 1);
    }

    @Test
    public void concurrentSessionsUseIndependentBudgets() throws Exception {
        SessionMetrics metricsA = new SessionMetrics();
        SessionMetrics metricsB = new SessionMetrics();
        SessionPluginInvocationBudget budgetA = new SessionPluginInvocationBudget(1, metricsA);
        SessionPluginInvocationBudget budgetB = new SessionPluginInvocationBudget(1, metricsB);

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        AtomicInteger admitsA = new AtomicInteger();
        AtomicInteger admitsB = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    if (budgetA.tryAdmit() == SessionPluginInvocationBudget.Admission.PROCEED) {
                        admitsA.incrementAndGet();
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    if (budgetB.tryAdmit() == SessionPluginInvocationBudget.Admission.PROCEED) {
                        admitsB.incrementAndGet();
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
            start.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        assertEquals(admitsA.get(), 1);
        assertEquals(admitsB.get(), 1);
        assertEquals(metricsA.getProcessedElements(), 1);
        assertEquals(metricsB.getProcessedElements(), 1);
    }

    @Test
    public void prepaidAdmissionAvoidsDoubleCountOnExecute() {
        SessionMetrics metrics = new SessionMetrics();
        SessionPluginInvocationBudget budget = new SessionPluginInvocationBudget(1, metrics);
        ScraperContext context = new ScraperContext();
        context.setPluginInvocationBudget(budget);

        assertTrue(SessionPluginInvocationBudget.admitBeforeConstruction(context));
        assertTrue(SessionPluginInvocationBudget.admitForExecution(context));
        assertFalse(SessionPluginInvocationBudget.admitForExecution(context));

        assertEquals(metrics.getProcessedElements(), 1);
    }
}