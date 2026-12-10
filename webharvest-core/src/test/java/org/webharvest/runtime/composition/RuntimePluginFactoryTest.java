/*
 Copyright (c) 2006-2026 the original author or authors.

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

package org.webharvest.runtime.composition;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;

/**
 * Contracts for generation-bound runtime plugin construction.
 */
public class RuntimePluginFactoryTest {

    private final List<PluginInstanceLease> leases = new ArrayList<>();

    @AfterMethod
    public void closeLeases() {
        for (int i = leases.size() - 1; i >= 0; i--) {
            leases.get(i).close();
        }
        leases.clear();
    }

    private PluginInstanceLease track(RuntimePluginFactory factory,
                                      String elementName,
                                      org.webharvest.plugin.PluginConfiguration configuration) {
        PluginInstanceLease lease = factory.create(elementName, configuration);
        leases.add(lease);
        return lease;
    }

    @Test
    public void standaloneOwnerDoesNotStronglyRetainClosedPluginDelegates() throws InterruptedException {
        AtomicReference<WeakReference<Plugin>> captured = new AtomicReference<>();
        PluginConstructionPort port = pluginClass -> {
            Plugin plugin = new ReflectivePluginConstructionPort().create(pluginClass);
            captured.set(new WeakReference<>(plugin));
            return plugin;
        };
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("standalone-weak-retention");
        RuntimePluginFactory factory = new RuntimePluginFactory(generation, port);
        DefaultPluginConfiguration config = new DefaultPluginConfiguration(
            "set-var", "http://org.webharvest/schema/2.1/core", "set-var");
        config.setProperty("var", "weak");
        config.setProperty("value", "retention");

        PluginInstanceLease lease = factory.create("set-var", config);
        WeakReference<Plugin> delegate = captured.get();
        lease.close();
        awaitCollection(delegate);
    }

