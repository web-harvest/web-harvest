/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import org.mockito.Mockito;
import org.testng.annotations.Test;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.session.ExecutionOwner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.testng.Assert.*;

/** Deterministic tests for immutable work descriptors and public execution contracts. */
public class WorkExecutionContractTest {

    private static WorkSemantics readSemantics() {
        return WorkSemantics.read(WorkSemantics.ReadConsistency.BEST_EFFORT);
    }

    private static WorkExecutionPolicy boundedPolicy(int maxConcurrent, WorkFailurePolicy failurePolicy) {
        return new WorkExecutionPolicy(maxConcurrent, failurePolicy, readSemantics());
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkPlanTakesImmutableSnapshotAndPreservesPartitionOrder() {
        List<WorkPartition<String>> partitions = new ArrayList<>(Arrays.asList(
            new WorkPartition<>("north", "range-1"),
            new WorkPartition<>("south", "range-2")));

        WorkPlan<String> plan = new WorkPlan<>("read-1", partitions);
        partitions.clear();

        assertEquals(plan.getPlanId(), "read-1");
        assertEquals(plan.getPartitionCount(), 2);
        assertEquals(plan.getPartitions().get(0).getPartitionId(), "north");
        assertEquals(plan.getPartitions().get(1).getPartitionId(), "south");
        assertUnsupportedOperation(() -> plan.getPartitions().clear());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsDuplicatePartitionIds() {
        new WorkPlan<>("duplicate", Arrays.asList(
            new WorkPartition<>("same", "first"),
            new WorkPartition<>("same", "second")));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsEmptyPartitionList() {
        new WorkPlan<>("empty", Collections.emptyList());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkExecutionPolicyRejectsUnboundedOrInvalidConcurrency() {
        boundedPolicy(0, WorkFailurePolicy.CONTINUE);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsPartialSuccessWithoutImplyingAtomicity() {
        WorkPlan<String> plan = new WorkPlan<>("write-1", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2"),
            new WorkPartition<>("p3", "range-3")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "written-1", null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.FAILED, null,
                new IllegalStateException("partition failed")),
            new PartitionOutcome<>("p3", PartitionOutcome.Status.NOT_STARTED, null, null)));

        assertEquals(result.getPlanId(), "write-1");
        assertEquals(result.getStatus(), WorkResult.Status.PARTIALLY_SUCCEEDED);
        assertEquals(result.getOutcomes().size(), 3);
        assertEquals(result.getOutcomes().get(0).getResult(), "written-1");
        assertEquals(result.getOutcomes().get(1).getStatus(), PartitionOutcome.Status.FAILED);
        assertEquals(result.getOutcomes().get(2).getStatus(), PartitionOutcome.Status.NOT_STARTED);
        assertUnsupportedOperation(() -> result.getOutcomes().clear());
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsDuplicatePartitionOutcomes() {
        WorkPlan<String> plan = new WorkPlan<>("duplicate", Arrays.asList(
            new WorkPartition<>("same", "first"),
            new WorkPartition<>("other", "second")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("same", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("same", PartitionOutcome.Status.SUCCEEDED, "two", null)));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsMissingPartitionOutcome() {
        WorkPlan<String> plan = new WorkPlan<>("missing", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        new WorkResult<>(plan, Collections.singletonList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null)));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsForeignPartitionOutcome() {
        WorkPlan<String> plan = new WorkPlan<>("foreign", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("foreign", PartitionOutcome.Status.SUCCEEDED, "two", null)));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsReorderedPartitionOutcomes() {
        WorkPlan<String> plan = new WorkPlan<>("reordered", Arrays.asList(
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
        WorkPlan<String> plan = new WorkPlan<>("cancelled", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.CANCELLED, null, null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.NOT_STARTED, null, null)));

        assertEquals(result.getStatus(), WorkResult.Status.CANCELLED);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsFailureWhenAllPartitionsFail() {
        WorkPlan<String> plan = new WorkPlan<>("failed", Collections.singletonList(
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
        new WorkPlan<>(null, Collections.singletonList(new WorkPartition<>("p1", "payload")));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkPlanRejectsBlankIdentifier() {
        new WorkPlan<>("  ", Collections.singletonList(new WorkPartition<>("p1", "payload")));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkPlanRejectsNullPartitionList() {
        new WorkPlan<String>("plan", null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkPlanRejectsNullPartitionEntry() {
        new WorkPlan<String>("plan", Collections.singletonList(null));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkExecutionPolicyRejectsNullFailurePolicy() {
        new WorkExecutionPolicy(1, null, readSemantics());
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
        WorkPlan<String> plan = new WorkPlan<>("plan",
            Collections.singletonList(new WorkPartition<>("p1", "payload")));
        new WorkResult<String>(plan, null);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = NullPointerException.class)
    public void testWorkResultRejectsNullOutcomeEntry() {
        WorkPlan<String> plan = new WorkPlan<>("plan",
            Collections.singletonList(new WorkPartition<>("p1", "payload")));
        new WorkResult<String>(plan, Collections.singletonList(null));
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkResultRejectsTooManyOutcomes() {
        WorkPlan<String> plan = new WorkPlan<>("plan",
            Collections.singletonList(new WorkPartition<>("p1", "payload")));
        new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("extra", PartitionOutcome.Status.SUCCEEDED, "two", null)));
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsSuccessWhenAllPartitionsSucceed() {
        WorkPlan<String> plan = new WorkPlan<>("success", Arrays.asList(
            new WorkPartition<>("p1", "range-1"),
            new WorkPartition<>("p2", "range-2")));
        WorkResult<String> result = new WorkResult<>(plan, Arrays.asList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "one", null),
            new PartitionOutcome<>("p2", PartitionOutcome.Status.SUCCEEDED, "two", null)));

        assertEquals(result.getStatus(), WorkResult.Status.SUCCEEDED);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultTreatsUnknownOutcomeAsFailure() {
        WorkPlan<String> plan = new WorkPlan<>("unknown", Collections.singletonList(
            new WorkPartition<>("p1", "range-1")));
        WorkResult<String> result = new WorkResult<>(plan, Collections.singletonList(
            new PartitionOutcome<>("p1", PartitionOutcome.Status.UNKNOWN, null,
                new IllegalStateException("outcome unavailable"))));

        assertEquals(result.getStatus(), WorkResult.Status.FAILED);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkResultReportsPartialSuccessWithUnknownOutcome() {
        WorkPlan<String> plan = new WorkPlan<>("partial-unknown", Arrays.asList(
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
        WorkExecutionPolicy policy = boundedPolicy(3, WorkFailurePolicy.FAIL_FAST);

        assertEquals(policy.getMaxConcurrentPartitions(), 3);
        assertEquals(policy.getFailurePolicy(), WorkFailurePolicy.FAIL_FAST);
        assertEquals(policy.getSemantics().getKind(), WorkSemantics.Kind.READ);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkSemanticsFactoriesRejectMixedFields() {
        try {
            WorkSemantics.read(null);
            fail("Expected null read consistency to fail");
        } catch (NullPointerException expected) {
            // Expected.
        }
        WorkSemantics write = WorkSemantics.write(WorkSemantics.WriteTransactionBoundary.PER_PARTITION);
        assertEquals(write.getKind(), WorkSemantics.Kind.WRITE);
        assertEquals(write.getWriteTransactionBoundary(), WorkSemantics.WriteTransactionBoundary.PER_PARTITION);
    }

    @Test(groups = {"unit", "execution"}, expectedExceptions = IllegalArgumentException.class)
    public void testWorkExecutionPolicyRejectsNullSemantics() {
        new WorkExecutionPolicy(1, WorkFailurePolicy.CONTINUE, null);
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkAdmissionLimitsRejectOversizedPlan() {
        WorkAdmissionLimits limits = new WorkAdmissionLimits(2, 10, 5, 4);
        try {
            limits.validateAndEffectiveConcurrency(3, 0, 0, 2);
            fail("Expected admission rejection for oversized plan");
        } catch (WorkAdmissionException expected) {
            // Expected.
        }
    }

    @Test(groups = {"unit", "execution"})
    public void testWorkAdmissionLimitsComputeEffectiveConcurrency() {
        WorkAdmissionLimits limits = new WorkAdmissionLimits(8, 20, 10, 2);
        int effective = limits.validateAndEffectiveConcurrency(5, 3, 2, 4);
        assertEquals(effective, 2);
        effective = limits.validateAndEffectiveConcurrency(1, 0, 0, 1);
        assertEquals(effective, 1);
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
        WorkPlan<String> plan = new WorkPlan<>("snapshot",
            Collections.singletonList(new WorkPartition<>("p1", "range-1")));
        List<PartitionOutcome<String>> outcomes = new ArrayList<>();
        outcomes.add(new PartitionOutcome<>("p1", PartitionOutcome.Status.SUCCEEDED, "done", null));

        WorkResult<String> result = new WorkResult<>(plan, outcomes);
        outcomes.clear();

        assertEquals(result.getOutcomes().size(), 1);
        assertEquals(result.getOutcomes().get(0).getResult(), "done");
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
