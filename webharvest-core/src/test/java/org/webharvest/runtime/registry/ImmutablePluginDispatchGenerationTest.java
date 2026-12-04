package org.webharvest.runtime.registry;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.HttpPlugin;
import org.webharvest.plugin.core.XPathPlugin;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/**
 * Contracts for immutable core plugin dispatch generations.
 */
public class ImmutablePluginDispatchGenerationTest {

    @Test
    public void emptyGenerationHasStableIdentityAndNoMappings() {
        ImmutablePluginDispatchGeneration empty = ImmutablePluginDispatchGeneration.empty();

        assertEquals(empty.size(), 0);
        assertFalse(empty.contains("http"));
        assertNull(empty.getPluginClass("http"));
        assertTrue(empty.getElementNames().isEmpty());
        assertNotNull(empty.getGenerationId());
        assertEquals(empty.getGenerationId().getRuntimeId(), "core-dispatch");
        assertEquals(empty.getGenerationId().getValue(), "empty");
    }

    @Test
    public void builderProducesImmutableSnapshotWithDeterministicDigest() {
        ImmutablePluginDispatchGeneration first = ImmutablePluginDispatchGeneration.builder()
            .put("http", HttpPlugin.class)
            .put("xpath", XPathPlugin.class)
            .build();
        ImmutablePluginDispatchGeneration second = ImmutablePluginDispatchGeneration.builder()
            .put("xpath", XPathPlugin.class)
            .put("http", HttpPlugin.class)
            .build();

        assertEquals(first.size(), 2);
        assertEquals(first.getPluginClass("http"), HttpPlugin.class);
        assertEquals(first.getPluginClass("xpath"), XPathPlugin.class);
        assertEquals(first.getGenerationId(), second.getGenerationId(),
            "Same mapping set must yield the same content digest regardless of put order");

        Map<String, Class<? extends Plugin>> view = first.asMap();
        try {
            view.put("extra", HttpPlugin.class);
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // immutable view
        }
    }

    @Test
    public void buildForRuntimeScopesGenerationIdentityToOwningRuntime() {
        ImmutablePluginDispatchGeneration first = ImmutablePluginDispatchGeneration.builder()
            .put("http", HttpPlugin.class)
            .buildForRuntime("runtime-one");
        ImmutablePluginDispatchGeneration second = ImmutablePluginDispatchGeneration.builder()
            .put("http", HttpPlugin.class)
            .buildForRuntime("runtime-two");

        assertEquals(first.getGenerationId().getValue(), second.getGenerationId().getValue());
        assertEquals(first.getGenerationId().getRuntimeId(), "runtime-one");
        assertEquals(second.getGenerationId().getRuntimeId(), "runtime-two");
        assertFalse(first.getGenerationId().equals(second.getGenerationId()));
    }

    @Test
    public void builderFromCopiesPreviousAndCanExtend() {
        ImmutablePluginDispatchGeneration base = ImmutablePluginDispatchGeneration.builder()
            .put("http", HttpPlugin.class)
            .build();
        ImmutablePluginDispatchGeneration extended = ImmutablePluginDispatchGeneration.builderFrom(base)
            .put("xpath", XPathPlugin.class)
            .build();

        assertEquals(base.size(), 1);
        assertEquals(extended.size(), 2);
        assertEquals(extended.getPluginClass("http"), HttpPlugin.class);
        assertEquals(extended.getPluginClass("xpath"), XPathPlugin.class);
        assertFalse(base.getGenerationId().equals(extended.getGenerationId()));
    }

    @Test
    public void builderRejectsNullOrBlankInputs() {
        ImmutablePluginDispatchGeneration.Builder builder = ImmutablePluginDispatchGeneration.builder();
        expectIllegalArgument(new Runnable() {
            public void run() {
                builder.put(null, HttpPlugin.class);
            }
        });
        expectIllegalArgument(new Runnable() {
            public void run() {
                builder.put("  ", HttpPlugin.class);
            }
        });
        expectIllegalArgument(new Runnable() {
            public void run() {
                builder.put("http", null);
            }
        });
    }

    @Test
    public void concurrentReadersObserveStableGenerationWithoutPartialMutation()
            throws Exception {
        final ImmutablePluginDispatchGeneration generation = ImmutablePluginDispatchGeneration.builder()
            .put("http", HttpPlugin.class)
            .put("xpath", XPathPlugin.class)
            .build();

        final int readers = 8;
        final CountDownLatch start = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(readers);
        final AtomicReference<AssertionError> failure = new AtomicReference<AssertionError>();

        for (int i = 0; i < readers; i++) {
            Thread reader = new Thread(new Runnable() {
                public void run() {
                    try {
                        start.await(5, TimeUnit.SECONDS);
                        for (int sample = 0; sample < 200; sample++) {
                            assertEquals(generation.size(), 2);
                            assertEquals(generation.getPluginClass("http"), HttpPlugin.class);
                            assertEquals(generation.getPluginClass("xpath"), XPathPlugin.class);
                            assertEquals(generation.getElementNames().size(), 2);
                        }
                    } catch (AssertionError assertionError) {
                        failure.compareAndSet(null, assertionError);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        failure.compareAndSet(null, new AssertionError("reader interrupted"));
                    } finally {
                        done.countDown();
                    }
                }
            }, "dispatch-gen-reader-" + i);
            reader.start();
        }

        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS), "Readers must finish");
        assertNull(failure.get(), failure.get() == null ? "" : failure.get().getMessage());
    }

    private static void expectIllegalArgument(Runnable action) {
        try {
            action.run();
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}
