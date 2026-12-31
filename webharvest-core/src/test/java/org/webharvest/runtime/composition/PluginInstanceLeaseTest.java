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
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.ConfigSource;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Deterministic ownership and lifecycle tests for B2 plugin-instance leases.
 */
public class PluginInstanceLeaseTest {

    @Test
    public void leaseAllowsSequentialExecutionAndSeparatesFinalDisposal() throws Exception {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-sequential", tracker);
        PluginInstanceLease lease = runtime.createPlugin("lifecycle", configuration("lifecycle"));

        assertEquals(lease.execute(new ScraperContext()).toString(), "ok");
        assertEquals(lease.execute(new ScraperContext()).toString(), "ok");
        assertEquals(tracker.executionCleanups.get(), 2);
        assertEquals(tracker.disposals.get(), 0);

        lease.close();
        lease.close();
        assertEquals(tracker.disposals.get(), 1);
        assertFalse(lease.isInitialized());
        try {
            lease.execute(new ScraperContext());
            fail("A closed lease must reject execution");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }
        runtime.close();
        assertEquals(tracker.disposals.get(), 1);
    }

    @Test
    public void scraperClosesNestedChildBeforeRootLease() {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-root-nested", tracker);

        DefaultPluginConfiguration child = configuration("child");
        DefaultPluginConfiguration parent = configuration("parent");
        parent.setChildren(Collections.<PluginConfiguration>singletonList(child));
        PluginConfigurationTree childTree =
            new PluginConfigurationTree(child, "child", LifecyclePlugin.class);
        PluginConfigurationTree rootTree =
            new PluginConfigurationTree(parent, "parent", LifecyclePlugin.class);
        rootTree.addChild(childTree);

        ScraperContext context = new ScraperContext();
        context.setConfig(new StubConfig(rootTree));
        new Scraper(runtime).execute(context);

        assertEquals(tracker.disposals.get(), 2);
        assertEquals(tracker.events, List.of("plugin-2", "plugin-1"));
        runtime.close();
        assertEquals(tracker.disposals.get(), 2);
    }

    @Test
    public void parentReferencesResolveToGuardedLeaseHandles() {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-parent-handle", tracker);
        PluginInstanceLease parent = runtime.createPlugin("lifecycle", configuration("lifecycle"));
        PluginInstanceLease child = runtime.createPlugin("lifecycle", configuration("lifecycle"));

        child.setParentPlugin(tracker.plugins.get(0));

        assertSame(child.getParentPlugin(), parent);
        runtime.close();
    }

    @Test
    public void failedInitializationRollsBackAndSuppressesDisposalFailure() {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-rollback", tracker);
        DefaultPluginConfiguration config = configuration("lifecycle");
        config.setProperty("failInit", "true");
        config.setProperty("failDispose", "true");

        try {
            runtime.createPlugin("lifecycle", config);
            fail("Initialization failure must not return a lease");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getCause() instanceof PluginException);
            Throwable rootFailure = expected.getCause();
            while (rootFailure.getCause() != null && rootFailure.getCause() != rootFailure) {
                rootFailure = rootFailure.getCause();
            }
            assertEquals(rootFailure.getSuppressed().length, 1);
            assertSame(rootFailure.getSuppressed()[0], tracker.lastPlugin.get().disposalFailure);
        }

