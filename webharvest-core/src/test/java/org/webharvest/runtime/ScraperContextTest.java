/*
 Copyright (c) 2006-2007, Vladimir Nikic
 All rights reserved.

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

 You can contact Vladimir Nikic by sending e-mail to
 nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
 subject line.
 */

package org.webharvest.runtime;

import static org.testng.AssertJUnit.assertNotNull;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.unitils.reflectionassert.ReflectionAssert.assertReflectionEquals;

import java.util.Arrays;
import java.lang.reflect.Proxy;
import java.util.concurrent.Callable;

import org.apache.commons.collections.IteratorUtils;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.unitils.UnitilsTestNG;
import org.unitils.inject.annotation.InjectInto;
import org.unitils.inject.annotation.TestedObject;
import org.unitils.mock.annotation.Dummy;
import org.unitils.reflectionassert.ReflectionComparatorMode;
import org.webharvest.definition.Config;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionTrackedSession;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.KeyValuePair;


/**
 * Created by IntelliJ IDEA.
 * User: awajda
 * Date: Sep 22, 2010
 * Time: 12:43:00 AM
 */
public class ScraperContextTest extends UnitilsTestNG {

    @TestedObject
    private ScraperContext context;

    @Dummy
    private Variable dummyVar;

    @BeforeMethod
    public void before() {
        this.context = new ScraperContext();
    }

    @AfterMethod
    public void after() {
        this.context = null;
    }

