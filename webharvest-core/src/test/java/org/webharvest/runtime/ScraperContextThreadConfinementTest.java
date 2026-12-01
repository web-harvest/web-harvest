package org.webharvest.runtime;

import org.testng.annotations.Test;
import org.webharvest.runtime.variables.NodeVariable;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.fail;

/**
 * Verifies the explicit single-thread ownership contract for mutable
 * ScraperContext variable frames.
 */
public class ScraperContextThreadConfinementTest {

    @Test
    public void ownerThreadCanReadWriteAndUseNestedVariableScopes() throws Exception {
        ScraperContext context = new ScraperContext();
        context.confineVariableAccessToCurrentThread();

        context.setLocalVar("root", "root-value");
        context.executeWithinNewContext(() -> {
            context.setLocalVar("nested", "nested-value");
            assertEquals(context.getVar("root").toString(), "root-value");
            assertEquals(context.getVar("nested").toString(), "nested-value");
            return null;
        });

        assertNotNull(context.getVar("root"));
        org.testng.Assert.assertNull(context.getVar("nested"));
        try {
            context.confineVariableAccessToCurrentThread();
            fail("A second confinement lease must be rejected");
        } catch (IllegalStateException expected) {
            // The runtime owner retains the only release lease.
        }
    }

    @Test
    public void nonOwnerThreadCannotReadOrMutateVariableFrames() throws Exception {
        ScraperContext context = new ScraperContext();
        context.setLocalVar("stable", new NodeVariable("owner-value"));
        context.confineVariableAccessToCurrentThread();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> read = executor.submit(() -> context.getVar("stable"));
            assertConfinementFailure(read);

            Future<?> write = executor.submit(() -> {
                context.setLocalVar("leaked", "worker-value");
                return null;
            });
            assertConfinementFailure(write);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }

        assertEquals(context.getVar("stable").toString(), "owner-value");
        org.testng.Assert.assertNull(context.getVar("leaked"));
    }

    @Test
    public void iteratorCannotBeConsumedByAnotherThread() throws Exception {
        ScraperContext context = new ScraperContext();
        context.setLocalVar("entry", "value");
        context.confineVariableAccessToCurrentThread();
        java.util.Iterator<org.webharvest.utils.KeyValuePair<org.webharvest.runtime.variables.Variable>> iterator =
            context.iterator();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> consume = executor.submit(() -> iterator.next());
            assertConfinementFailure(consume);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void nestedContextShadedPropertiesRespectParentConfinement() throws Exception {
        ScraperContext parent = new ScraperContext();
        parent.confineVariableAccessToCurrentThread();
        DynamicScopeContext nested = NestedContextFactory.create(parent);
        nested.setCharset("UTF-8");

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> read = executor.submit(() -> nested.getCharset());
            assertConfinementFailure(read);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void confinementCanOnlyBeReleasedByOwnerAndAllowsPostExecutionInspection() throws Exception {
        ScraperContext context = new ScraperContext();
        context.setLocalVar("result", "completed-value");
        ScraperContext.ThreadConfinement lease = context.confineVariableAccessToCurrentThread();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> wrongThreadRelease = executor.submit(() -> {
                lease.close();
                return null;
            });
            assertConfinementFailure(wrongThreadRelease);

            lease.close();
            Future<?> inspect = executor.submit(() -> context.getVar("result").toString());
            assertEquals(inspect.get(5, TimeUnit.SECONDS), "completed-value");
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void anotherThreadCannotTakeOwnershipAfterConfinement() throws Exception {
        ScraperContext context = new ScraperContext();
        context.confineVariableAccessToCurrentThread();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> claim = executor.submit(() -> {
                context.confineVariableAccessToCurrentThread();
                return null;
            });
            assertConfinementFailure(claim);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void nonOwnerCannotEnterNestedVariableScope() throws Exception {
        ScraperContext context = new ScraperContext();
        context.confineVariableAccessToCurrentThread();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> nested = executor.submit(() -> context.executeWithinNewContext(() -> null));
            assertConfinementFailure(nested);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private static void assertConfinementFailure(Future<?> future) throws Exception {
        try {
            future.get(5, TimeUnit.SECONDS);
            fail("Access from a non-owner thread must be rejected");
        } catch (ExecutionException expected) {
            assertEquals(expected.getCause().getClass(), IllegalStateException.class);
        }
    }
}