        assertEquals(tracker.disposals.get(), 1);
        runtime.close();
        assertEquals(tracker.disposals.get(), 1);
    }

    @Test
    public void identityRegistryUsesReferenceIdentityRatherThanEquals() {
        PluginInstanceLease.IdentityWeakMap<String, String> registry =
            new PluginInstanceLease.IdentityWeakMap<>();
        String first = new String("same-value");
        String equalButDistinct = new String("same-value");

        registry.put(first, "first");
        assertTrue(registry.containsKey(first));
        assertFalse(registry.containsKey(equalButDistinct));
        assertTrue("first".equals(registry.get(first)));
        assertTrue(registry.get(equalButDistinct) == null);
    }

    @Test
    public void constructionPortCannotReuseAnInstanceWithinOneRuntime() {
        Tracker tracker = new Tracker();
        LifecyclePlugin reused = new LifecyclePlugin(tracker, 1);
        CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId("lease-reuse")
            .dispatchGeneration(generation("lease-reuse"))
            .localNameDispatchOnlyForTests()
            .constructionPort(pluginClass -> reused)
            .build();
        tracker.runtime = runtime;

        PluginInstanceLease first = runtime.createPlugin("lifecycle", configuration("lifecycle"));
        try {
            runtime.createPlugin("lifecycle", configuration("lifecycle"));
            fail("A construction port must not return an already leased instance");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("reused"));
        }

        assertEquals(tracker.disposals.get(), 0,
            "The rejected duplicate must not dispose the instance owned by the first lease");
        first.close();
        assertEquals(tracker.disposals.get(), 1);

        try {
            runtime.createPlugin("lifecycle", configuration("lifecycle"));
            fail("A still-reachable disposed instance must remain rejected by identity");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("reused"));
        }
        assertEquals(tracker.disposals.get(), 1,
            "Rejecting a reused disposed instance must not dispose it a second time");
        runtime.close();
    }

    @Test
    public void closedPluginDelegateIsNotStronglyRetainedByCoreRuntime() throws InterruptedException {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-weak-retention", tracker);
        PluginInstanceLease lease = runtime.createPlugin("lifecycle", configuration("lifecycle"));
        WeakReference<LifecyclePlugin> delegate = new WeakReference<>(tracker.plugins.get(0));

        lease.close();
        tracker.plugins.clear();
        tracker.lastPlugin.set(null);
        awaitCollection(delegate);
        runtime.close();
    }

    @Test
    public void constructionPortMustReturnAnUninitializedPlugin() throws Exception {
        Tracker tracker = new Tracker();
        LifecyclePlugin preinitialized = new LifecyclePlugin(tracker, 1);
        preinitialized.initialize(configuration("lifecycle"));
        CoreRuntime runtime = runtime("lease-preinitialized", tracker, pluginClass -> preinitialized);

        try {
            runtime.createPlugin("lifecycle", configuration("lifecycle"));
            fail("A construction port must not return an initialized plugin");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("uninitialized"));
        }

        assertEquals(tracker.disposals.get(), 1,
            "A rejected preinitialized instance must be disposed during rollback");
        runtime.close();
        assertEquals(tracker.disposals.get(), 1);
    }

    @Test
    public void executionAndDisposalFailuresRemainSuppressedOnThePrimaryFailure() throws Exception {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-failure-precedence", tracker);
        DefaultPluginConfiguration config = configuration("lifecycle");
        config.setProperty("failExecute", "true");
        config.setProperty("failExecutionCleanup", "true");
        config.setProperty("failDispose", "true");

        RuntimeException primary;
        PluginInstanceLease lease = runtime.createPlugin("lifecycle", config);
        try (PluginInstanceLease ignored = lease) {
            lease.execute(new ScraperContext());
            fail("The configured execution failure must propagate");
            return;
        } catch (RuntimeException failure) {
            primary = failure;
        }

        assertSame(primary.getCause(), tracker.lastPlugin.get().executionFailure);
        assertEquals(tracker.lastPlugin.get().executionFailure.getSuppressed().length, 2);
        assertSame(tracker.lastPlugin.get().executionFailure.getSuppressed()[0],
            tracker.lastPlugin.get().executionCleanupFailure);
        assertSame(tracker.lastPlugin.get().executionFailure.getSuppressed()[1],
            tracker.lastPlugin.get().disposalFailure);
        assertEquals(primary.getSuppressed().length, 0);
        runtime.close();
    }

    @Test
    public void interruptedExecutionRestoresTheInterruptFlag() throws Exception {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-interrupted-execution", tracker);
        DefaultPluginConfiguration config = configuration("lifecycle");
        config.setProperty("blockExecution", "true");
        PluginInstanceLease lease = runtime.createPlugin("lifecycle", config);
        AtomicReference<Throwable> executionFailure = new AtomicReference<>();
        AtomicBoolean interruptRestored = new AtomicBoolean();
        Thread execution = new Thread(() -> {
            try {
                lease.execute(new ScraperContext());
            } catch (InterruptedException interrupted) {
                executionFailure.set(interrupted);
                interruptRestored.set(Thread.currentThread().isInterrupted());
            }
        }, "lease-interrupted-execution-flag");
        execution.start();
        assertTrue(tracker.executionEntered.await(5, TimeUnit.SECONDS));
        execution.interrupt();
        execution.join(5000);

        assertFalse(execution.isAlive());
        assertTrue(executionFailure.get() instanceof InterruptedException);
        assertTrue(interruptRestored.get());
        lease.close();
        runtime.close();
    }

    @Test
    public void runtimeCloseWaitsForPhysicalExitAndRejectsConcurrentExecutionAndCreation()
            throws Exception {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-drain", tracker);
        DefaultPluginConfiguration config = configuration("lifecycle");
        config.setProperty("blockExecution", "true");
        PluginInstanceLease lease = runtime.createPlugin("lifecycle", config);
        AtomicReference<Throwable> executionFailure = new AtomicReference<>();
        Thread execution = new Thread(() -> {
            try {
                lease.execute(new ScraperContext());
            } catch (Throwable failure) {
                executionFailure.set(failure);
            }
        }, "lease-execution");
        execution.start();
        assertTrue(tracker.executionEntered.await(5, TimeUnit.SECONDS),
            "Plugin execution did not enter the blocking section");

        try {
            lease.execute(new ScraperContext());
            fail("Concurrent execution on one lease must be rejected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("Concurrent"));
        }

        Thread closer = new Thread(runtime::close, "runtime-close");
        closer.start();
        awaitClosing(runtime);
        assertTrue(closer.isAlive(), "Runtime close must wait for physical plugin exit");
        try {
            runtime.createPlugin("lifecycle", configuration("lifecycle"));
            fail("A CLOSING runtime must reject new leases");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closing"));
        }

        tracker.releaseExecution.countDown();
        execution.join(5000);
        closer.join(5000);
        assertFalse(execution.isAlive());
        assertFalse(closer.isAlive());
        assertEquals(executionFailure.get(), null);
        assertEquals(tracker.disposals.get(), 1);
        assertFalse(runtime.isOpen());
        assertFalse(runtime.getEventPort().isOpen());
    }

    @Test
    public void interruptedRuntimeCloseRemainsClosingAndCanResume() throws Exception {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-interrupted-close", tracker);
        DefaultPluginConfiguration config = configuration("lifecycle");
        config.setProperty("blockExecution", "true");
        PluginInstanceLease lease = runtime.createPlugin("lifecycle", config);
        Thread execution = new Thread(() -> {
            try {
                lease.execute(new ScraperContext());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "lease-interrupted-execution");
        execution.start();
        assertTrue(tracker.executionEntered.await(5, TimeUnit.SECONDS));

        AtomicReference<Throwable> closeFailure = new AtomicReference<>();
        AtomicReference<Boolean> interruptRestored = new AtomicReference<>(false);
        Thread closer = new Thread(() -> {
            try {
                runtime.close();
            } catch (Throwable failure) {
                closeFailure.set(failure);
                interruptRestored.set(Thread.currentThread().isInterrupted());
            }
        }, "interrupted-runtime-close");
        closer.start();
        awaitClosing(runtime);
        closer.interrupt();
        closer.join(5000);

        assertFalse(closer.isAlive());
        assertTrue(closeFailure.get() instanceof IllegalStateException);
        assertTrue(interruptRestored.get(), "Close must restore the interrupt flag");
        assertTrue(runtime.getEventPort().isOpen(), "Event delivery must remain open while leases remain");
        assertFalse(runtime.getResourceManager().isClosed(),
            "Runtime resources must remain open while leases remain");
        assertEquals(tracker.disposals.get(), 0);

        tracker.releaseExecution.countDown();
        execution.join(5000);
        assertFalse(execution.isAlive());
        runtime.close();

        assertEquals(tracker.disposals.get(), 1);
        assertTrue(runtime.getResourceManager().isClosed());
        assertFalse(runtime.getEventPort().isOpen());
    }

    @Test
    public void runtimeDisposesLeasesLifoThenResourcesThenEventPort() {
        Tracker tracker = new Tracker();
        CoreRuntime runtime = runtime("lease-lifo", tracker);
        runtime.getResourceManager().register("order-marker", () -> {
            tracker.events.add("resource");
            tracker.resourceSawEventOpen = runtime.getEventPort().isOpen();
        });

        runtime.createPlugin("lifecycle", configuration("lifecycle"));
        runtime.createPlugin("lifecycle", configuration("lifecycle"));
        runtime.close();

        assertEquals(tracker.events, List.of("plugin-2", "plugin-1", "resource"));
        assertTrue(tracker.disposalsSawDependenciesOpen);
        assertTrue(tracker.resourceSawEventOpen);
        assertTrue(runtime.getResourceManager().isClosed());
        assertFalse(runtime.getEventPort().isOpen());
    }

    @Test
    public void hostSuppliedEventPortAndResourceManagerRemainBorrowed() {
        Tracker tracker = new Tracker();
        SynchronousRuntimeEventPort hostEvents = new SynchronousRuntimeEventPort();
        RuntimeResourceManager hostResources = new RuntimeResourceManager();
        AtomicInteger hostResourceClose = new AtomicInteger();
        hostResources.register("borrowed", () -> hostResourceClose.incrementAndGet());

        CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId("lease-borrowed")
            .eventPort(hostEvents)
            .resourceManager(hostResources)
            .constructionPort(pluginClass -> new LifecyclePlugin(tracker, 1))
            .build();
        runtime.close();

        assertTrue(hostEvents.isOpen());
        assertFalse(hostResources.isClosed());
        assertEquals(hostResourceClose.get(), 0);
        hostEvents.close();
        hostResources.close();
        assertEquals(hostResourceClose.get(), 1);
    }

    private static CoreRuntime runtime(String runtimeId, Tracker tracker) {
        AtomicInteger ids = new AtomicInteger();
        return runtime(runtimeId, tracker, pluginClass -> new LifecyclePlugin(tracker, ids.incrementAndGet()));
    }

    private static CoreRuntime runtime(String runtimeId, Tracker tracker, PluginConstructionPort port) {
        CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId(runtimeId)
            .dispatchGeneration(generation(runtimeId))
            .localNameDispatchOnlyForTests()
            .constructionPort(port)
            .build();
        tracker.runtime = runtime;
        return runtime;
    }

    private static ImmutablePluginDispatchGeneration generation(String runtimeId) {
        return ImmutablePluginDispatchGeneration.builder()
            .put("lifecycle", LifecyclePlugin.class)
            .put("parent", LifecyclePlugin.class)
            .put("child", LifecyclePlugin.class)
            .buildForRuntime(runtimeId);
    }

    private static DefaultPluginConfiguration configuration(String elementName) {
        return new DefaultPluginConfiguration(elementName, "urn:test", elementName);
    }

    private static void awaitClosing(CoreRuntime runtime) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (runtime.isOpen() && System.nanoTime() < deadline) {
            Thread.yield();
        }
        assertFalse(runtime.isOpen(), "Runtime did not enter CLOSING");
    }

    private static void awaitCollection(WeakReference<?> reference) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (reference.get() != null && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(20L);
        }
        assertTrue(reference.get() == null,
            "A closed plugin delegate must not be strongly retained by CoreRuntime");
    }

    private static final class Tracker {
        private final AtomicInteger executionCleanups = new AtomicInteger();
        private final AtomicInteger disposals = new AtomicInteger();
        private final AtomicReference<LifecyclePlugin> lastPlugin = new AtomicReference<>();
        private final List<LifecyclePlugin> plugins = Collections.synchronizedList(new ArrayList<>());
        private final CountDownLatch executionEntered = new CountDownLatch(1);
        private final CountDownLatch releaseExecution = new CountDownLatch(1);
        private final List<String> events = Collections.synchronizedList(new ArrayList<>());
        private volatile CoreRuntime runtime;
        private volatile boolean disposalsSawDependenciesOpen = true;
        private volatile boolean resourceSawEventOpen;
    }

    public static final class LifecyclePlugin extends AbstractPlugin {
        private final Tracker tracker;
        private final int id;
        private boolean failInitialization;
        private boolean failExecution;
        private boolean failExecutionCleanup;
        private boolean failDisposal;
        private boolean blockExecution;
        private final IllegalStateException executionFailure = new IllegalStateException("execution failure");
        private final IllegalStateException executionCleanupFailure =
            new IllegalStateException("execution cleanup failure");
        private final IllegalStateException disposalFailure = new IllegalStateException("disposal failure");

        private LifecyclePlugin(Tracker tracker, int id) {
            this.tracker = tracker;
            this.id = id;
            tracker.lastPlugin.set(this);
            tracker.plugins.add(this);
        }

        @Override
        protected void doInitialize(PluginConfiguration configuration) throws PluginException {
            failInitialization = "true".equals(configuration.getProperty("failInit"));
            failExecution = "true".equals(configuration.getProperty("failExecute"));
            failExecutionCleanup = "true".equals(configuration.getProperty("failExecutionCleanup"));
            failDisposal = "true".equals(configuration.getProperty("failDispose"));
            blockExecution = "true".equals(configuration.getProperty("blockExecution"));
            if (failInitialization) {
                throw new PluginException("initialization failure");
            }
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
            if (blockExecution) {
                tracker.executionEntered.countDown();
                tracker.releaseExecution.await();
            }
            if (failExecution) {
                throw executionFailure;
            }
            PluginConfiguration configuration = getConfiguration();
            if (configuration != null && Boolean.TRUE.equals(configuration.hasChildren())) {
                return createBodyExecutor(context).executeBody(configuration, context);
            }
            return new NodeVariable("ok");
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // No additional constraints for this lifecycle test plugin.
        }

        @Override
        protected void doCleanup() {
            tracker.executionCleanups.incrementAndGet();
            if (failExecutionCleanup) {
                throw executionCleanupFailure;
            }
        }

        @Override
        protected void doDispose() {
            tracker.disposals.incrementAndGet();
            tracker.events.add("plugin-" + id);
            CoreRuntime runtime = tracker.runtime;
            if (runtime != null) {
                tracker.disposalsSawDependenciesOpen &= !runtime.getResourceManager().isClosed()
                    && runtime.getEventPort().isOpen();
            }
            if (failDisposal) {
                throw disposalFailure;
            }
        }

        @Override
        public PluginMetadata getMetadata() {
            return null;
        }
    }

    private static final class StubConfig implements Config {
        private final PluginConfigurationTree tree;

        private StubConfig(PluginConfigurationTree tree) {
            this.tree = tree;
        }

        @Override
        public Version getVersion() {
            return Version.v2;
        }

        @Override
        public ConfigSource getConfigSource() {
            return null;
        }

        @Override
        public PluginConfigurationTree getConfigurationTree() {
            return tree;
        }

        @Override
        public void reload() {
            // no-op
        }
    }
}
