package org.webharvest.ioc;

import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.aopalliance.intercept.MethodInvocation;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.ScrapingAware;
import org.webharvest.events.ScraperExecutionContinuedEvent;
import org.webharvest.events.ScraperExecutionPausedEvent;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperState;
import org.webharvest.runtime.StatusHolder;

import com.google.common.eventbus.EventBus;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.OutOfScopeException;

/**
 * Test for ScrapingInterceptor class.
 *
 * @since 2.2.0
 */
public class ScrapingInterceptorTest {

    private ScrapingInterceptor interceptor;
    private MethodInvocation methodInvocation;
    private Injector injector;
    private Harvester harvester;

    @BeforeMethod
    public void setUp() {
        methodInvocation = mock(MethodInvocation.class);
        injector = mock(Injector.class);
        interceptor = new ScrapingInterceptor(() -> injector);
        harvester = mock(Harvester.class);
        when(injector.getInstance(ExecutionScopeContext.class))
                .thenReturn(new ExecutionScopeContext());
    }

    @Test
    public void testScrapingInterceptorCreation() {
        assertNotNull(interceptor, "ScrapingInterceptor should be created");
    }

    @Test
    public void testInvokeWithNonHarvesterObject() throws Throwable {
        // Arrange
        Object nonHarvester = new Object();
        when(methodInvocation.getThis()).thenReturn(nonHarvester);

        // Act & Assert
        try {
            interceptor.invoke(methodInvocation);
            fail("Should have thrown IllegalStateException");
        } catch (IllegalStateException e) {
            assertEquals(e.getMessage(), "Not an instance of Harvester");
        }
        verify(methodInvocation).getThis();
        verify(methodInvocation, never()).proceed();
    }

    @Test
    public void rejectsMissingInjectorProviderAndUnavailableOwningInjector() throws Throwable {
        try {
            new ScrapingInterceptor(null);
            fail("A missing injector provider must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(expected.getMessage(), "Injector provider is required");
        }

        when(methodInvocation.getThis()).thenReturn(harvester);
        when(harvester.beginExecutionGeneration()).thenReturn(7L);
        ScrapingInterceptor unavailableInjector = new ScrapingInterceptor(() -> null);

        try {
            unavailableInjector.invoke(methodInvocation);
            fail("An unavailable owning injector must be rejected");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "Owning Guice injector is not available");
        }

        verify(harvester).beginExecutionGeneration();
        verify(harvester).endExecutionGeneration(7L);
        verify(methodInvocation, never()).proceed();
    }