    @Test
    public void standaloneOwnerRejectsStillReachableDisposedInstanceReuse() {
        SetVarPlugin reused = new SetVarPlugin();
        RuntimePluginFactory factory = new RuntimePluginFactory(
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("standalone-reuse"),
            pluginClass -> reused);
        DefaultPluginConfiguration config = new DefaultPluginConfiguration(
            "set-var", "http://org.webharvest/schema/2.1/core", "set-var");
        config.setProperty("var", "reuse");
        config.setProperty("value", "guarded");

        PluginInstanceLease first = factory.create("set-var", config);
        first.close();
        try {
            factory.create("set-var", config);
            fail("A still-reachable disposed instance must remain rejected by identity");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("reused"));
        }
    }

    private static void awaitCollection(WeakReference<?> reference) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (reference.get() != null && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(20L);
        }
        assertTrue(reference.get() == null,
            "A closed plugin delegate must not be strongly retained by the standalone owner");
    }

    @Test
    public void createsAliasMappedPluginsThroughPinnedGeneration() {
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("factory-test");
        AtomicInteger constructions = new AtomicInteger();
        PluginConstructionPort port = pluginClass -> {
            constructions.incrementAndGet();
            return new ReflectivePluginConstructionPort().create(pluginClass);
        };
        RuntimePluginFactory factory = new RuntimePluginFactory(generation, port);

        DefaultPluginConfiguration config = new DefaultPluginConfiguration(
            "set-var", "http://org.webharvest/schema/2.1/core", "set-var");
        config.setProperty("var", "x");
        config.setProperty("value", "1");

        Plugin plugin = track(factory, "set-var", config);
        assertEquals(plugin.getMetadata().getElementName(), "set-var");
        assertEquals(constructions.get(), 1);
        assertEquals(factory.getGeneration().getGenerationId().getRuntimeId(), "factory-test");
    }

    @Test
    public void createsHistoricalBodyAndThenWrappersThroughPinnedGeneration() {
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("wrapper-test");
        RuntimePluginFactory factory =
            new RuntimePluginFactory(generation, new ReflectivePluginConstructionPort());
        DefaultPluginConfiguration bodyConfig = new DefaultPluginConfiguration(
            "body", "http://web-harvest.sourceforge.net/schema/2.0/core", "body");
        DefaultPluginConfiguration thenConfig = new DefaultPluginConfiguration(
            "then", "http://web-harvest.sourceforge.net/schema/1.0/config", "then");

        bodyConfig.setChildren(Collections.singletonList(textConfiguration("body-result")));
        thenConfig.setChildren(Collections.singletonList(textConfiguration("then-result")));

        ScraperContext context = new ScraperContext();
        context.setPluginFactory(factory);

        Plugin body = track(factory, "body", bodyConfig);
        Plugin then = track(factory, "then", thenConfig);
        assertTrue(body instanceof PluginInstanceLease);
        assertTrue(then instanceof PluginInstanceLease);

        try {
            assertEquals(body.execute(context).toString(), "body-result");
            assertEquals(then.execute(context).toString(), "then-result");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Historical body wrapper execution was interrupted", interrupted);
        }
        DefaultPluginConfiguration ifConfig = new DefaultPluginConfiguration(
            "if", "http://web-harvest.sourceforge.net/schema/1.0/config", "if");
        ifConfig.setProperty("condition", "true");
        ifConfig.setChildren(Collections.singletonList(thenConfig));
        DefaultPluginConfiguration tryConfig = new DefaultPluginConfiguration(
            "try", "http://web-harvest.sourceforge.net/schema/2.0/core", "try");
        tryConfig.setChildren(Collections.singletonList(bodyConfig));

        try {
            assertEquals(track(factory, "if", ifConfig).execute(context).toString(), "then-result");
            assertEquals(track(factory, "try", tryConfig).execute(context).toString(), "body-result");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Historical parent branch execution was interrupted", interrupted);
        }
    }

    private DefaultPluginConfiguration textConfiguration(String text) {
        DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
            "constant", "http://org.webharvest/schema/2.1/core", "constant");
        configuration.setProperty("_textContent", text);
        return configuration;
    }
    @Test
    public void executesHistoricalVariableElementSpellingsWithTheirDistinctSemantics() {
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("variable-compatibility-test");
        RuntimePluginFactory factory =
            new RuntimePluginFactory(generation, new ReflectivePluginConstructionPort());
        ScraperContext context = new ScraperContext();
        context.setPluginFactory(factory);

        DefaultPluginConfiguration definition = new DefaultPluginConfiguration(
            "var-def", "http://web-harvest.sourceforge.net/schema/1.0/config", "var-def");
        definition.setProperty("name", "legacy");
        definition.setProperty("_textContent", "defined-value");

        DefaultPluginConfiguration reference = new DefaultPluginConfiguration(
            "var", "http://org.webharvest/schema/2.1/core", "var");
        reference.setProperty("var", "legacy");

        DefaultPluginConfiguration legacyReference = new DefaultPluginConfiguration(
            "var", "http://web-harvest.sourceforge.net/schema/1.0/config", "var");
        legacyReference.setProperty("name", "legacy");
        legacyReference.setProperty("var", "legacy");

        DefaultPluginConfiguration assignment = new DefaultPluginConfiguration(
            "set", "http://web-harvest/schema/2.0/core", "set");
        assignment.setProperty("var", "legacy");
        assignment.setProperty("value", "updated-value");

        try {
            Plugin definePlugin = track(factory, "var-def", definition);
            Plugin referencePlugin = track(factory, "var", reference);
            Plugin legacyReferencePlugin = track(factory, "var", legacyReference);
            Plugin setPlugin = track(factory, "set", assignment);

            assertTrue(definePlugin instanceof PluginInstanceLease);
            assertTrue(referencePlugin instanceof PluginInstanceLease);
            assertTrue(legacyReferencePlugin instanceof PluginInstanceLease);
            assertTrue(setPlugin instanceof PluginInstanceLease);

            assertEquals(definePlugin.execute(context).toString(), "defined-value");
            assertEquals(referencePlugin.execute(context).toString(), "defined-value");
            assertEquals(legacyReferencePlugin.execute(context).toString(), "defined-value");
            DefaultPluginConfiguration missingRead = new DefaultPluginConfiguration(
                "var", "http://org.webharvest/schema/2.1/core", "var");
            missingRead.setProperty("var", "notDefined");
            try {
                track(factory, "var", missingRead).execute(context);
                fail("A historical var element must fail when its variable is undefined");
            } catch (RuntimeException expected) {
                assertTrue(expected.getMessage() != null);
            }
            assertEquals(setPlugin.execute(context).toString(), "updated-value");
            assertEquals(context.getVar("legacy").toString(), "updated-value");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Historical variable XML execution was interrupted", interrupted);
        }
    }

    @Test
    public void preservesHistoricalVariableDefaultAndOverwriteSemantics() {
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("variable-default-test");
        RuntimePluginFactory factory =
            new RuntimePluginFactory(generation, new ReflectivePluginConstructionPort());
        ScraperContext context = new ScraperContext();
        context.setPluginFactory(factory);
        context.setLocalVar("kept", new org.webharvest.runtime.variables.NodeVariable("original"));

        DefaultPluginConfiguration definition = new DefaultPluginConfiguration(
            "var-def", "http://web-harvest.sourceforge.net/schema/1.0/config", "var-def");
        definition.setProperty("name", "kept");
        definition.setProperty("_textContent", "replacement");
        definition.setProperty("overwrite", "false");

        DefaultPluginConfiguration defaultSugar = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        defaultSugar.setProperty("var", "kept");
        defaultSugar.setProperty("default", "unused-fallback");

        context.setLocalVar("empty", org.webharvest.runtime.variables.EmptyVariable.INSTANCE);
        DefaultPluginConfiguration emptyReferenceDefault = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        emptyReferenceDefault.setProperty("var", "emptyReference");
        emptyReferenceDefault.setProperty("value", "${empty}");
        emptyReferenceDefault.setProperty("default", "fallback");

        DefaultPluginConfiguration defaultedDefinition = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        defaultedDefinition.setProperty("var", "definedWithDefault");
        defaultedDefinition.setProperty("value", "${missing}");
        defaultedDefinition.setProperty("default", "fallback");

        DefaultPluginConfiguration defaultedAssignment = new DefaultPluginConfiguration(
            "set", "http://web-harvest.sourceforge.net/schema/2.0/core", "set");
        defaultedAssignment.setProperty("var", "kept");
        defaultedAssignment.setProperty("value", "${missing}");
        defaultedAssignment.setProperty("default", "fallback");

        DefaultPluginConfiguration bodyAssignment = new DefaultPluginConfiguration(
            "set", "http://web-harvest.sourceforge.net/schema/2.0/core", "set");
        bodyAssignment.setProperty("var", "bodyTarget");
        bodyAssignment.setChildren(Collections.singletonList(textConfiguration("body-value")));

        try {
            assertEquals(track(factory, "var-def", definition).execute(context).toString(), "original");
            assertEquals(context.getVar("kept").toString(), "original");
            assertEquals(track(factory, "def", defaultSugar).execute(context).toString(), "original");
            assertEquals(track(factory, "def", emptyReferenceDefault).execute(context).toString(), "fallback");
            assertEquals(context.getVar("emptyReference").toString(), "fallback");
            assertEquals(track(factory, "def", defaultedDefinition).execute(context).toString(), "fallback");
            assertEquals(context.getVar("definedWithDefault").toString(), "fallback");
            assertEquals(track(factory, "set", defaultedAssignment).execute(context).toString(), "fallback");
            assertEquals(context.getVar("kept").toString(), "fallback");
            assertEquals(track(factory, "set", bodyAssignment).execute(context).toString(), "body-value");
            assertEquals(context.getVar("bodyTarget").toString(), "body-value");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Historical variable default/overwrite execution was interrupted", interrupted);
        }
    }

    @Test
    public void coversHistoricalDefinitionOverwriteAndValidationBranches() throws Exception {
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().buildForRuntime("variable-overwrite-branches");
        RuntimePluginFactory factory =
            new RuntimePluginFactory(generation, new ReflectivePluginConstructionPort());
        ScraperContext context = new ScraperContext();
        context.setPluginFactory(factory);
        context.setLocalVar("overwriteTarget", new org.webharvest.runtime.variables.NodeVariable("before"));

        DefaultPluginConfiguration overwriteTrue = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        overwriteTrue.setProperty("var", "overwriteTarget");
        overwriteTrue.setProperty("value", "after");
        overwriteTrue.setProperty("overwrite", "true");

        DefaultPluginConfiguration overwriteFalseWithoutExisting = new DefaultPluginConfiguration(
            "var-def", "http://web-harvest.sourceforge.net/schema/1.0/config", "var-def");
        overwriteFalseWithoutExisting.setProperty("name", "createdWithoutExisting");
        overwriteFalseWithoutExisting.setProperty("_textContent", "created");
        overwriteFalseWithoutExisting.setProperty("overwrite", "false");

        DefaultPluginConfiguration conflictingNames = new DefaultPluginConfiguration(
            "var-def", "http://web-harvest.sourceforge.net/schema/1.0/config", "var-def");
        conflictingNames.setProperty("name", "legacyName");
        conflictingNames.setProperty("var", "currentName");

        DefaultPluginConfiguration missingReference = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        missingReference.setProperty("var", "missingReference");
        missingReference.setProperty("value", "${notDefined}");

        DefaultPluginConfiguration literalValue = new DefaultPluginConfiguration(
            "def", "http://org.webharvest/schema/2.1/core", "def");
        literalValue.setProperty("var", "literalValue");
        literalValue.setProperty("value", "literal");

        assertEquals(track(factory, "def", overwriteTrue).execute(context).toString(), "after");
        assertEquals(context.getVar("overwriteTarget").toString(), "after");
        assertEquals(track(factory, "var-def", overwriteFalseWithoutExisting).execute(context).toString(), "created");
        assertEquals(context.getVar("createdWithoutExisting").toString(), "created");

        try {
            track(factory, "var-def", conflictingNames).execute(context);
            fail("Conflicting historical and current variable attributes must be rejected");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() != null);
        }

        try {
            track(factory, "def", missingReference).execute(context);
            fail("A missing direct variable reference without a default must fail");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() != null);
        }

        assertEquals(track(factory, "def", literalValue).execute(context).toString(), "literal");
    }

    @Test
    public void rejectsUnmappedElementNamesDeterministically() {
        ImmutablePluginDispatchGeneration generation =
            ImmutablePluginDispatchGeneration.builder()
                .put("set-var", SetVarPlugin.class)
                .buildForRuntime("factory-test");
        RuntimePluginFactory factory =
            new RuntimePluginFactory(generation, new ReflectivePluginConstructionPort());

        try {
            factory.create("unknown-element", null);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("unknown-element"));
        }
    }

    @Test
    public void reflectivePortRequiresPublicNoArgConstructor() {
        ReflectivePluginConstructionPort port = new ReflectivePluginConstructionPort();
        try {
            port.create(null);
            fail("Expected NullPointerException or IllegalArgumentException");
        } catch (RuntimeException expected) {
            assertTrue(expected instanceof NullPointerException
                || expected instanceof IllegalArgumentException);
        }
    }
}
