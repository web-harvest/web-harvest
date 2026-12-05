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
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.DefPlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.variables.Variable;


/**
 * Foundation contracts for the #422 plain-Java CoreRuntime composition seam.
 */
public class CoreRuntimeCompositionTest {

    @Test
    public void plainJavaBootstrapOwnsCoreDispatchWithoutStaticInjection() {
        AtomicInteger constructions = new AtomicInteger();
        PluginConstructionPort port = pluginClass -> {
            constructions.incrementAndGet();
            return new ReflectivePluginConstructionPort().create(pluginClass);
        };

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("plain-boot")
                .constructionPort(port)
                .build()) {
            assertTrue(runtime.isOpen());
            assertEquals(runtime.getRuntimeId(), "plain-boot");
            assertEquals(runtime.getDispatchGeneration().size(), 49);
            assertEquals(
                runtime.getDispatchGeneration().getPluginClass("set-var"),
                SetVarPlugin.class);
            assertEquals(
                runtime.getDispatchGeneration().getGenerationId().getRuntimeId(),
                "plain-boot");
            assertTrue(runtime.getEventPort().isOpen());
            assertSame(runtime.getPluginFactory().getGeneration(), runtime.getDispatchGeneration());

            DefaultPluginConfiguration config = new DefaultPluginConfiguration(
                "set-var", "http://org.webharvest/schema/2.1/core", "set-var");
            config.setProperty("var", "x");
            config.setProperty("value", "1");
            assertTrue(runtime.createPlugin("set-var", config) instanceof SetVarPlugin);
            assertEquals(constructions.get(), 1);
        }
    }

    @Test
    public void rootAndNestedPluginsShareOneRuntimeOwnedFactory() throws Exception {
        AtomicInteger constructions = new AtomicInteger();
        PluginConstructionPort port = pluginClass -> {
            constructions.incrementAndGet();
            return new ReflectivePluginConstructionPort().create(pluginClass);
        };

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("factory-parity")
                .constructionPort(port)
                .build()) {
            RuntimePluginFactory factory = runtime.getPluginFactory();

            DefaultPluginConfiguration rootConfig = new DefaultPluginConfiguration(
                "def", "http://org.webharvest/schema/2.1/core", "def");
            rootConfig.setProperty("var", "greeting");
            rootConfig.setProperty("value", "hello");

            DefaultPluginConfiguration nestedConfig = new DefaultPluginConfiguration(
                "set-var", "http://org.webharvest/schema/2.1/core", "set-var");
            nestedConfig.setProperty("var", "greeting");
            nestedConfig.setProperty("value", "hello-nested");

            Plugin root = factory.create("def", rootConfig);
            Plugin nested = factory.create("set-var", nestedConfig);

            assertTrue(root instanceof DefPlugin);
            assertTrue(nested instanceof SetVarPlugin);
            assertEquals(constructions.get(), 2);

            ScraperContext context = new ScraperContext();
            Variable rootResult = root.execute(context);
            assertEquals(rootResult.toString(), "hello");
            assertEquals(context.getVar("greeting").toString(), "hello");

            Variable nestedResult = nested.execute(context);
            assertEquals(nestedResult.toString(), "hello-nested");
            assertEquals(context.getVar("greeting").toString(), "hello-nested");

            Plugin viaRuntime = runtime.createPlugin("set-var", nestedConfig);
            assertTrue(viaRuntime instanceof SetVarPlugin);
            assertEquals(constructions.get(), 3);
        }
    }

    @Test
    public void independentRuntimeFactoriesUseTheirOwnConstructionPorts() {
        AtomicInteger firstConstructions = new AtomicInteger();
        AtomicInteger secondConstructions = new AtomicInteger();
        PluginConstructionPort firstPort = pluginClass -> {
            firstConstructions.incrementAndGet();
            return new ReflectivePluginConstructionPort().create(pluginClass);
        };
        PluginConstructionPort secondPort = pluginClass -> {
            secondConstructions.incrementAndGet();
            return new ReflectivePluginConstructionPort().create(pluginClass);
        };

        try (CoreRuntime first = CoreRuntime.builder()
                    .runtimeId("construction-port-first")
                    .constructionPort(firstPort)
                    .build();
             CoreRuntime second = CoreRuntime.builder()
                    .runtimeId("construction-port-second")
                    .constructionPort(secondPort)
                    .build()) {
            DefaultPluginConfiguration firstConfig = new DefaultPluginConfiguration(
                "def", "http://org.webharvest/schema/2.1/core", "def");
            firstConfig.setProperty("var", "first");
            firstConfig.setProperty("value", "one");
            DefaultPluginConfiguration secondConfig = new DefaultPluginConfiguration(
                "def", "http://org.webharvest/schema/2.1/core", "def");
            secondConfig.setProperty("var", "second");
            secondConfig.setProperty("value", "two");

            assertTrue(first.createPlugin("def", firstConfig) instanceof DefPlugin);
            assertTrue(second.createPlugin("def", secondConfig) instanceof DefPlugin);
            assertEquals(firstConstructions.get(), 1);
            assertEquals(secondConstructions.get(), 1);
        }
    }

    @Test
    public void independentRuntimesDoNotShareMutableCompositionState() {
        List<Object> firstEvents = new ArrayList<Object>();
        List<Object> secondEvents = new ArrayList<Object>();

        try (CoreRuntime first = CoreRuntime.builder().runtimeId("runtime-a").build();
             CoreRuntime second = CoreRuntime.builder().runtimeId("runtime-b").build()) {

            assertFalse(first.getRuntimeId().equals(second.getRuntimeId()));
            assertFalse(first.getDispatchGeneration().getGenerationId()
                .equals(second.getDispatchGeneration().getGenerationId()));
            assertEquals(first.getDispatchGeneration().size(), second.getDispatchGeneration().size());

            first.getEventPort().subscribe(String.class, firstEvents::add);
            second.getEventPort().subscribe(String.class, secondEvents::add);

            first.getEventPort().publish("from-a");
            second.getEventPort().publish("from-b");

            assertEquals(firstEvents, List.of("from-a"));
            assertEquals(secondEvents, List.of("from-b"));

            AtomicInteger firstClosed = new AtomicInteger();
            AtomicInteger secondClosed = new AtomicInteger();
            first.getResourceManager().register("marker-a", () -> firstClosed.incrementAndGet());
            second.getResourceManager().register("marker-b", () -> secondClosed.incrementAndGet());

            first.close();
            assertFalse(first.isOpen());
            assertEquals(firstClosed.get(), 1);
            assertEquals(secondClosed.get(), 0);
            assertTrue(second.isOpen());
            assertTrue(second.getEventPort().isOpen());

            second.getEventPort().publish("still-alive");
            assertEquals(secondEvents, List.of("from-b", "still-alive"));
            assertEquals(firstEvents, List.of("from-a"));
        }
    }

    @Test
    public void shutdownIsDeterministicAndRejectsFurtherPluginCreation() {
        CoreRuntime runtime = CoreRuntime.builder().runtimeId("shutdown").build();
        AtomicInteger closed = new AtomicInteger();
        runtime.getResourceManager().register("owned", () -> closed.incrementAndGet());

        runtime.close();
        runtime.close();

        assertFalse(runtime.isOpen());
        assertEquals(closed.get(), 1);
        assertFalse(runtime.getEventPort().isOpen());

        try {
            runtime.createPlugin("def", new DefaultPluginConfiguration(
                "def", "http://org.webharvest/schema/2.1/core", "def"));
            fail("Closed runtime must reject plugin creation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }
    }

    @Test
    public void builderRejectsGenerationOwnedByAnotherRuntime() {
        ImmutablePluginDispatchGeneration foreign = CorePluginsRegistrar.coreDispatchBuilder()
            .buildForRuntime("foreign-runtime");
        try {
            CoreRuntime.builder()
                .runtimeId("local-runtime")
                .dispatchGeneration(foreign)
                .build();
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("foreign-runtime"));
        }
    }

    @Test
    public void hostSuppliedPortsAreNotClosedByRuntime() {
        SynchronousRuntimeEventPort hostEventPort = new SynchronousRuntimeEventPort();
        RuntimeResourceManager hostResources = new RuntimeResourceManager();
        AtomicInteger hostClosed = new AtomicInteger();
        hostResources.register("host-owned", () -> hostClosed.incrementAndGet());

        CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId("borrowed-ports")
            .eventPort(hostEventPort)
            .resourceManager(hostResources)
            .build();

        runtime.close();

        assertFalse(runtime.isOpen());
        assertTrue(hostEventPort.isOpen());
        assertEquals(hostClosed.get(), 0);
        hostEventPort.close();
        hostResources.close();
        assertEquals(hostClosed.get(), 1);
    }

    @Test
    public void coreDispatchBuilderMatchesLegacySingletonBootstrapCount() {
        ImmutablePluginDispatchGeneration generation =
            CorePluginsRegistrar.coreDispatchBuilder().build();
        assertEquals(generation.size(), 49);
        assertEquals(generation.getPluginClass("set-var"), SetVarPlugin.class);
        assertEquals(generation.getGenerationId().getRuntimeId(), "core-dispatch");
    }

}
