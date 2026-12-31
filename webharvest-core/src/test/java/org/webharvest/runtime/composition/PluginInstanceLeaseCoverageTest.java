/*
 Copyright (c) 2006-2026 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and
   the following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and
   the following disclaimer.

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

package org.webharvest.runtime.composition;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/** Additional edge-case coverage for lease and CoreRuntime shutdown contracts. */
public class PluginInstanceLeaseCoverageTest {

    @Test
    public void provisionalLeaseRejectsInvalidTransitionsAndDisposesExactlyOnce() throws Exception {
        TestOwner owner = new TestOwner();
        Scenario scenario = new Scenario();
        PluginInstanceLease lease = owner.registerProvisionalLease();

        assertFalse(lease.isInitialized());
        expectIllegalState(lease::markInitializationComplete);
        expectIllegalState(() -> execute(lease));

        TestPlugin delegate = new TestPlugin(scenario);
        lease.attach(delegate);
        assertFalse(lease.isInitialized());
        expectIllegalState(lease::markInitializationComplete);
        expectIllegalState(() -> execute(lease));

        delegate.initialize(configuration());
        lease.markInitializationComplete();
        assertTrue(lease.isInitialized());
        lease.validateConfiguration(configuration());
        lease.getMetadata();
        lease.getRunningLevel();
        assertNull(lease.getParentPlugin());
        lease.setParentPlugin(null);
        expectIllegalState(() -> lease.initialize(configuration()));
        expectIllegalState(() -> lease.attach(new TestPlugin(scenario)));

        lease.cleanup();
        lease.close();
        assertFalse(lease.isInitialized());
        assertEquals(scenario.disposals.get(), 1);
        expectIllegalState(lease::getMetadata);
        expectIllegalState(() -> lease.attach(new TestPlugin(scenario)));

        PluginInstanceLease initializationFailed = owner.registerProvisionalLease();
        initializationFailed.markInitializationFailed();
        expectIllegalState(() -> initializationFailed.attach(new TestPlugin(scenario)));
        initializationFailed.close();

        PluginInstanceLease alreadyClosed = owner.registerProvisionalLease();
        alreadyClosed.markInitializationFailed();
        alreadyClosed.close();
        expectIllegalState(() -> alreadyClosed.attach(new TestPlugin(scenario)));
    }

    @Test
    public void parentReferencesResolveOwnedPluginsToLeasesAndPreserveExternalPlugins() throws Exception {
        TestOwner owner = new TestOwner();
        Scenario scenario = new Scenario();
        AtomicReference<TestPlugin> parentRaw = new AtomicReference<>();
        AtomicReference<TestPlugin> childRaw = new AtomicReference<>();

        PluginInstanceLease parent = directLease(owner, scenario, parentRaw);
        PluginInstanceLease child = directLease(owner, scenario, childRaw);
        TestPlugin external = new TestPlugin(new Scenario());

        child.setParentPlugin(parent);
        assertSame(child.getParentPlugin(), parent);

        childRaw.get().setParentPlugin(parentRaw.get());
        assertSame(child.getParentPlugin(), parent);

        childRaw.get().setParentPlugin(external);
        assertSame(child.getParentPlugin(), external);

        child.setParentPlugin(parentRaw.get());
        assertSame(child.getParentPlugin(), parent);

        child.setParentPlugin(external);
        assertSame(child.getParentPlugin(), external);

        child.setParentPlugin(null);
        assertNull(child.getParentPlugin());

        child.close();
        parent.close();
    }

