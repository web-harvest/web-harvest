/*
 Copyright (c) 2006-2026 the original author or authors.
 */
package org.webharvest.runtime;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.ioc.GuavaEventBusRuntimeEventPort;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ScraperSessionImpl;

import com.google.common.eventbus.EventBus;

/**
 * Contract tests proving Core context/runtime event paths use {@link RuntimeEventPort}
 * without Guava types on the context SPI, and preserve borrowed-host ownership.
 */
public class ContextRuntimeEventPortContractTest {

    @Test
    public void dynamicScopeContextExposesOnlyRuntimeEventPortAccessors() throws Exception {
        Method getter = DynamicScopeContext.class.getMethod("getEventPort");
        Method setter = DynamicScopeContext.class.getMethod("setEventPort", RuntimeEventPort.class);
        assertSame(getter.getReturnType(), RuntimeEventPort.class);
        assertSame(setter.getParameterTypes()[0], RuntimeEventPort.class);

        try {
            DynamicScopeContext.class.getMethod("getEventBus");
            fail("DynamicScopeContext must not expose getEventBus");
        } catch (NoSuchMethodException expected) {
            // Expected after the context-contract migration.
        }
        try {
            DynamicScopeContext.class.getMethod(
                "setEventBus", Class.forName("com.google.common.eventbus.EventBus"));
            fail("DynamicScopeContext must not expose setEventBus");
        } catch (NoSuchMethodException expected) {
            // Expected after the context-contract migration.
        }
    }

    @Test
    public void scraperContextPublishesAndSubscribesWithoutGuavaOnTheCorePath() {
        SynchronousRuntimeEventPort port = new SynchronousRuntimeEventPort();
        ScraperContext context = new ScraperContext();
        context.setEventPort(port);

        List<String> observed = new ArrayList<String>();
        port.subscribe(String.class, event -> observed.add((String) event));
        context.getEventPort().publish("core-path");

        assertEquals(observed, List.of("core-path"));
        assertFalse(context.getEventPort().getClass().getName().contains("EventBus"));
    }

    @Test
    public void freezingContextBindingsDoesNotCloseBorrowedHostEventPort() {
        EventBus hostBus = new EventBus();
        GuavaEventBusRuntimeEventPort borrowed = GuavaEventBusRuntimeEventPort.borrow(hostBus);
        AtomicInteger deliveries = new AtomicInteger();
        borrowed.subscribe(String.class, event -> deliveries.incrementAndGet());

        ExecutionOwner owner = new ExecutionOwner("runtime-contract", "session-contract", 1L);
        ScraperSession session = new ScraperSessionImpl(
            "session-contract", "client", mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(hostBus), owner);
        ExecutionResourceAccess access = new LedgerExecutionResourceCoordinator(
            new ResourceLedger("runtime-contract"), owner).getAccess();

        ScraperContext context = new ScraperContext();
        context.setConfig(mock(Config.class));
        context.setEventPort(borrowed);
        context.setSession(session);
        context.setExecutionOwner(owner);
        context.setResourceAccess(access);
        context.freezeExecutionBindings();

        assertTrue(borrowed.isOpen());
        borrowed.publish("after-freeze");
        assertEquals(deliveries.get(), 1);
        hostBus.post("host-direct");
        assertEquals(deliveries.get(), 2);
    }

    @Test
    public void contextNeverClosesBorrowedPortAndCoreRuntimeIsolationHolds() {
        SynchronousRuntimeEventPort hostPort = new SynchronousRuntimeEventPort();
        ScraperContext context = new ScraperContext();
        context.setEventPort(hostPort);

        List<Object> firstEvents = new ArrayList<Object>();
        List<Object> secondEvents = new ArrayList<Object>();

        try (CoreRuntime first = CoreRuntime.builder().runtimeId("ctx-runtime-a").build();
             CoreRuntime second = CoreRuntime.builder().runtimeId("ctx-runtime-b").build()) {

            first.getEventPort().subscribe(String.class, firstEvents::add);
            second.getEventPort().subscribe(String.class, secondEvents::add);
            hostPort.subscribe(String.class, event -> firstEvents.add("host:" + event));

            first.getEventPort().publish("from-a");
            second.getEventPort().publish("from-b");
            context.getEventPort().publish("from-context");

            assertEquals(firstEvents, List.of("from-a", "host:from-context"));
            assertEquals(secondEvents, List.of("from-b"));

            first.close();
            assertFalse(first.getEventPort().isOpen());
            assertTrue(hostPort.isOpen());
            assertTrue(context.getEventPort().isOpen());
            assertTrue(second.getEventPort().isOpen());

            context.getEventPort().publish("still-borrowed");
            assertEquals(firstEvents, List.of("from-a", "host:from-context", "host:still-borrowed"));
            assertEquals(secondEvents, List.of("from-b"));
        }

        assertTrue(hostPort.isOpen());
        assertTrue(context.getEventPort().isOpen());
    }
}
