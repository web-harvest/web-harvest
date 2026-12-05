package org.webharvest.definition;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.core.HttpPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.core.XPathPlugin;
import org.webharvest.plugin.core.XsltPlugin;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.registry.RegistryGenerationId;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/**
 * Publish and copy-on-write contracts for {@link CorePluginRegistry}.
 */
public class CorePluginRegistryGenerationTest {

    @BeforeMethod
    public void setUp() {
        CorePluginsRegistrar.reset();
    }

    @AfterMethod
    public void tearDown() {
        CorePluginsRegistrar.reset();
    }

    @Test
    public void bootstrapPublishesOneAtomicGenerationWithFortyEightMappings() {
        CorePluginsRegistrar.registerCorePlugins();

        CorePluginRegistry registry = CorePluginRegistry.getInstance();
        ImmutablePluginDispatchGeneration generation = registry.getPublishedGeneration();
        RegistryGenerationId generationId = registry.getPublishedGenerationId();

        assertEquals(generation.size(), 48);
        assertEquals(generationId, generation.getGenerationId());
        assertTrue(registry.isPluginRegistered("http"));
        assertEquals(registry.getPluginClass("set-var"), SetVarPlugin.class);
        assertNotNull(generationId.getValue());
        assertFalse("empty".equals(generationId.getValue()));
    }

    @Test
    public void registerMappingPublishesNewGenerationWithoutMutatingPrevious() {
        ImmutablePluginDispatchGeneration first = ImmutablePluginDispatchGeneration.builder()
            .put("http", HttpPlugin.class)
            .build();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();
        registry.publish(first);

        ImmutablePluginDispatchGeneration observedBefore = registry.getPublishedGeneration();
        registry.registerMapping(null, XPathPlugin.class, "xpath");
        ImmutablePluginDispatchGeneration observedAfter = registry.getPublishedGeneration();

        assertEquals(observedBefore.size(), 1);
        assertNull(observedBefore.getPluginClass("xpath"),
            "Previous generation reference must remain immutable");
        assertEquals(observedAfter.size(), 2);
        assertEquals(observedAfter.getPluginClass("xpath"), XPathPlugin.class);
        assertFalse(observedBefore.getGenerationId().equals(observedAfter.getGenerationId()));
    }

    @Test
    public void publishRejectsNullGeneration() {
        try {
            CorePluginRegistry.getInstance().publish(null);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void clearPublishesEmptyGenerationWithoutRegistrarReset() {
        CorePluginsRegistrar.registerCorePlugins();
        CorePluginRegistry registry = CorePluginRegistry.getInstance();
        assertEquals(registry.getPublishedGeneration().size(), 48);

        registry.clear();
        assertEquals(registry.getPublishedGeneration().size(), 0);
        assertEquals(registry.getPublishedGenerationId().getValue(), "empty");

        // Registrar still believes bootstrap completed; clear alone must not re-register.
        CorePluginsRegistrar.registerCorePlugins();
        assertEquals(registry.getPublishedGeneration().size(), 0,
            "clear() without reset() must leave registrar idempotency guard set");
    }

    @Test
    public void concurrentReadersNeverObservePartialBootstrap() throws Exception {
        final CorePluginRegistry registry = CorePluginRegistry.getInstance();
        final int readers = 6;
        final CyclicBarrier ready = new CyclicBarrier(readers + 1);
        final CountDownLatch published = new CountDownLatch(1);
        final CountDownLatch readersDone = new CountDownLatch(readers);
        final AtomicInteger validSnapshots = new AtomicInteger();
        final AtomicReference<AssertionError> failure = new AtomicReference<AssertionError>();

        for (int i = 0; i < readers; i++) {
            Thread reader = new Thread(new Runnable() {
                public void run() {
                    try {
                        ready.await(5, TimeUnit.SECONDS);
                        int postPublishSamples = 0;
                        while (postPublishSamples < 200) {
                            ImmutablePluginDispatchGeneration snapshot =
                                registry.getPublishedGeneration();
                            int size = snapshot.size();
                            if (size != 0 && size != 48) {
                                throw new AssertionError(
                                    "Observed partial generation size=" + size);
                            }
                            if (size == 48) {
                                validSnapshots.incrementAndGet();
                                assertEquals(snapshot.getPluginClass("http"), HttpPlugin.class);
                                assertEquals(snapshot.getPluginClass("xslt"), XsltPlugin.class);
                            }
                            if (published.getCount() == 0) {
                                postPublishSamples++;
                            }
                        }
                    } catch (AssertionError assertionError) {
                        failure.compareAndSet(null, assertionError);
                    } catch (Exception exception) {
                        failure.compareAndSet(null,
                            new AssertionError("reader failed: " + exception.getMessage()));
                    } finally {
                        readersDone.countDown();
                    }
                }
            }, "core-registry-reader-" + i);
            reader.start();
        }

        ready.await(5, TimeUnit.SECONDS);
        CorePluginsRegistrar.registerCorePlugins();
        published.countDown();

        assertTrue(readersDone.await(10, TimeUnit.SECONDS), "Readers must finish");
        assertNull(failure.get(), failure.get() == null ? "" : failure.get().getMessage());
        assertTrue(validSnapshots.get() > 0, "At least one reader must observe the published 48-set");
        assertEquals(registry.getPublishedGeneration().size(), 48);
    }
}