    @Test
    public void leaseCloseWaitsForInitializationAndSerializesConcurrentDisposal() throws Exception {
        TestOwner owner = new TestOwner();
        Scenario initializationScenario = new Scenario();
        PluginInstanceLease initializing = owner.registerProvisionalLease();
        TestPlugin initializingPlugin = new TestPlugin(initializationScenario);
        initializing.attach(initializingPlugin);

        Thread initializationCloser = new Thread(initializing::close, "lease-init-close");
        initializationCloser.start();
        awaitWaiting(initializationCloser);
        initializingPlugin.initialize(configuration());
        initializing.markInitializationComplete();
        initializationCloser.join(5000);
        assertFalse(initializationCloser.isAlive());
        assertEquals(initializationScenario.disposals.get(), 1);

        Scenario disposalScenario = new Scenario();
        disposalScenario.blockDisposal = true;
        PluginInstanceLease lease = directLease(owner, disposalScenario, null);
        Thread firstCloser = new Thread(lease::close, "lease-first-close");
        firstCloser.start();
        assertTrue(disposalScenario.disposalEntered.await(5, TimeUnit.SECONDS));

        Thread secondCloser = new Thread(lease::close, "lease-second-close");
        secondCloser.start();
        awaitWaiting(secondCloser);
        disposalScenario.releaseDisposal.countDown();

        firstCloser.join(5000);
        secondCloser.join(5000);
        assertFalse(firstCloser.isAlive());
        assertFalse(secondCloser.isAlive());
        assertEquals(disposalScenario.disposals.get(), 1);
    }

    @Test
    public void interruptedLeaseCloseRestoresInterruptAndCanResume() throws Exception {
        Scenario scenario = new Scenario();
        scenario.blockExecution = true;
        CoreRuntime runtime = runtime("lease-close-interrupt", scenario);
        PluginInstanceLease lease = runtime.createPlugin("test", configuration());
        AtomicReference<Throwable> executionFailure = new AtomicReference<>();
        Thread execution = new Thread(() -> {
            try {
                lease.execute(new ScraperContext());
            } catch (Throwable failure) {
                executionFailure.set(failure);
            }
        }, "lease-close-interrupt-execution");
        execution.start();
        assertTrue(scenario.executionEntered.await(5, TimeUnit.SECONDS));

        AtomicReference<Throwable> closeFailure = new AtomicReference<>();
        AtomicReference<Boolean> interruptRestored = new AtomicReference<>(false);
        Thread closer = new Thread(() -> {
            try {
                lease.close();
            } catch (Throwable failure) {
                closeFailure.set(failure);
                interruptRestored.set(Thread.currentThread().isInterrupted());
            }
        }, "lease-close-interrupt-closer");
        closer.start();
        awaitWaiting(closer);
        closer.interrupt();
        closer.join(5000);

        assertFalse(closer.isAlive());
        assertTrue(closeFailure.get() instanceof IllegalStateException);
        assertTrue(interruptRestored.get());
        scenario.releaseExecution.countDown();
        execution.join(5000);
        assertFalse(execution.isAlive());
        assertNull(executionFailure.get());

        lease.close();
        runtime.close();
        assertEquals(scenario.disposals.get(), 1);
    }

    @Test
    public void runtimeRejectsReentrantCloseFromItsOwnPluginExecution() throws Exception {
        Scenario scenario = new Scenario();
        scenario.closeRuntimeDuringExecution = true;
        CoreRuntime runtime = runtime("lease-reentrant-runtime-close", scenario);
        PluginInstanceLease lease = runtime.createPlugin("test", configuration());
        scenario.runtime = runtime;

        lease.execute(new ScraperContext());

        assertTrue(scenario.selfCloseFailure.get() instanceof IllegalStateException);
        assertFalse(runtime.isOpen());
        runtime.close();
        assertFalse(lease.isInitialized());
        assertEquals(scenario.disposals.get(), 1);
    }

