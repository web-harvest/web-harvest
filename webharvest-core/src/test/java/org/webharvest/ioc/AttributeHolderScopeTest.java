/*
 Copyright (c) 2006-2025 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.ioc;

import static org.testng.AssertJUnit.assertEquals;
import static org.testng.AssertJUnit.assertSame;
import static org.testng.AssertJUnit.fail;

import static org.mockito.Mockito.*;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.inject.OutOfScopeException;

public class AttributeHolderScopeTest {

    private AttributeHolderScope<AttributeHolder> scope;
    private AttributeHolder mockHolder;
    private AttributeHolder mockOtherHolder;

    @BeforeMethod
    public void setUp() {
        mockHolder = mock(AttributeHolder.class);
        mockOtherHolder = mock(AttributeHolder.class);
        this.scope = new AttributeHolderScope<AttributeHolder>();
    }

    @AfterMethod
    public void tearDown() {
        this.scope = null;
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void cannotEnterWithNullHolder() {
        scope.enter(null);
    }

    @Test(expectedExceptions = OutOfScopeException.class)
    public void cannotExitWhenNotInScope() {
        scope.exit();
    }

    @Test(expectedExceptions = OutOfScopeException.class)
    public void cannotGetHolderWhenNotInScope() {
        scope.get();
    }

    @Test
    public void enterScopeOnce() {
        scope.enter(mockHolder);
        assertSame("Unexpected scope's attribute holder", mockHolder, scope.get());
        scope.exit();
    }

    @Test
    public void supportsNestedScopes() {
        scope.enter(mockHolder);
        assertSame("Unexpected scope's attribute holder", mockHolder, scope.get());
        scope.enter(mockOtherHolder);
        assertSame("Unexpected scope's attribute holder", mockOtherHolder, scope.get());
        scope.exit();
        assertSame("Unexpected scope's attribute holder", mockHolder, scope.get());
        scope.exit();
    }

    @Test
    public void removesThreadLocalStackAfterOuterScopeExits() throws Exception {
        scope.enter(mockHolder);
        scope.exit();

        java.lang.reflect.Field holderField =
                AttributeHolderScope.class.getDeclaredField("holder");
        holderField.setAccessible(true);
        ThreadLocal<?> threadLocal = (ThreadLocal<?>) holderField.get(scope);
        assertSame("Empty scope stack must be removed from the current thread", null, threadLocal.get());
    }

    @Test
    public void snapshotCanBeInstalledOnWorkerAndRestoresWorkerScope() throws Exception {
        scope.enter(mockHolder);
        scope.enter(mockOtherHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot snapshot = scope.capture();
        scope.exit();
        scope.exit();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> result = executor.submit(() -> {
                scope.enter(mockHolder);
                try (AttributeHolderScope<AttributeHolder>.ScopeInstallation ignored =
                        scope.install(snapshot)) {
                    assertSame(mockOtherHolder, scope.get());
                    scope.exit();
                    assertSame(mockHolder, scope.get());
                }
                assertSame(mockHolder, scope.get());
                scope.exit();
                return null;
            });
            result.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void nestedInstallationsRestoreInLifoOrder() {
        scope.enter(mockHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot outerSnapshot = scope.capture();
        scope.enter(mockOtherHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot innerSnapshot = scope.capture();
        scope.exit();
        scope.exit();

        try (AttributeHolderScope<AttributeHolder>.ScopeInstallation outer = scope.install(outerSnapshot)) {
            assertSame(mockHolder, scope.get());
            try (AttributeHolderScope<AttributeHolder>.ScopeInstallation inner = scope.install(innerSnapshot)) {
                assertSame(mockOtherHolder, scope.get());
            }
            assertSame(mockHolder, scope.get());
        }
    }

    @Test
    public void installationRestoresThreadLocalAfterFailure() throws Exception {
        scope.enter(mockHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot snapshot = scope.capture();
        scope.exit();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> result = executor.submit(() -> {
                try {
                    try (AttributeHolderScope<AttributeHolder>.ScopeInstallation ignored = scope.install(snapshot)) {
                        assertSame(mockHolder, scope.get());
                        throw new IllegalStateException("expected");
                    }
                } catch (IllegalStateException expected) {
                    assertEquals("expected", expected.getMessage());
                }
                try {
                    scope.get();
                    fail("Worker scope leaked after installation close");
                } catch (OutOfScopeException expected) {
                    // Expected: installation cleanup removed the worker ThreadLocal.
                }
                return null;
            });
            result.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void installationMustCloseInLifoOrder() {
        scope.enter(mockHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot snapshot = scope.capture();
        scope.exit();

        AttributeHolderScope<AttributeHolder>.ScopeInstallation outer = scope.install(snapshot);
        AttributeHolderScope<AttributeHolder>.ScopeInstallation inner = scope.install(snapshot);
        try {
            outer.close();
            fail("Out-of-order close must be rejected");
        } catch (IllegalStateException expected) {
            // Expected: the inner installation is still active.
        }
        inner.close();
        outer.close();
    }


    @Test
    public void installationRestoresPreviousScopeEvenWhenInstalledPathIsExited() {
        scope.enter(mockHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot snapshot = scope.capture();
        scope.exit();

        try (AttributeHolderScope<AttributeHolder>.ScopeInstallation ignored = scope.install(snapshot)) {
            scope.exit();
            try {
                scope.get();
                fail("The installed scope should be empty after its final exit");
            } catch (OutOfScopeException expected) {
                // Expected while the captured scope path has been exited.
            }
        }

        try {
            scope.get();
            fail("No previous worker scope should remain");
        } catch (OutOfScopeException expected) {
            // Expected: installation restored the prior empty worker state.
        }
    }


    @Test
    public void snapshotCannotBeInstalledIntoAnotherScopeInstance() {
        scope.enter(mockHolder);
        AttributeHolderScope<AttributeHolder>.ScopeSnapshot snapshot = scope.capture();
        scope.exit();

        AttributeHolderScope<AttributeHolder> otherScope =
                new AttributeHolderScope<AttributeHolder>();
        try {
            otherScope.install(snapshot);
            fail("A snapshot must only be installed by its originating scope");
        } catch (IllegalArgumentException expected) {
            // Expected: snapshots are bound to their originating scope instance.
        }
    }

}
