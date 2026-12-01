# feature/core-execution-spi — concept extract

## webharvest-core/src/main/java/org/webharvest/runtime/execution/WorkPlan.java

```java
/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable finite plan of uniquely identified partitions. */
public final class WorkPlan<P> {

    private final String planId;
    private final List<WorkPartition<P>> partitions;

    public WorkPlan(String planId, List<WorkPartition<P>> partitions) {
        if (planId == null || planId.trim().isEmpty()) {
            throw new IllegalArgumentException("Plan ID cannot be null or empty");
        }
        Objects.requireNonNull(partitions, "Partitions cannot be null");
        if (partitions.isEmpty()) {
            throw new IllegalArgumentException("A work plan must contain at least one partition");
        }

        List<WorkPartition<P>> snapshot = List.copyOf(partitions);
        Set<String> ids = new HashSet<>();
        for (WorkPartition<P> partition : snapshot) {
            Objects.requireNonNull(partition, "A work partition cannot be null");
            if (!ids.add(partition.getPartitionId())) {
                throw new IllegalArgumentException(
                    "Duplicate partition ID in work plan: " + partition.getPartitionId());
            }
        }
        this.planId = planId;
        this.partitions = snapshot;
    }

    public String getPlanId() {
        return planId;
    }

    public List<WorkPartition<P>> getPartitions() {
        return partitions;
    }

    public int getPartitionCount() {
        return partitions.size();
    }
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/execution/WorkPartition.java

```java
/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/** Immutable identity and adapter-owned input for one logical unit of work. */
public final class WorkPartition<P> {

    private final String partitionId;
    private final P payload;

    public WorkPartition(String partitionId, P payload) {
        if (partitionId == null || partitionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Partition ID cannot be null or empty");
        }
        this.partitionId = partitionId;
        this.payload = Objects.requireNonNull(payload, "Partition payload cannot be null");
    }

    public String getPartitionId() {
        return partitionId;
    }

    /**
     * Returns the adapter-owned payload.
     *
     * <p>The caller must supply an immutable payload or otherwise guarantee that
     * it is not mutated while the plan is executing. Core does not deep-copy it.</p>
     */
    public P getPayload() {
        return payload;
    }
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/execution/WorkExecution.java

```java
/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.concurrent.CompletionStage;

/** Handle for an admitted plan; cancellation request is distinct from worker exit. */
public interface WorkExecution<R> {

    /**
     * Requests cancellation of this plan.
     *
     * @return true if this call initiated cancellation; false if already terminal or cancelling
     */
    boolean requestCancellation();

    /**
     * Returns the admitted concurrency ceiling after runtime/session limits are applied.
     * The number of workers actively running may be lower at any moment.
     */
    int getEffectiveMaxConcurrentPartitions();

    /**
     * Completes only after every admitted worker has exited or queued work has
     * been positively removed before start. It does not mean resource close succeeded.
     */
    CompletionStage<WorkResult<R>> completion();
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/execution/PartitionContext.java

```java
/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ExecutionOwner;

/**
 * Worker-scoped immutable execution metadata and cancellation/resource capabilities.
 */
public interface PartitionContext {

    /** Returns the stable plan identifier. */
    String getPlanId();

    /** Returns the stable partition identifier, distinct from the session owner. */
    String getPartitionId();

    /** Returns the canonical session owner shared by all partitions of this plan. */
    ExecutionOwner getOwner();

    /**
     * Returns the owner-bound resource facade shared by partitions of this execution.
     *
     * <p>Concurrent partitions may call this facade concurrently; implementations used
     * for partition execution must support concurrent calls. Adapters must use unique
     * resource IDs. Use operation resources for partition-local lifetimes. Session
     * resources are owner-scoped and may be shared across partitions; an individual
     * partition must not treat them as partition-local or close them on its own exit.</p>
     */
    ExecutionResourceAccess getResourceAccess();

    /** Returns whether cancellation or fail-fast termination has been requested. */
    boolean isCancellationRequested();

