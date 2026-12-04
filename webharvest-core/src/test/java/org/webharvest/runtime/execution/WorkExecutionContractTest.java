/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.session.ChildExecutionAdmission;
import org.webharvest.runtime.session.ChildExecutionScope;
import org.webharvest.runtime.session.ExecutionContextToken;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ImmutableExecutionInputs;

import static org.testng.Assert.*;

/** Deterministic tests for immutable work descriptors and public execution contracts. */
public class WorkExecutionContractTest {

    @Test(groups = {"unit", "execution"})
    public void testWorkPlanTakesImmutableSnapshotAndPreservesPartitionOrder() {
        List<WorkPartition<String>> partitions = new ArrayList<>(Arrays.asList(
            new WorkPartition<>("north", "range-1"),
            new WorkPartition<>("south", "range-2")));

        WorkPlan<String> plan = readPlan("read-1", partitions);
        partitions.clear();

        assertEquals(plan.getPlanId(), "read-1");
        assertEquals(plan.getPartitionCount(), 2);
        assertEquals(plan.getPartitions().get(0).getPartitionId(), "north");
        assertEquals(plan.getPartitions().get(1).getPartitionId(), "south");
        assertUnsupportedOperation(() -> plan.getPartitions().clear());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsDuplicatePartitionIds() {
        readPlan("duplicate", Arrays.asList(
            new WorkPartition<>("same", "first"),
            new WorkPartition<>("same", "second")));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsEmptyPartitionList() {
        readPlan("empty", Collections.emptyList());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkExecutionPolicyRejectsUnboundedOrInvalidConcurrency() {
        new WorkExecutionPolicy(0, WorkFailurePolicy.CONTINUE);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsPartialSuccessWithoutImplyingAtomicity() {
        WorkPlan<String> plan = writePlan("write-1", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2"),
            new WorkPartition<>("p3", "range-3")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "written-1", null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.FAILED, null,
                new IllegalStateException("partition failed")),
            new PartitionOutcome<>("p3", PartitionOutcome.Status.NOT_STARTED, null, null)));

        assertEquals(result.getPlanId(), "write-1");
        assertEquals(result.getSemantics().getWriteTransactionBoundary(),
            WorkSemantics.WriteTransactionBoundary.PER_PARTITION);
        assertEquals(result.getStatus(), WorkResult.Status.PARTIALLY_SUCCEEDED);
        assertEquals(result.getOutcomes().size(), 3);
        assertEquals(result.getOutcomes().get(0).getResult(), "written-1");
        assertEquals(result.getOutcomes().get(1).getStatus(), PartitionOutcome.Status.FAILED);
        assertEquals(result.getOutcomes().get(2).getStatus(), PartitionOutcome.Status.NOT_STARTED);
        assertUnsupportedOperation(() -> result.getOutcomes().clear());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsDuplicatePartitionOutcomes() {
        WorkPlan<String> plan = readPlan("duplicate", Arrays.asList(
            new WorkPartition<>("same", "first"),
            new WorkPartition<>("other", "second")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("same", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("same", PartitionOutcome.Status.SUCCEEDED, "two", null)));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsMissingPartitionOutcome() {
        WorkPlan<String> plan = readPlan("missing", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        new WorkResult<>(plan, Collections.singletonList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null)));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsForeignPartitionOutcome() {
        WorkPlan<String> plan = readPlan("foreign", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("foreign", PartitionOutcome.Status.SUCCEEDED, "two", null)));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsReorderedPartitionOutcomes() {
        WorkPlan<String> plan = readPlan("reordered", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p2", PartitionOutcome.Status.SUCCEEDED, "two", null),
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null)));
    }

    @Test(groups = {"unit", "execution"})
    public void testScraperContextBindsWorkCapabilityOnlyForMatchingOwner() {
        ExecutionOwner owner = new ExecutionOwner("runtime", "session", 1);
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(owner);
        ScraperContext context = new ScraperContext();

        context.setExecutionOwner(owner);
        context.setExecutionWorkAccess(workAccess);

        assertSame(context.getExecutionWorkAccess(), workAccess);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testScraperContextRejectsWorkCapabilityFromDifferentOwner() {
        ExecutionOwner owner = new ExecutionOwner("runtime", "session", 1);
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(
            new ExecutionOwner("runtime", "another-session", 2));

        ScraperContext context = new ScraperContext();
        context.setExecutionOwner(owner);
        context.setExecutionWorkAccess(workAccess);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalStateException.class)
    public void testScraperContextRejectsWorkCapabilityRebinding() {
        ExecutionOwner owner = new ExecutionOwner("runtime", "session", 1);
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(owner);
        ScraperContext context = new ScraperContext();

        context.setExecutionOwner(owner);
        context.setExecutionWorkAccess(workAccess);
        context.setExecutionWorkAccess(workAccess);
    }


    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testScraperContextRejectsWorkCapabilityFromDifferentRuntimeWithSameSessionId() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session", 1);
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(
            new ExecutionOwner("runtime-b", "session", 1));

        ScraperContext context = new ScraperContext();
        context.setExecutionOwner(owner);
        context.setExecutionWorkAccess(workAccess);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testScraperContextRejectsWorkCapabilityFromDifferentGenerationWithSameSessionId() {
        ExecutionOwner owner = new ExecutionOwner("runtime", "session", 1);
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(
            new ExecutionOwner("runtime", "session", 2));

        ScraperContext context = new ScraperContext();
        context.setExecutionOwner(owner);
        context.setExecutionWorkAccess(workAccess);
    }


    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsCancellationWhenNoPartitionSucceeded() {
        WorkPlan<String> plan = readPlan("cancelled", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.CANCELLED, null, null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.NOT_STARTED, null, null)));

        assertEquals(result.getStatus(), WorkResult.Status.CANCELLED);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsFailureWhenAllPartitionsFail() {
        WorkPlan<String> plan = readPlan("failed", Collections.singletonList(
            new WorkPartition<>("p1", "range-1")));
        WorkResult<String> result = new WorkResult<>(plan, Collections.singletonList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.FAILED, null,
                new IllegalStateException("partition failed"))));

        assertEquals(result.getStatus(), WorkResult.Status.FAILED);
    }


    @Test(groups = {"unit", "execution"})
    public void testWorkPartitionRejectsNullIdentifier() {
        try {
            new WorkPartition<>(null, "payload");
            fail("Expected null partition ID to fail");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPartitionRejectsBlankIdentifier() {
        new WorkPartition<>("  ", "payload");
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkPartitionRejectsNullPayload() {
        new WorkPartition<>("partition", null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsNullIdentifier() {
        readPlan(null, Collections.singletonList(new WorkPartition<>("p1", "payload")));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsBlankIdentifier() {
        readPlan("  ", Collections.singletonList(new WorkPartition<>("p1", "payload")));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkPlanRejectsNullPartitionList() {
        readPlan("plan", null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkPlanRejectsNullPartitionEntry() {
        readPlan("plan", Collections.singletonList(null));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkExecutionPolicyRejectsNullFailurePolicy() {
        new WorkExecutionPolicy(1, null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testPartitionOutcomeRejectsEmptyIdentifier() {
        new PartitionOutcome<>("", PartitionOutcome.Status.SUCCEEDED, "result", null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testPartitionOutcomeRejectsBlankIdentifier() {
        new PartitionOutcome<>("  ", PartitionOutcome.Status.SUCCEEDED, "result", null);
    }


    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testPartitionOutcomeRejectsNullIdentifier() {
        new PartitionOutcome<String>(null, PartitionOutcome.Status.SUCCEEDED, "result", null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testPartitionOutcomeRejectsNullStatus() {
        new PartitionOutcome<String>("p1", null, null, null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testPartitionOutcomeRequiresFailureForFailedStatus() {
        new PartitionOutcome<>("p1", PartitionOutcome.Status.FAILED, null, null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testPartitionOutcomeRejectsFailureForCancelledStatus() {
        new PartitionOutcome<>("p1", PartitionOutcome.Status.CANCELLED, null,
            new IllegalStateException("unexpected failure"));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testPartitionOutcomeRejectsResultForNonSuccessfulStatus() {
        new PartitionOutcome<>("p1", PartitionOutcome.Status.FAILED, "unexpected result",
            new IllegalStateException("partition failed"));
    }

    @Test(groups = {"unit", "execution"})
    public void testPartitionOutcomeAllowsUnknownFailureForDiagnostics() {
        IllegalStateException failure = new IllegalStateException("outcome unavailable");
        PartitionOutcome<String> outcome =
            new PartitionOutcome<>("p1", PartitionOutcome.Status.UNKNOWN, null, failure);

        assertSame(outcome.getFailure(), failure);
        assertNull(outcome.getResult());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkResultRejectsNullPlan() {
        new WorkResult<String>(null, Collections.emptyList());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkResultRejectsNullOutcomeList() {
        WorkPlan<String> plan = readPlan("plan",
            Collections.singletonList(new WorkPartition<>("p1", "payload")));
        new WorkResult<String>(plan, null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkResultRejectsNullOutcomeEntry() {
        WorkPlan<String> plan = readPlan("plan",
            Collections.singletonList(new WorkPartition<>("p1", "payload")));
        new WorkResult<String>(plan, Collections.singletonList(null));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsTooManyOutcomes() {
        WorkPlan<String> plan = readPlan("plan",
            Collections.singletonList(new WorkPartition<>("p1", "payload")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("extra", PartitionOutcome.Status.SUCCEEDED, "two", null)));
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsSuccessWhenAllPartitionsSucceed() {
        WorkPlan<String> plan = readPlan("success", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.SUCCEEDED, "two", null)));

        assertEquals(result.getStatus(), WorkResult.Status.SUCCEEDED);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultTreatsUnknownOutcomeAsFailure() {
        WorkPlan<String> plan = readPlan("unknown", Collections.singletonList(
            new WorkPartition<>("p1", "range-1")));
        WorkResult<String> result = new WorkResult<>(plan, Collections.singletonList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.UNKNOWN, null,
                new IllegalStateException("outcome unavailable"))));

        assertEquals(result.getStatus(), WorkResult.Status.FAILED);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsPartialSuccessWithUnknownOutcome() {
        WorkPlan<String> plan = readPlan("partial-unknown", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.UNKNOWN, null,
                new IllegalStateException("outcome unavailable"))));

        assertEquals(result.getStatus(), WorkResult.Status.PARTIALLY_SUCCEEDED);
    }


    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testScraperContextRejectsNullWorkCapability() {
        ScraperContext context = new ScraperContext();
        context.setExecutionOwner(new ExecutionOwner("runtime", "session", 1));
        context.setExecutionWorkAccess(null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testScraperContextRequiresOwnerBeforeBindingWorkCapability() {
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(new ExecutionOwner("runtime", "session", 1));
        new ScraperContext().setExecutionWorkAccess(workAccess);
    }


    @Test(groups = {"unit", "execution"})
    public void testWorkExecutionPolicyAcceptsPositiveBoundedConcurrency() {
        WorkExecutionPolicy policy = new WorkExecutionPolicy(3, WorkFailurePolicy.FAIL_FAST);

        assertEquals(policy.getMaxConcurrentPartitions(), 3);
        assertEquals(policy.getFailurePolicy(), WorkFailurePolicy.FAIL_FAST);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkPartitionAllowsEmptyOpaquePayload() {
        WorkPartition<String> partition = new WorkPartition<>("p1", "");

        assertEquals(partition.getPartitionId(), "p1");
        assertEquals(partition.getPayload(), "");
    }

    @Test(groups = {"unit", "execution"})
    public void testPartitionOutcomeAllowsUnknownWithoutFailureDetail() {
        PartitionOutcome<String> outcome =
            new PartitionOutcome<>("p1", PartitionOutcome.Status.UNKNOWN, null, null);

        assertEquals(outcome.getStatus(), PartitionOutcome.Status.UNKNOWN);
        assertNull(outcome.getFailure());
        assertNull(outcome.getResult());
    }


    @Test(groups = {"unit", "execution"})
    public void testWorkResultTakesImmutableOutcomeSnapshot() {
        WorkPlan<String> plan = readPlan("snapshot",
            Collections.singletonList(new WorkPartition<>("p1", "range-1")));
        List<PartitionOutcome<String>> outcomes = new ArrayList<>();
        outcomes.add(new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "done", null));

        WorkResult<String> result = new WorkResult<>(plan, outcomes);
        outcomes.clear();

        assertEquals(result.getOutcomes().size(), 1);
        assertEquals(result.getOutcomes().get(0).getResult(), "done");
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkSemanticsSeparatesReadConsistencyFromWriteBoundary() {
        WorkSemantics read = WorkSemantics.read(WorkSemantics.ReadConsistency.SNAPSHOT_REQUIRED);
        WorkSemantics write = WorkSemantics.write(WorkSemantics.WriteTransactionBoundary.PER_PARTITION);

        assertEquals(read.getKind(), WorkSemantics.Kind.READ);
        assertEquals(read.getReadConsistency(), WorkSemantics.ReadConsistency.SNAPSHOT_REQUIRED);
        assertEquals(write.getKind(), WorkSemantics.Kind.WRITE);
        assertEquals(write.getWriteTransactionBoundary(), WorkSemantics.WriteTransactionBoundary.PER_PARTITION);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkAdmissionLimitsComputesEffectiveConcurrency() {
        WorkAdmissionLimits limits = new WorkAdmissionLimits(3, 8, 4, 6, 3);
        WorkPlan<String> plan = readPlan("bounded", Arrays.asList(
            new WorkPartition<>("p1", "one"), new WorkPartition<>("p2", "two")));
        WorkExecutionPolicy policy = new WorkExecutionPolicy(8, WorkFailurePolicy.CONTINUE);

        assertEquals(limits.validateAdmission(plan, policy, 0, 0), 3);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkAdmissionLimitsRejectsOversizedPlanAtomically() {
        WorkAdmissionLimits limits = new WorkAdmissionLimits(2, 8, 4, 6, 3);
        WorkPlan<String> plan = readPlan("too-large", Arrays.asList(
            new WorkPartition<>("p1", "one"), new WorkPartition<>("p2", "two"),
            new WorkPartition<>("p3", "three")));

        try {
            limits.validateAdmission(plan, new WorkExecutionPolicy(2, WorkFailurePolicy.FAIL_FAST), 0, 0);
            fail("Expected the oversized plan to be rejected before any partition starts");
        } catch (WorkAdmissionException expected) {
            assertEquals(expected.getReason(), WorkAdmissionException.Reason.PLAN_LIMIT);
            assertEquals(expected.getRequestedPartitions(), 3);
            assertEquals(expected.getAvailableCapacity(), 2);
        }
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkAdmissionLimitsRejectsRuntimeCapacityExhaustion() {
        WorkAdmissionLimits limits = new WorkAdmissionLimits(3, 8, 4, 6, 3);
        WorkPlan<String> plan = readPlan("runtime-full", Arrays.asList(
            new WorkPartition<>("p1", "one"), new WorkPartition<>("p2", "two")));

        try {
            limits.validateAdmission(plan, new WorkExecutionPolicy(2, WorkFailurePolicy.CONTINUE), 7, 0);
            fail("Expected runtime capacity rejection");
        } catch (WorkAdmissionException expected) {
            assertEquals(expected.getReason(), WorkAdmissionException.Reason.RUNTIME_CAPACITY);
            assertEquals(expected.getAvailableCapacity(), 1);
        }
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkAdmissionLimitsRejectsSessionCapacityExhaustion() {
        WorkAdmissionLimits limits = new WorkAdmissionLimits(3, 8, 4, 6, 3);
        WorkPlan<String> plan = readPlan("session-full", Arrays.asList(
            new WorkPartition<>("p1", "one"), new WorkPartition<>("p2", "two")));

        try {
            limits.validateAdmission(plan, new WorkExecutionPolicy(2, WorkFailurePolicy.CONTINUE), 0, 3);
            fail("Expected session capacity rejection");
        } catch (WorkAdmissionException expected) {
            assertEquals(expected.getReason(), WorkAdmissionException.Reason.SESSION_CAPACITY);
            assertEquals(expected.getAvailableCapacity(), 1);
        }
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkAdmissionLimitsRejectsInconsistentConfiguration() {
        new WorkAdmissionLimits(4, 8, 3, 6, 2);
    }

    @Test(groups = {"unit", "execution"})
    public void testExecutionContextTokenPropagatesOwnerBoundWorkCapability() throws Exception {
        ExecutionOwner owner = new ExecutionOwner("runtime", "session", 1);
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(owner);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        ExecutionWorkAccess workAccess = Mockito.mock(ExecutionWorkAccess.class);
        Mockito.when(workAccess.getOwner()).thenReturn(owner);
        ExecutionContextToken token = ExecutionContextToken.of(owner, deadline, null, workAccess, admission,
            ImmutableExecutionInputs.empty());

        try (ChildExecutionScope scope = token.install()) {
            assertSame(scope.getContext().getExecutionWorkAccess(), workAccess);
            assertSame(ExecutionContextToken.capture().getWorkAccess(), workAccess);
        } finally {
            admission.closeAdmission();
        }
        assertTrue(admission.awaitQuiescence(Duration.ofSeconds(1)));
    }

    /** Creates a best-effort read plan for contract tests. */
    private <P> WorkPlan<P> readPlan(final String planId, final List<WorkPartition<P>> partitions) {
        return new WorkPlan<>(planId, WorkSemantics.read(WorkSemantics.ReadConsistency.BEST_EFFORT), partitions);
    }

    /** Creates an independently committed write plan for contract tests. */
    private <P> WorkPlan<P> writePlan(final String planId, final List<WorkPartition<P>> partitions) {
        return new WorkPlan<>(planId, WorkSemantics.write(WorkSemantics.WriteTransactionBoundary.PER_PARTITION), partitions);
    }

    private void assertUnsupportedOperation(Runnable action) {
        try {
            action.run();
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // Expected: the public collection view is immutable.
        }
    }
}
