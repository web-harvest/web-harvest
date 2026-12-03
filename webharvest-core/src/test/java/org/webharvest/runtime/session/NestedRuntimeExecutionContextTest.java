/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import org.testng.annotations.Test;
import org.webharvest.runtime.ScraperContext;

import static org.testng.Assert.*;

/**
 * Same-worker isolation tests for nested runtime execution scopes.
 */
public class NestedRuntimeExecutionContextTest {

    @Test
    public void nestedRuntimeTokensRemainIsolatedWhenOuterAdmissionCloses() {
        ExecutionOwner ownerA = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionOwner ownerB = new ExecutionOwner("runtime-b", "session-b", 1L);
        ExecutionDeadline deadlineA = ExecutionDeadline.unbounded(ownerA);
        ExecutionDeadline deadlineB = ExecutionDeadline.unbounded(ownerB);
        ChildExecutionAdmission admissionA = new ChildExecutionAdmission(ownerA);
        ChildExecutionAdmission admissionB = new ChildExecutionAdmission(ownerB);

        ExecutionContextToken tokenA;
        ExecutionContextToken tokenB;

        try (ActiveExecutionCapture captureA = ActiveExecutionCapture.install(
                ownerA, deadlineA, null, admissionA, null, null, null)) {
            tokenA = ExecutionContextToken.capture();

            try (ActiveExecutionCapture captureB = ActiveExecutionCapture.install(
                    ownerB, deadlineB, null, admissionB, null, null, null)) {
                tokenB = ExecutionContextToken.capture();
            }

            tokenA.run(scopeA -> {
                ScraperContext contextA = scopeA.getContext();
                assertEquals(contextA.getExecutionOwner(), ownerA);
                assertSame(contextA.getExecutionDeadline(), deadlineA);

                // Closing A's admission must not affect a nested operation owned by B.
                admissionA.closeAdmission();

                tokenB.run(scopeB -> {
                    ScraperContext contextB = scopeB.getContext();
                    assertEquals(contextB.getExecutionOwner(), ownerB);
                    assertSame(contextB.getExecutionDeadline(), deadlineB);
                    assertNotSame(contextA, contextB,
                        "Nested runtimes must never share mutable ScraperContext instances");
                    assertTrue(admissionB.isAdmissionOpen(),
                        "Closing runtime A must not close runtime B admission");
                    contextB.setLocalVar("owner", "runtime-b");
                    assertEquals(contextB.getVar("owner").toString(), "runtime-b");
                });

                assertEquals(contextA.getExecutionOwner(), ownerA,
                    "Returning from B must restore A's active execution scope");
                assertSame(ChildExecutionScope.current(), scopeA,
                    "Returning from B must restore A as the innermost child scope");
            });
        }

        assertEquals(admissionA.getActiveLeaseCount(), 0);
        assertEquals(admissionB.getActiveLeaseCount(), 0);
        assertTrue(admissionB.isAdmissionOpen(),
            "Runtime B remains independently admissible after runtime A retires");
    }
}