    /**
     * Checks cooperative cancellation.
     *
     * @throws InterruptedException when cancellation has been requested or the worker interrupted
     */
    void throwIfCancellationRequested() throws InterruptedException;
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/execution/WorkResult.java

```java
/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.List;
import java.util.Objects;

/**
 * Immutable aggregate of exactly one terminal outcome per partition, in original plan order.
 * The aggregate status does not imply a transaction spanning multiple partitions.
 */
public final class WorkResult<R> {

    public enum Status {
        SUCCEEDED,
        PARTIALLY_SUCCEEDED,
        FAILED,
        CANCELLED
    }

    private final String planId;
    private final Status status;
    private final List<PartitionOutcome<R>> outcomes;

    /**
     * Creates a result whose outcomes must exactly match the plan's partition IDs and order.
     *
     * @param plan the immutable plan that was admitted
     * @param outcomes exactly one terminal outcome for each plan partition, in plan order
     */
    public WorkResult(WorkPlan<?> plan, List<PartitionOutcome<R>> outcomes) {
        Objects.requireNonNull(plan, "Work plan cannot be null");
        Objects.requireNonNull(outcomes, "Partition outcomes cannot be null");
        if (outcomes.size() != plan.getPartitionCount()) {
            throw new IllegalArgumentException(
                "Expected " + plan.getPartitionCount() + " partition outcomes but received " + outcomes.size());
        }

        List<PartitionOutcome<R>> snapshot = List.copyOf(outcomes);
        boolean succeeded = false;
        boolean unsuccessful = false;
        boolean failed = false;
        for (int i = 0; i < snapshot.size(); i++) {
            PartitionOutcome<R> outcome = Objects.requireNonNull(snapshot.get(i), "Partition outcome cannot be null");
            String expectedPartitionId = plan.getPartitions().get(i).getPartitionId();
            if (!expectedPartitionId.equals(outcome.getPartitionId())) {
                throw new IllegalArgumentException(
                    "Outcome at index " + i + " must match plan partition " + expectedPartitionId
                        + " but was " + outcome.getPartitionId());
            }
            if (outcome.getStatus() == PartitionOutcome.Status.SUCCEEDED) {
                succeeded = true;
            } else {
                unsuccessful = true;
                failed |= outcome.getStatus() == PartitionOutcome.Status.FAILED
                    || outcome.getStatus() == PartitionOutcome.Status.UNKNOWN;
            }
        }
        if (succeeded && unsuccessful) {
            status = Status.PARTIALLY_SUCCEEDED;
        } else if (succeeded) {
            status = Status.SUCCEEDED;
        } else if (failed) {
            status = Status.FAILED;
        } else {
            status = Status.CANCELLED;
        }
        this.planId = plan.getPlanId();
        this.outcomes = snapshot;
    }

    public String getPlanId() {
        return planId;
    }

    public Status getStatus() {
        return status;
    }

    public List<PartitionOutcome<R>> getOutcomes() {
        return outcomes;
    }
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/execution/WorkExecutionPolicy.java

```java
/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/** Caller-requested execution constraints; runtime limits may only reduce concurrency. */
public final class WorkExecutionPolicy {

    private final int maxConcurrentPartitions;
    private final WorkFailurePolicy failurePolicy;

    public WorkExecutionPolicy(int maxConcurrentPartitions, WorkFailurePolicy failurePolicy) {
        if (maxConcurrentPartitions < 1) {
            throw new IllegalArgumentException("Maximum concurrent partitions must be positive");
        }
        this.maxConcurrentPartitions = maxConcurrentPartitions;
        this.failurePolicy = Objects.requireNonNull(failurePolicy, "Failure policy cannot be null");
    }

    public int getMaxConcurrentPartitions() {
        return maxConcurrentPartitions;
    }

    public WorkFailurePolicy getFailurePolicy() {
        return failurePolicy;
    }
}
```

## webharvest-core/src/test/java/org/webharvest/runtime/execution/WorkExecutionContractTest.java

```java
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
        new WorkExecutionPolicy(0, WorkFailurePolicy.CONTINUE);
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

...
```