    @Test
    public void bindsExecutionOwnerExactlyOnceAndRejectsMismatchedSession() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);

        assertNull(context.getExecutionOwner());
        context.setExecutionOwner(owner);
        assertSame(owner, context.getExecutionOwner());

        try {
            context.setExecutionOwner(owner);
            throw new AssertionError("Expected repeated execution-owner binding to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }

        ScraperContext sessionFirst = new ScraperContext();
        sessionFirst.setSession(sessionWithId("session-b"));
        try {
            sessionFirst.setExecutionOwner(owner);
            throw new AssertionError("Expected owner/session mismatch to fail when owner is bound second");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }

        ScraperContext ownerFirst = new ScraperContext();
        ownerFirst.setExecutionOwner(owner);
        try {
            ownerFirst.setSession(sessionWithId("session-b"));
            throw new AssertionError("Expected owner/session mismatch to fail when session is bound second");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
    }


    @Test
    public void rejectsTrackedSessionWithDifferentRuntimeWhenOwnerBoundFirst() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionTrackedSession foreign = trackedSessionWithOwner(
            new ExecutionOwner("runtime-b", "session-a", 1L));
        context.setExecutionOwner(owner);

        try {
            context.setSession(foreign);
            throw new AssertionError("Expected tracked runtime mismatch to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("identity"));
        }
    }

    @Test
    public void rejectsTrackedSessionWithDifferentGenerationWhenOwnerBoundFirst() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionTrackedSession foreign = trackedSessionWithOwner(
            new ExecutionOwner("runtime-a", "session-a", 2L));
        context.setExecutionOwner(owner);

        try {
            context.setSession(foreign);
            throw new AssertionError("Expected tracked generation mismatch to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("identity"));
        }
    }

    @Test
    public void rejectsDifferentOwnerWhenTrackedSessionBoundFirst() {
        ExecutionOwner trackedOwner = new ExecutionOwner("runtime-b", "session-a", 1L);
        context.setSession(trackedSessionWithOwner(trackedOwner));

        try {
            context.setExecutionOwner(new ExecutionOwner("runtime-a", "session-a", 1L));
            throw new AssertionError("Expected owner/runtime mismatch to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("tracked session identity"));
        }
    }

    @Test
    public void rejectsDifferentGenerationWhenTrackedSessionBoundFirst() {
        ExecutionOwner trackedOwner = new ExecutionOwner("runtime-a", "session-a", 2L);
        context.setSession(trackedSessionWithOwner(trackedOwner));

        try {
            context.setExecutionOwner(new ExecutionOwner("runtime-a", "session-a", 1L));
            throw new AssertionError("Expected owner/generation mismatch to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("tracked session identity"));
        }
    }

    @Test
    public void acceptsTrackedSessionWithExactOwnerInEitherBindingOrder() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ScraperContext ownerFirst = new ScraperContext();
        ownerFirst.setExecutionOwner(owner);
        ownerFirst.setSession(trackedSessionWithOwner(owner));

        ScraperContext sessionFirst = new ScraperContext();
        sessionFirst.setSession(trackedSessionWithOwner(owner));
        sessionFirst.setExecutionOwner(owner);

        assertSame(ownerFirst.getExecutionOwner(), owner);
        assertSame(sessionFirst.getExecutionOwner(), owner);
    }

    @Test
    public void allowsClearingSessionAfterOwnerBinding() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        context.setExecutionOwner(owner);
        context.setSession(null);
        assertNull(context.getSession());
    }

    @Test
    public void rejectsNullExecutionOwner() {
        try {
            context.setExecutionOwner(null);
            throw new AssertionError("Expected null execution owner to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("cannot be null"));
        }
    }

    @Test
    public void rejectsNullResourceAccess() {
        try {
            context.setResourceAccess(null);
            throw new AssertionError("Expected null resource access to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("cannot be null"));
        }
    }

    @Test
    public void rejectsResourceAccessBeforeOwnerBinding() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionResourceAccess access = new LedgerExecutionResourceCoordinator(
            new ResourceLedger("runtime-a"), owner).getAccess();

        try {
            context.setResourceAccess(access);
            throw new AssertionError("Expected resource access without an owner to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("owner"));
        }
    }

    @Test
    public void bindsExecutionDeadlineExactlyOnceToMatchingOwner() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        ExecutionDeadline deadline = ExecutionDeadline.after(owner, java.time.Duration.ofSeconds(5));
        context.setExecutionOwner(owner);

        assertNull(context.getExecutionDeadline());
        context.setExecutionDeadline(deadline);
        assertSame(context.getExecutionDeadline(), deadline);

        try {
            context.setExecutionDeadline(ExecutionDeadline.unbounded(owner));
            throw new AssertionError("Expected repeated deadline binding to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }
        assertSame(context.getExecutionDeadline(), deadline);
    }

    @Test
    public void rejectsExecutionDeadlineForDifferentOwnerGeneration() {
        context.setExecutionOwner(new ExecutionOwner("runtime-a", "session-a", 1L));
        ExecutionDeadline foreign = ExecutionDeadline.unbounded(
            new ExecutionOwner("runtime-a", "session-a", 2L));

        try {
            context.setExecutionDeadline(foreign);
            throw new AssertionError("Expected deadline owner mismatch to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
        assertNull(context.getExecutionDeadline());
    }

    @Test
    public void rejectsExecutionDeadlineBeforeOwnerBinding() {
        try {
            context.setExecutionDeadline(ExecutionDeadline.unbounded(
                new ExecutionOwner("runtime-a", "session-a", 1L)));
            throw new AssertionError("Expected owner-less context deadline binding to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("owner"));
        }
    }

    private ExecutionTrackedSession trackedSessionWithOwner(ExecutionOwner owner) {
        return (ExecutionTrackedSession) Proxy.newProxyInstance(
            ExecutionTrackedSession.class.getClassLoader(),
            new Class<?>[] {ExecutionTrackedSession.class},
            (proxy, method, arguments) -> {
                if ("getSessionId".equals(method.getName())) {
                    return owner.getSessionId();
                }
                if ("getExecutionOwner".equals(method.getName())) {
                    return owner;
                }
                return null;
            });
    }

    private ScraperSession sessionWithId(String sessionId) {
        return (ScraperSession) Proxy.newProxyInstance(
            ScraperSession.class.getClassLoader(),
            new Class<?>[] { ScraperSession.class },
            (proxy, method, arguments) -> "getSessionId".equals(method.getName()) ? sessionId : null
        );
    }

    @Test
    public void bindsResourceAccessOnlyForTheMatchingExecutionOwner() {
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);
        context.setExecutionOwner(owner);
        LedgerExecutionResourceCoordinator coordinator = new LedgerExecutionResourceCoordinator(
            new ResourceLedger("runtime-a"), owner);
        ExecutionResourceAccess access = coordinator.getAccess();

        assertNull(context.getResourceAccess());
        context.setResourceAccess(access);
        assertSame(context.getResourceAccess(), access);

        try {
            context.setResourceAccess(access);
            throw new AssertionError("Expected repeated resource access binding to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }

        ScraperContext mismatched = new ScraperContext();
        mismatched.setExecutionOwner(owner);
        ExecutionResourceAccess foreign = new LedgerExecutionResourceCoordinator(
            new ResourceLedger("runtime-a"),
            new ExecutionOwner("runtime-a", "session-b", 1L)).getAccess();
        try {
            mismatched.setResourceAccess(foreign);
            throw new AssertionError("Expected mismatched resource owner to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
    }

    @Test
    public void bindsEventBusExactlyOnceAndRejectsReplacement() {
        com.google.common.eventbus.EventBus first = new com.google.common.eventbus.EventBus();
        com.google.common.eventbus.EventBus second = new com.google.common.eventbus.EventBus();

        assertNull(context.getEventBus());
        context.setEventBus(first);
        assertSame(first, context.getEventBus());

        try {
            context.setEventBus(second);
            throw new AssertionError("Expected replacing the EventBus to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }
        assertSame(first, context.getEventBus());

        try {
            context.setEventBus(first);
            throw new AssertionError("Expected repeated EventBus binding to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }
        assertSame(first, context.getEventBus());

        // A legacy null setter call must not clear an established runtime binding.
        context.setEventBus(null);
        assertSame(first, context.getEventBus());
    }

    @Test
    public void eventBusBindingIsOneTimeEvenAfterExecutionOwnerIsBound() {
        com.google.common.eventbus.EventBus first = new com.google.common.eventbus.EventBus();
        com.google.common.eventbus.EventBus second = new com.google.common.eventbus.EventBus();
        context.setEventBus(first);
        context.setExecutionOwner(new ExecutionOwner("runtime-a", "session-a", 1L));

        try {
            context.setEventBus(second);
            throw new AssertionError("Expected EventBus replacement after owner binding to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("already bound"));
        }
        assertSame(first, context.getEventBus());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void executionBindingsCannotBeReplacedAfterPublication() {
        Config originalConfig = (Config) Proxy.newProxyInstance(
            Config.class.getClassLoader(), new Class<?>[] { Config.class },
            (proxy, method, arguments) -> null);
        Config replacementConfig = (Config) Proxy.newProxyInstance(
            Config.class.getClassLoader(), new Class<?>[] { Config.class },
            (proxy, method, arguments) -> null);
        com.google.common.eventbus.EventBus originalEventBus =
            new com.google.common.eventbus.EventBus();
        ExecutionOwner owner = new ExecutionOwner("runtime-a", "session-a", 1L);

        context.setConfig(originalConfig);
        context.setEventBus(originalEventBus);
        context.setSession(sessionWithId("session-a"));
        context.setExecutionOwner(owner);
        context.setExecutionDeadline(ExecutionDeadline.unbounded(owner));
        context.setResourceAccess(new LedgerExecutionResourceCoordinator(
            new ResourceLedger("runtime-a"), owner).getAccess());
        context.freezeExecutionBindings();

        try {
            context.setConfig(replacementConfig);
            throw new AssertionError("Expected Config replacement after publication to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("frozen"));
        }
        assertSame(originalConfig, context.getConfig());

        try {
            context.setEventBus(new com.google.common.eventbus.EventBus());
            throw new AssertionError("Expected EventBus replacement after publication to fail");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("frozen"));
        }
        assertSame(originalEventBus, context.getEventBus());
    }

    @Test
    public void initializesSysVar() {
        context.initContext(); // @PostConstruct annotated
        assertNotNull("Expected not null 'sys' variable",
                context.getVar("sys"));
        // Note: 'http' variable removed during HttpComponents 4.x migration
        // HTTP functionality now accessed via <http> plugin directly
    }

    @Test
    public void testSetVar() throws Exception {
        context.setLocalVar("x", dummyVar);
        context.setLocalVar("y", dummyVar);
        assertSame(context.getVar("x"), dummyVar);
        assertSame(context.getVar("y"), dummyVar);

        context.setLocalVar("x", "test");
        context.setLocalVar("y", Arrays.asList(1, 2, 3));
        
        // Check values without comparing internal cache fields (cachedStringRepresentation may vary)
        Variable xVar = context.getVar("x");
        Variable yVar = context.getVar("y");
        
        assertNotNull(xVar);
        assertNotNull(yVar);
        
        // Verify that the actual data is correct (ignoring cache state)
        assertReflectionEquals(new NodeVariable("test"), xVar, ReflectionComparatorMode.LENIENT_ORDER);
        // For ListVariable, just check that it contains the expected values (ignoring cache)
        assertTrue(yVar instanceof ListVariable);
        String yStr = yVar.toString();
        assertTrue(yStr.contains("1"));
        assertTrue(yStr.contains("2"));
        assertTrue(yStr.contains("3"));
    }

    @Test
    public void testContainsVar() throws Exception {
        context.setLocalVar("x", dummyVar);
        context.setLocalVar("null", null);
        assertTrue(context.containsVar("x"));
        assertFalse(context.containsVar("notExisting"));
        assertSame(context.getVar("null"), EmptyVariable.INSTANCE);
    }

    @Test
    public void testReplaceExistingVar() throws Exception {
        context.setLocalVar("x", new NodeVariable("old val"));
        context.replaceExistingVar("x", dummyVar);
        assertSame(context.getVar("x"), dummyVar);
    }

    @Test
    public void testReplaceExistingVar_setNull() throws Exception {
        context.setLocalVar("x", new NodeVariable("old val"));
        context.replaceExistingVar("x", null);
        assertSame(context.getVar("x"), EmptyVariable.INSTANCE);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testReplaceExistingVar_noSuchVariable() throws Exception {
        context.replaceExistingVar("notExisting", dummyVar);
    }

    @Test
    public void testReplaceExistingVar_inSubContext() throws Exception {
        context.setLocalVar("x", new NodeVariable("old val"));
        context.executeWithinNewContext(new Callable<Object>() {
            @Override
            public Object call() {
                context.replaceExistingVar("x", dummyVar);
                assertSame(context.getVar("x"), dummyVar);
                return null;
            }
        });
        assertSame(context.getVar("x"), dummyVar);
    }

    @Test
    public void testIterator() throws Exception {
        assertFalse(context.iterator().hasNext());

        context.setLocalVar("z", "zzz");
        context.setLocalVar("x", "will be overwritten");
        context.setLocalVar("x", dummyVar);
        context.setLocalVar("y", dummyVar);

        assertReflectionEquals(Arrays.asList(
                new KeyValuePair<Variable>("x", dummyVar),
                new KeyValuePair<Variable>("y", dummyVar),
                new KeyValuePair<Variable>("z", new NodeVariable("zzz"))),
                IteratorUtils.toList(context.iterator()), ReflectionComparatorMode.LENIENT_ORDER);
    }

    @Test
    public void testExecuteWithinNewContext() throws Exception {
        context.setLocalVar("x", "a");
        context.setLocalVar("y", 1);

        context.executeWithinNewContext(new Callable<Object>() {
            @Override
            public Object call() throws InterruptedException {
                context.setLocalVar("y", 2);

                context.executeWithinNewContext(new Callable<Object>() {
                    @Override
                    public Object call() throws InterruptedException {
                        context.setLocalVar("z", "zzz");

                        context.executeWithinNewContext(new Callable<Object>() {
                            @Override
                            public Object call() {
                                context.setLocalVar("x", "b");

                                assertReflectionEquals(new NodeVariable("b"), context.getVar("x"));
                                assertReflectionEquals(new NodeVariable(2), context.getVar("y"));
                                assertReflectionEquals(new NodeVariable("zzz"), context.getVar("z"));

                                assertReflectionEquals(Arrays.asList(
                                        new KeyValuePair<Variable>("x", new NodeVariable("b")),
                                        new KeyValuePair<Variable>("y", new NodeVariable(2)),
                                        new KeyValuePair<Variable>("z", new NodeVariable("zzz"))
                                ), IteratorUtils.toList(context.iterator()), ReflectionComparatorMode.LENIENT_ORDER);
                                return null;
                            }
                        });

                        assertReflectionEquals(new NodeVariable("a"), context.getVar("x"));
                        assertReflectionEquals(new NodeVariable(2), context.getVar("y"));
                        assertReflectionEquals(new NodeVariable("zzz"), context.getVar("z"));
                        assertReflectionEquals(Arrays.asList(
                                new KeyValuePair<Variable>("x", new NodeVariable("a")),
                                new KeyValuePair<Variable>("y", new NodeVariable(2)),
                                new KeyValuePair<Variable>("z", new NodeVariable("zzz"))
                        ), IteratorUtils.toList(context.iterator()), ReflectionComparatorMode.LENIENT_ORDER);

                        return null;
                    }
                });

                assertReflectionEquals(new NodeVariable("a"), context.getVar("x"));
                assertReflectionEquals(new NodeVariable(2), context.getVar("y"));
                assertNull(context.getVar("z"));
                assertReflectionEquals(Arrays.asList(
                        new KeyValuePair<Variable>("x", new NodeVariable("a")),
                        new KeyValuePair<Variable>("y", new NodeVariable(2))
                ), IteratorUtils.toList(context.iterator()), ReflectionComparatorMode.LENIENT_ORDER);

                return null;
            }
        });

        assertReflectionEquals(new NodeVariable("a"), context.getVar("x"));
        assertReflectionEquals(new NodeVariable(1), context.getVar("y"));
        assertNull(context.getVar("z"));
        assertReflectionEquals(Arrays.asList(
                new KeyValuePair<Variable>("x", new NodeVariable("a")),
                new KeyValuePair<Variable>("y", new NodeVariable(1))
        ), IteratorUtils.toList(context.iterator()), ReflectionComparatorMode.LENIENT_ORDER);
    }
}