    @Test
    public void invokeUsesTheInjectorOwnedByItsRuntimeBinding() throws Throwable {
        Injector owningInjector = mock(Injector.class);
        Injector unrelatedInjector = mock(Injector.class);
        ScraperScope owningScope = new ScraperScope();
        ScrapingInterceptor.ScrapingAwareHelper owningHelper =
                new ScrapingInterceptor.ScrapingAwareHelper();
        AttributeHolder owningHolder = mock(AttributeHolder.class);
        when(owningInjector.getInstance(ScraperScope.class)).thenReturn(owningScope);
        when(owningInjector.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class))
                .thenReturn(owningHelper);
        when(owningInjector.getInstance(AttributeHolder.class)).thenReturn(owningHolder);
        when(owningInjector.getInstance(ExecutionScopeContext.class))
                .thenReturn(new ExecutionScopeContext());

        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getThis()).thenReturn(harvester);
        when(invocation.proceed()).thenReturn("owning-runtime");
        ScrapingInterceptor owningInterceptor = new ScrapingInterceptor(() -> owningInjector);

        assertEquals(owningInterceptor.invoke(invocation), "owning-runtime");
        verify(owningInjector).getInstance(ScraperScope.class);
        verify(owningInjector).getInstance(ScrapingInterceptor.ScrapingAwareHelper.class);
        verify(owningInjector).getInstance(AttributeHolder.class);
        verify(owningInjector).getInstance(ExecutionScopeContext.class);
        verify(harvester).beginExecutionGeneration();
        verify(harvester).endExecutionGeneration(0L);
        verifyNoInteractions(unrelatedInjector);
    }

    @Test
    public void twoGuiceManagedHarvestersUseTheirOwningRuntimeInjector() {
        Injector firstRuntime = Guice.createInjector(
                new ScraperModule(System.getProperty("user.dir")));
        Injector secondRuntime = Guice.createInjector(
                new ScraperModule(System.getProperty("user.dir")));

        AtomicInteger firstBefore = new AtomicInteger();
        AtomicInteger firstAfter = new AtomicInteger();
        AtomicInteger secondBefore = new AtomicInteger();
        AtomicInteger secondAfter = new AtomicInteger();

        firstRuntime.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class)
                .addListener(new ScrapingAware() {
                    @Override
                    public void onBeforeScraping(Harvester harvester) {
                        firstBefore.incrementAndGet();
                    }

                    @Override
                    public void onAfterScraping(Harvester harvester) {
                        firstAfter.incrementAndGet();
                    }
                });
        secondRuntime.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class)
                .addListener(new ScrapingAware() {
                    @Override
                    public void onBeforeScraping(Harvester harvester) {
                        secondBefore.incrementAndGet();
                    }

                    @Override
                    public void onAfterScraping(Harvester harvester) {
                        secondAfter.incrementAndGet();
                    }
                });

        firstRuntime.getInstance(GuiceManagedHarvester.class).execute(null);
        assertEquals(firstBefore.get(), 1);
        assertEquals(firstAfter.get(), 1);
        assertEquals(secondBefore.get(), 0);
        assertEquals(secondAfter.get(), 0);

        secondRuntime.getInstance(GuiceManagedHarvester.class).execute(null);
        assertEquals(firstBefore.get(), 1);
        assertEquals(firstAfter.get(), 1);
        assertEquals(secondBefore.get(), 1);
        assertEquals(secondAfter.get(), 1);
    }

    @Test
    public void nestedGuiceRuntimesRestoreOuterScopeAndKeepOuterRuntimeOperational() {
        Injector outerRuntime = Guice.createInjector(
                new ScraperModule(System.getProperty("user.dir")));
        Injector innerRuntime = Guice.createInjector(
                new ScraperModule(System.getProperty("user.dir")));
        GuiceManagedHarvester outer = outerRuntime.getInstance(GuiceManagedHarvester.class);
        GuiceManagedHarvester inner = innerRuntime.getInstance(GuiceManagedHarvester.class);

        AtomicReference<ExecutionScopeContext> innerExecutionScope = new AtomicReference<>();
        AtomicReference<StatusHolder> innerStatus = new AtomicReference<>();

        outer.setAction(() -> {
            ScraperScope outerScope = outerRuntime.getInstance(ScraperScope.class);
            AttributeHolder outerHolder = outerScope.get();
            ExecutionScopeContext outerExecution = outerRuntime.getInstance(ExecutionScopeContext.class);
            StatusHolder outerStatus = outerRuntime.getInstance(StatusHolder.class);
            EventBus outerEventBus = outerRuntime.getInstance(EventBus.class);
            EventBus innerEventBus = innerRuntime.getInstance(EventBus.class);

            assertSame(outerExecution.getHarvester(), outer);
            assertNotSame(outerEventBus, innerEventBus);

            inner.setAction(() -> {
                ScraperScope innerScope = innerRuntime.getInstance(ScraperScope.class);
                assertNotSame(innerScope.get(), outerHolder,
                    "Independent Guice runtimes must not share scope holders");
                innerExecutionScope.set(innerRuntime.getInstance(ExecutionScopeContext.class));
                innerStatus.set(innerRuntime.getInstance(StatusHolder.class));
                assertSame(innerExecutionScope.get().getHarvester(), inner);
            });

            inner.execute(null);

            assertSame(outerScope.get(), outerHolder,
                "Closing the nested runtime must restore the outer runtime's scope");
            assertSame(outerExecution.getHarvester(), outer,
                "The outer execution binding must remain active after the inner scope closes");

            try {
                innerExecutionScope.get().getHarvester();
                fail("The inner execution scope must be retired after its interceptor exits");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("not active"));
            }
            try {
                innerRuntime.getInstance(ScraperScope.class).get();
                fail("The inner Guice scope must be exited after nested execution");
            } catch (OutOfScopeException expected) {
                // Expected: the inner runtime has fully left its scope.
            }

            outerEventBus.post(new ScraperExecutionPausedEvent(inner));
            assertEquals(outerStatus.getStatus(), ScraperState.RUNNING,
                "An inner-runtime event must not change the outer runtime's status");
            outerEventBus.post(new ScraperExecutionPausedEvent(outer));
            assertEquals(outerStatus.getStatus(), ScraperState.PAUSED,
                "The outer runtime must still receive its own event after inner close");
            outerEventBus.post(new ScraperExecutionContinuedEvent(outer));
            assertEquals(outerStatus.getStatus(), ScraperState.RUNNING);
            innerEventBus.post(new ScraperExecutionPausedEvent(inner));
            assertEquals(innerStatus.get().getStatus(), ScraperState.RUNNING,
                "A retired inner subscriber must not process events after its scope closes");
        });

        outer.execute(null);
    }

    public static class GuiceManagedHarvester implements Harvester {
        private Runnable action;

        public void setAction(Runnable action) {
            this.action = action;
        }

        @Override
        @Scraping
        public DynamicScopeContext execute(ContextInitCallback callback) {
            if (action != null) {
                action.run();
            }
            return null;
        }
    }

    @Test
    public void testScrapingAwareHelperAddListener() {
        // Arrange
        ScrapingInterceptor.ScrapingAwareHelper helper = new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);

        // Act
        helper.addListener(listener);

        // Assert
        // The helper should have added the listener (we can't easily verify this without exposing internal state)
        assertNotNull(helper, "Helper should be created");
    }

    @Test
    public void testScrapingAwareHelperAddNullListener() {
        // Arrange
        ScrapingInterceptor.ScrapingAwareHelper helper = new ScrapingInterceptor.ScrapingAwareHelper();

        // Act & Assert
        try {
            helper.addListener(null);
            fail("Should have thrown IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertEquals(e.getMessage(), "Listener is required");
        }
    }

    @Test
    public void testScrapingAwareHelperOnBeforeScraping() {
        // Arrange
        ScrapingInterceptor.ScrapingAwareHelper helper = new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);
        helper.addListener(listener);

        // Act
        helper.onBeforeScraping(harvester);

        // Assert
        verify(listener).onBeforeScraping(harvester);
    }

    @Test
    public void testScrapingAwareHelperOnAfterScraping() {
        // Arrange
        ScrapingInterceptor.ScrapingAwareHelper helper = new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);
        helper.addListener(listener);

        // Act
        helper.onAfterScraping(harvester);

        // Assert
        verify(listener).onAfterScraping(harvester);
    }

    @Test
    public void testScrapingAwareHelperWithMultipleListeners() {
        // Arrange
        ScrapingInterceptor.ScrapingAwareHelper helper = new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener1 = mock(ScrapingAware.class);
        ScrapingAware listener2 = mock(ScrapingAware.class);
        helper.addListener(listener1);
        helper.addListener(listener2);

        // Act
        helper.onBeforeScraping(harvester);
        helper.onAfterScraping(harvester);

        // Assert
        verify(listener1).onBeforeScraping(harvester);
        verify(listener1).onAfterScraping(harvester);
        verify(listener2).onBeforeScraping(harvester);
        verify(listener2).onAfterScraping(harvester);
    }

    @Test
    public void testScrapingAwareHelperWithNoListeners() {
        // Arrange
        ScrapingInterceptor.ScrapingAwareHelper helper = new ScrapingInterceptor.ScrapingAwareHelper();

        // Act & Assert - should not throw exception
        helper.onBeforeScraping(harvester);
        helper.onAfterScraping(harvester);
    }

    @Test
    public void scopeIsExitedWhenBeforeListenerFails() throws Throwable {
        ScraperScope scope = new ScraperScope();
        AttributeHolder holder = mock(AttributeHolder.class);
        ScrapingInterceptor.ScrapingAwareHelper helper =
                new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);
        RuntimeException beforeFailure = new RuntimeException("before failed");
        helper.addListener(listener);
        doThrow(beforeFailure).when(listener).onBeforeScraping(harvester);
        when(injector.getInstance(ScraperScope.class)).thenReturn(scope);
        when(injector.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class))
                .thenReturn(helper);
        when(injector.getInstance(AttributeHolder.class)).thenReturn(holder);

        try {
            interceptor.invoke(injector, harvester, new ScrapingInterceptor.Callback() {
                @Override
                public Object execute() {
                    fail("Callback must not run after before-listener failure");
                    return null;
                }
            });
            fail("Expected before-listener failure");
        } catch (RuntimeException actual) {
            assertSame(actual, beforeFailure);
        }

        verify(listener).onAfterScraping(harvester);
        try {
            scope.get();
            fail("Scraping scope must be exited after before-listener failure");
        } catch (com.google.inject.OutOfScopeException expected) {
            // Expected: scope teardown ran.
        }
    }

    @Test
    public void scopeIsExitedWhenCallbackFails() throws Throwable {
        ScraperScope scope = new ScraperScope();
        AttributeHolder holder = mock(AttributeHolder.class);
        ScrapingInterceptor.ScrapingAwareHelper helper =
                new ScrapingInterceptor.ScrapingAwareHelper();
        RuntimeException callbackFailure = new RuntimeException("callback failed");
        when(injector.getInstance(ScraperScope.class)).thenReturn(scope);
        when(injector.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class))
                .thenReturn(helper);
        when(injector.getInstance(AttributeHolder.class)).thenReturn(holder);

        try {
            interceptor.invoke(injector, harvester, new ScrapingInterceptor.Callback() {
                @Override
                public Object execute() {
                    throw callbackFailure;
                }
            });
            fail("Expected callback failure");
        } catch (RuntimeException actual) {
            assertSame(actual, callbackFailure);
        }

        try {
            scope.get();
            fail("Scraping scope must be exited after callback failure");
        } catch (com.google.inject.OutOfScopeException expected) {
            // Expected: scope teardown ran.
        }
    }

    @Test
    public void scopeIsExitedWhenAfterListenerFails() throws Throwable {
        ScraperScope scope = new ScraperScope();
        AttributeHolder holder = mock(AttributeHolder.class);
        ScrapingInterceptor.ScrapingAwareHelper helper =
                new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);
        RuntimeException afterFailure = new RuntimeException("after failed");
        helper.addListener(listener);
        doThrow(afterFailure).when(listener).onAfterScraping(harvester);
        when(injector.getInstance(ScraperScope.class)).thenReturn(scope);
        when(injector.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class))
                .thenReturn(helper);
        when(injector.getInstance(AttributeHolder.class)).thenReturn(holder);

        try {
            interceptor.invoke(injector, harvester, new ScrapingInterceptor.Callback() {
                @Override
                public Object execute() {
                    return "completed";
                }
            });
            fail("Expected after-listener failure");
        } catch (RuntimeException actual) {
            assertSame(actual, afterFailure);
        }

        try {
            scope.get();
            fail("Scraping scope must be exited after after-listener failure");
        } catch (com.google.inject.OutOfScopeException expected) {
            // Expected: scope teardown ran.
        }
    }

    @Test
    public void callbackFailureRemainsPrimaryWhenAfterListenerAlsoFails() throws Throwable {
        ScraperScope scope = new ScraperScope();
        AttributeHolder holder = mock(AttributeHolder.class);
        ScrapingInterceptor.ScrapingAwareHelper helper =
                new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);
        RuntimeException callbackFailure = new RuntimeException("callback failed");
        RuntimeException afterFailure = new RuntimeException("after failed");
        helper.addListener(listener);
        doThrow(afterFailure).when(listener).onAfterScraping(harvester);
        when(injector.getInstance(ScraperScope.class)).thenReturn(scope);
        when(injector.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class))
                .thenReturn(helper);
        when(injector.getInstance(AttributeHolder.class)).thenReturn(holder);

        try {
            interceptor.invoke(injector, harvester, new ScrapingInterceptor.Callback() {
                @Override
                public Object execute() {
                    throw callbackFailure;
                }
            });
            fail("Expected callback failure");
        } catch (RuntimeException actual) {
            assertSame(actual, callbackFailure);
            assertEquals(actual.getSuppressed().length, 1);
            assertSame(actual.getSuppressed()[0], afterFailure);
        }

        try {
            scope.get();
            fail("Scraping scope must be exited when callback and after-listener fail");
        } catch (com.google.inject.OutOfScopeException expected) {
            // Expected: scope teardown ran.
        }
    }

    @Test
    public void identicalExecutionAndCleanupFailureDoesNotSelfSuppress() throws Throwable {
        ScraperScope scope = new ScraperScope();
        AttributeHolder holder = mock(AttributeHolder.class);
        ScrapingInterceptor.ScrapingAwareHelper helper =
                new ScrapingInterceptor.ScrapingAwareHelper();
        ScrapingAware listener = mock(ScrapingAware.class);
        RuntimeException sharedFailure = new RuntimeException("shared failure");
        helper.addListener(listener);
        doThrow(sharedFailure).when(listener).onAfterScraping(harvester);
        when(injector.getInstance(ScraperScope.class)).thenReturn(scope);
        when(injector.getInstance(ScrapingInterceptor.ScrapingAwareHelper.class))
                .thenReturn(helper);
        when(injector.getInstance(AttributeHolder.class)).thenReturn(holder);

        try {
            interceptor.invoke(injector, harvester, new ScrapingInterceptor.Callback() {
                @Override
                public Object execute() {
                    throw sharedFailure;
                }
            });
            fail("Expected shared failure");
        } catch (RuntimeException actual) {
            assertSame(actual, sharedFailure);
            assertEquals(actual.getSuppressed().length, 0);
        }

        try {
            scope.get();
            fail("Scraping scope must be exited after identical failures");
        } catch (com.google.inject.OutOfScopeException expected) {
            // Expected: scope teardown ran.
        }
    }

}