    @Test
    public void concurrentRuntimeCloseWaitsForFirstShutdownAndReturnsAfterItCompletes() throws Exception {
        Scenario scenario = new Scenario();
        scenario.blockDisposal = true;
        CoreRuntime runtime = runtime("lease-concurrent-runtime-close", scenario);
        runtime.createPlugin("test", configuration());

        Thread firstCloser = new Thread(runtime::close, "runtime-first-close");
        firstCloser.start();
        assertTrue(scenario.disposalEntered.await(5, TimeUnit.SECONDS));

        Thread secondCloser = new Thread(runtime::close, "runtime-second-close");
        secondCloser.start();
        awaitWaiting(secondCloser);
        scenario.releaseDisposal.countDown();

        firstCloser.join(5000);
        secondCloser.join(5000);
        assertFalse(firstCloser.isAlive());
        assertFalse(secondCloser.isAlive());
        assertFalse(runtime.isOpen());
        assertEquals(scenario.disposals.get(), 1);
    }

    @Test
    public void runtimeCloseAggregatesPluginAndResourceFailuresWithoutSelfSuppression() {
        RuntimeException pluginRuntimeFailure = new IllegalStateException("plugin close");
        AssertionError resourceError = new AssertionError("resource close");
        Scenario first = new Scenario();
        first.disposalFailure = pluginRuntimeFailure;
        CoreRuntime firstRuntime = runtime("lease-close-error-precedence", first);
        firstRuntime.createPlugin("test", configuration());
        firstRuntime.getResourceManager().register("failing-resource", () -> {
            throw resourceError;
        });
        try {
            firstRuntime.close();
            fail("The Error from resource retirement must be rethrown");
        } catch (AssertionError expected) {
            assertSame(expected, resourceError);
            assertEquals(expected.getSuppressed().length, 1);
            assertSame(expected.getSuppressed()[0], pluginRuntimeFailure);
        }
        firstRuntime.close();

        AssertionError pluginError = new AssertionError("plugin fatal close");
        RuntimeException resourceRuntimeFailure = new IllegalStateException("resource runtime close");
        Scenario second = new Scenario();
        second.disposalFailure = pluginError;
        CoreRuntime secondRuntime = runtime("lease-close-error-retain", second);
        secondRuntime.createPlugin("test", configuration());
        secondRuntime.getResourceManager().register("failing-resource", () -> {
            throw resourceRuntimeFailure;
        });
        try {
            secondRuntime.close();
            fail("The first Error must remain primary");
        } catch (AssertionError expected) {
            assertSame(expected, pluginError);
            assertEquals(expected.getSuppressed().length, 1);
            assertTrue(expected.getSuppressed()[0] instanceof IllegalStateException);
            assertEquals(expected.getSuppressed()[0].getSuppressed().length, 1);
            assertSame(expected.getSuppressed()[0].getSuppressed()[0].getCause(), resourceRuntimeFailure);
        }

        AssertionError sharedError = new AssertionError("shared close error");
        Scenario third = new Scenario();
        third.disposalFailure = sharedError;
        CoreRuntime thirdRuntime = runtime("lease-close-same-error", third);
        thirdRuntime.createPlugin("test", configuration());
        thirdRuntime.getResourceManager().register("same-failing-resource", () -> {
            throw sharedError;
        });
        try {
            thirdRuntime.close();
            fail("The shared Error must be rethrown");
        } catch (AssertionError expected) {
            assertSame(expected, sharedError);
            assertEquals(expected.getSuppressed().length, 0);
        }

        RuntimeException resourceOnlyFailure = new IllegalStateException("resource-only");
        Scenario fourth = new Scenario();
        CoreRuntime fourthRuntime = runtime("lease-close-resource-only", fourth);
        fourthRuntime.getResourceManager().register("failing-resource", () -> {
            throw resourceOnlyFailure;
        });
        try {
            fourthRuntime.close();
            fail("A resource close failure must be rethrown");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getSuppressed().length, 1);
            assertSame(expected.getSuppressed()[0].getCause(), resourceOnlyFailure);
        }
    }

    @Test
    public void builderAndStandaloneFactoryRejectInvalidInputsAndReusedInstances() {
        try {
            CoreRuntime.builder().workingDirectory(null);
            fail("Null working directory must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Working directory"));
        }
        try {
            CoreRuntime.builder().workingDirectory("  ");
            fail("Blank working directory must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Working directory"));
        }

        CoreRuntime generatedId = CoreRuntime.builder().runtimeId(null).build();
        CoreRuntime blankId = CoreRuntime.builder().runtimeId(" ").build();
        assertNotNull(generatedId.getRuntimeId());
        assertNotNull(blankId.getRuntimeId());
        assertFalse(generatedId.getRuntimeId().trim().isEmpty());
        assertFalse(blankId.getRuntimeId().trim().isEmpty());
        generatedId.close();
        blankId.close();

        Scenario scenario = new Scenario();
        TestPlugin reused = new TestPlugin(scenario);
        RuntimePluginFactory factory = new RuntimePluginFactory(
            generation("lease-standalone-factory"), pluginClass -> reused);
        expectIllegalArgument(() -> factory.create((String) null, configuration()));
        expectIllegalArgument(() -> factory.create(" ", configuration()));

        PluginInstanceLease first = factory.create("test", configuration());
        try {
            factory.create("test", configuration());
            fail("A standalone factory must reject reuse of a leased plugin object");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("reused"));
        }
        first.close();
        assertEquals(scenario.disposals.get(), 1);
    }

    @Test
    public void rollbackAndExecutionFailureAvoidSelfSuppression() throws Exception {
        RuntimeException sharedInitializationFailure = new IllegalStateException("shared initialization failure");
        Scenario initializationScenario = new Scenario();
        initializationScenario.initializationFailure = sharedInitializationFailure;
        initializationScenario.disposalFailure = sharedInitializationFailure;
        CoreRuntime initializationRuntime = runtime("lease-rollback-self-suppression", initializationScenario);
        try {
            initializationRuntime.createPlugin("test", configuration());
            fail("Initialization must fail");
        } catch (IllegalStateException expected) {
            Throwable rootFailure = expected;
            while (rootFailure.getCause() != null && rootFailure.getCause() != rootFailure) {
                rootFailure = rootFailure.getCause();
            }
            assertSame(rootFailure, sharedInitializationFailure);
            assertEquals(sharedInitializationFailure.getSuppressed().length, 0);
        }
        initializationRuntime.close();

        RuntimeException sharedExecutionFailure = new IllegalStateException("shared execution failure");
        Scenario executionScenario = new Scenario();
        executionScenario.executionFailure = sharedExecutionFailure;
        executionScenario.disposalFailure = sharedExecutionFailure;
        CoreRuntime executionRuntime = runtime("lease-execution-self-suppression", executionScenario);
        PluginInstanceLease lease = executionRuntime.createPlugin("test", configuration());
        try {
            lease.execute(new ScraperContext());
            fail("Execution must fail");
        } catch (RuntimeException expected) {
            assertSame(expected.getCause(), sharedExecutionFailure);
        }
        lease.close();
        assertEquals(sharedExecutionFailure.getSuppressed().length, 0);
        executionRuntime.close();
    }

    private static PluginInstanceLease directLease(TestOwner owner,
                                                   Scenario scenario,
                                                   AtomicReference<TestPlugin> pluginReference)
            throws Exception {
        PluginInstanceLease lease = owner.registerProvisionalLease();
        TestPlugin plugin = new TestPlugin(scenario);
        if (pluginReference != null) {
            pluginReference.set(plugin);
        }
        lease.attach(plugin);
        plugin.initialize(configuration());
        lease.markInitializationComplete();
        return lease;
    }

    private static CoreRuntime runtime(String runtimeId, Scenario scenario) {
        return CoreRuntime.builder()
            .runtimeId(runtimeId)
            .dispatchGeneration(generation(runtimeId))
            .localNameDispatchOnlyForTests()
            .constructionPort(pluginClass -> new TestPlugin(scenario))
            .build();
    }

    private static ImmutablePluginDispatchGeneration generation(String runtimeId) {
        return ImmutablePluginDispatchGeneration.builder()
            .put("test", TestPlugin.class)
            .buildForRuntime(runtimeId);
    }

    private static DefaultPluginConfiguration configuration() {
        return new DefaultPluginConfiguration("test", "urn:test", "test");
    }

    private static void awaitWaiting(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
            Thread.yield();
        }
        assertEquals(thread.getState(), Thread.State.WAITING,
            "Thread did not reach the expected monitor wait: " + thread.getName());
    }

    private static void execute(PluginInstanceLease lease) {
        try {
            lease.execute(new ScraperContext());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static void expectIllegalState(Runnable action) {
        try {
            action.run();
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // expected
        }
    }

    private static void expectIllegalArgument(Runnable action) {
        try {
            action.run();
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    private static final class TestOwner implements PluginInstanceLease.Owner {
        private final List<PluginInstanceLease> leases = new ArrayList<>();
        private final IdentityHashMap<Plugin, PluginInstanceLease> instances = new IdentityHashMap<>();

        @Override
        public synchronized PluginInstanceLease registerProvisionalLease() {
            PluginInstanceLease lease = new PluginInstanceLease(this);
            leases.add(lease);
            return lease;
        }

        @Override
        public synchronized void registerPluginInstance(PluginInstanceLease lease, Plugin plugin) {
            if (instances.containsKey(plugin)) {
                throw new IllegalStateException("Plugin instance was reused");
            }
            instances.put(plugin, lease);
        }

        @Override
        public synchronized PluginInstanceLease findLeaseForPlugin(Plugin plugin) {
            return instances.get(plugin);
        }

        @Override
        public synchronized void releaseLease(PluginInstanceLease lease) {
            leases.remove(lease);
        }
    }

    private static final class Scenario {
        private final AtomicInteger disposals = new AtomicInteger();
        private final CountDownLatch executionEntered = new CountDownLatch(1);
        private final CountDownLatch releaseExecution = new CountDownLatch(1);
        private final CountDownLatch disposalEntered = new CountDownLatch(1);
        private final CountDownLatch releaseDisposal = new CountDownLatch(1);
        private final AtomicReference<Throwable> selfCloseFailure = new AtomicReference<>();
        private volatile boolean blockExecution;
        private volatile boolean blockDisposal;
        private volatile boolean closeRuntimeDuringExecution;
        private volatile Throwable initializationFailure;
        private volatile Throwable executionFailure;
        private volatile Throwable disposalFailure;
        private volatile CoreRuntime runtime;
    }

    private static final class TestPlugin extends AbstractPlugin {
        private final Scenario scenario;

        private TestPlugin(Scenario scenario) {
            this.scenario = scenario;
        }

        @Override
        protected void doInitialize(PluginConfiguration configuration) throws PluginException {
            Throwable failure = scenario.initializationFailure;
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            if (failure instanceof PluginException) {
                throw (PluginException) failure;
            }
        }

        @Override
        protected Variable doExecute(org.webharvest.runtime.DynamicScopeContext context)
                throws InterruptedException {
            if (scenario.closeRuntimeDuringExecution && scenario.runtime != null) {
                try {
                    scenario.runtime.close();
                } catch (RuntimeException failure) {
                    scenario.selfCloseFailure.set(failure);
                }
            }
            if (scenario.blockExecution) {
                scenario.executionEntered.countDown();
                scenario.releaseExecution.await();
            }
            Throwable failure = scenario.executionFailure;
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            return new NodeVariable("ok");
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // No additional constraints for this test plugin.
        }

        @Override
        protected void doDispose() {
            scenario.disposals.incrementAndGet();
            if (scenario.blockDisposal) {
                scenario.disposalEntered.countDown();
                try {
                    scenario.releaseDisposal.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted test disposal", interrupted);
                }
            }
            Throwable failure = scenario.disposalFailure;
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
        }

        @Override
        public PluginMetadata getMetadata() {
            return null;
        }
    }
}
