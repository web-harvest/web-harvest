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
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.ConfigSource;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.ioc.GuicePluginConstructionPort;
import org.webharvest.ioc.InjectorHelper;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import com.google.common.eventbus.EventBus;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;

/**
 * Proves Sprint 2 runtime-aware root/nested execution uses one factory and
 * pinned generation without global registry or InjectorHelper fallback.
 */
public class RuntimeExecutionIntegrationTest {

    private final List<Object> previousInjectorHolder = new ArrayList<>();

    @BeforeMethod
    public void setUp() throws Exception {
        previousInjectorHolder.clear();
        previousInjectorHolder.add(readInjectorHelper());
        writeInjectorHelper(Guice.createInjector());
        CorePluginRegistry.getInstance().clear();
        TrackingChildPlugin.ROOT_FACTORY.set(null);
        TrackingChildPlugin.NESTED_FACTORY.set(null);
        TrackingChildPlugin.EXECUTIONS.set(0);
        DependencyProbePlugin.INJECTED_TOKEN.set(null);
    }

    @AfterMethod
    public void tearDown() throws Exception {
        writeInjectorHelper(previousInjectorHolder.isEmpty() ? null : previousInjectorHolder.get(0));
        CorePluginRegistry.getInstance().clear();
        TrackingChildPlugin.ROOT_FACTORY.set(null);
        TrackingChildPlugin.NESTED_FACTORY.set(null);
        TrackingChildPlugin.EXECUTIONS.set(0);
        DependencyProbePlugin.INJECTED_TOKEN.set(null);
    }

    @Test
    public void rootAndNestedPluginsUseSameRuntimeOwnedFactoryAndGeneration() {
        AtomicInteger constructions = new AtomicInteger();
        PluginConstructionPort port = pluginClass -> {
            constructions.incrementAndGet();
            if (pluginClass == TrackingChildPlugin.class) {
                return new TrackingChildPlugin();
            }
            if (pluginClass == TrackingNestedPlugin.class) {
                return new TrackingNestedPlugin();
            }
            return new ReflectivePluginConstructionPort().create(pluginClass);
        };

        ImmutablePluginDispatchGeneration generation = ImmutablePluginDispatchGeneration.builder()
            .put("track-child", TrackingChildPlugin.class)
            .put("track-nested", TrackingNestedPlugin.class)
            .buildForRuntime("exec-shared");

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("exec-shared")
                .dispatchGeneration(generation)
                .constructionPort(port)
                .build()) {
            RuntimePluginFactory factory = runtime.getPluginFactory();
            Scraper scraper = new Scraper(new EventBus(), runtime);
            assertSame(scraper.getPluginFactory(), factory);

            DefaultPluginConfiguration nested = new DefaultPluginConfiguration(
                "track-nested", "urn:test", "track-nested");
            DefaultPluginConfiguration child = new DefaultPluginConfiguration(
                "track-child", "urn:test", "track-child");
            child.setChildren(List.of(nested));

            DefaultPluginConfiguration root = new DefaultPluginConfiguration(
                "config", "http://org.webharvest/schema/2.1/core", "config");
            root.setChildren(List.of(child));

            PluginConfigurationTree nestedTree =
                new PluginConfigurationTree(nested, "track-nested", TrackingNestedPlugin.class);
            PluginConfigurationTree childTree =
                new PluginConfigurationTree(child, "track-child", TrackingChildPlugin.class);
            childTree.addChild(nestedTree);
            PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
            rootTree.addChild(childTree);

            ScraperContext context = new ScraperContext();
            context.setConfig(new StubConfig(rootTree));
            context.setEventPort(new SynchronousRuntimeEventPort());

            scraper.execute(context);

            assertSame(context.getPluginFactory(), factory);
            assertSame(TrackingChildPlugin.ROOT_FACTORY.get(), factory);
            assertSame(TrackingChildPlugin.NESTED_FACTORY.get(), factory);
            assertSame(
                TrackingChildPlugin.ROOT_FACTORY.get().getGeneration(),
                runtime.getDispatchGeneration());
            assertEquals(TrackingChildPlugin.EXECUTIONS.get(), 2);
            assertEquals(constructions.get(), 2);
            assertTrue(context.containsVar("configResult"));
        }
    }

    @Test
    public void runtimeAwarePathFailsUnknownPluginsWithoutGlobalRegistryFallback() {
        CorePluginRegistry.getInstance().registerMapping(null, TrackingChildPlugin.class, "ghost");

        ImmutablePluginDispatchGeneration generation = ImmutablePluginDispatchGeneration.builder()
            .put("track-child", TrackingChildPlugin.class)
            .buildForRuntime("exec-unknown");

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("exec-unknown")
                .dispatchGeneration(generation)
                .build()) {
            DefaultPluginConfiguration unknown = new DefaultPluginConfiguration(
                "ghost", "urn:test", "ghost");
            // Non-config roots go through Scraper -> RuntimePluginFactory directly,
            // so the failure is not absorbed by best-effort sibling body policy.
            PluginConfigurationTree rootTree =
                new PluginConfigurationTree(unknown, "ghost", TrackingChildPlugin.class);

            ScraperContext context = new ScraperContext();
            context.setConfig(new StubConfig(rootTree));
            context.setEventPort(new SynchronousRuntimeEventPort());

            try {
                new Scraper(new EventBus(), runtime).execute(context);
                fail("Unknown plugin must fail on the runtime-aware path");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("ghost"));
                assertTrue(expected.getMessage().contains("generation"));
            }

            DefaultPluginBodyExecutor executor =
                new DefaultPluginBodyExecutor(runtime.getPluginFactory());
            try {
                executor.createChildPlugin(unknown);
                fail("Nested construction must also reject unmapped names");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("ghost"));
                assertTrue(expected.getMessage().contains("generation"));
            }
            assertEquals(TrackingChildPlugin.EXECUTIONS.get(), 0);
        }
    }

    @Test
    public void legacySetVarAliasRemainsAvailableThroughRuntimeFactory() {
        try (CoreRuntime runtime = CoreRuntime.builder().runtimeId("exec-set-var").build()) {
            DefaultPluginConfiguration setVar = new DefaultPluginConfiguration(
                "set-var", "http://org.webharvest/schema/2.1/core", "set-var");
            setVar.setProperty("var", "aliasValue");
            setVar.setProperty("value", "ok");

            DefaultPluginConfiguration root = new DefaultPluginConfiguration(
                "config", "http://org.webharvest/schema/2.1/core", "config");
            root.setChildren(List.of(setVar));

            PluginConfigurationTree childTree =
                new PluginConfigurationTree(setVar, "set-var", SetVarPlugin.class);
            PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
            rootTree.addChild(childTree);

            ScraperContext context = new ScraperContext();
            context.setConfig(new StubConfig(rootTree));
            context.setEventPort(new SynchronousRuntimeEventPort());

            new Scraper(new EventBus(), runtime).execute(context);

            assertEquals(context.getVar("aliasValue").toString(), "ok");
            assertSame(
                runtime.getDispatchGeneration().getPluginClass("set-var"),
                SetVarPlugin.class);
        }
    }

    @Test
    public void independentRuntimesDoNotCrossLeakConstructionPortsOrGenerations() {
        AtomicInteger alphaCount = new AtomicInteger();
        AtomicInteger betaCount = new AtomicInteger();

        PluginConstructionPort alphaPort = pluginClass -> {
            alphaCount.incrementAndGet();
            return new TrackingChildPlugin();
        };
        PluginConstructionPort betaPort = pluginClass -> {
            betaCount.incrementAndGet();
            return new TrackingChildPlugin();
        };

        ImmutablePluginDispatchGeneration alphaGeneration =
            ImmutablePluginDispatchGeneration.builder()
                .put("track-child", TrackingChildPlugin.class)
                .buildForRuntime("alpha-runtime");
        ImmutablePluginDispatchGeneration betaGeneration =
            ImmutablePluginDispatchGeneration.builder()
                .put("track-child", TrackingChildPlugin.class)
                .buildForRuntime("beta-runtime");

        try (CoreRuntime alpha = CoreRuntime.builder()
                .runtimeId("alpha-runtime")
                .dispatchGeneration(alphaGeneration)
                .constructionPort(alphaPort)
                .build();
             CoreRuntime beta = CoreRuntime.builder()
                .runtimeId("beta-runtime")
                .dispatchGeneration(betaGeneration)
                .constructionPort(betaPort)
                .build()) {
            executeSingleChild(alpha);
            executeSingleChild(beta);

            assertEquals(alphaCount.get(), 1);
            assertEquals(betaCount.get(), 1);
            assertFalse(alpha.getDispatchGeneration().getGenerationId()
                .equals(beta.getDispatchGeneration().getGenerationId()));
        }
    }

    @Test
    public void guiceConstructionPortInjectsDependenciesWithoutInjectorHelper() throws Exception {
        writeInjectorHelper(null);
        assertTrue(readInjectorHelper() == null);

        final String token = "host-token-" + System.nanoTime();
        Injector injector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bind(String.class).annotatedWith(DependencyToken.class).toInstance(token);
            }
        });

        PluginConstructionPort port = new GuicePluginConstructionPort(injector);
        ImmutablePluginDispatchGeneration generation = ImmutablePluginDispatchGeneration.builder()
            .put("dep-probe", DependencyProbePlugin.class)
            .buildForRuntime("exec-guice");

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("exec-guice")
                .dispatchGeneration(generation)
                .constructionPort(port)
                .build()) {
            DefaultPluginConfiguration probe = new DefaultPluginConfiguration(
                "dep-probe", "urn:test", "dep-probe");
            DefaultPluginConfiguration root = new DefaultPluginConfiguration(
                "config", "http://org.webharvest/schema/2.1/core", "config");
            root.setChildren(List.of(probe));

            PluginConfigurationTree childTree =
                new PluginConfigurationTree(probe, "dep-probe", DependencyProbePlugin.class);
            PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
            rootTree.addChild(childTree);

            ScraperContext context = new ScraperContext();
            context.setConfig(new StubConfig(rootTree));
            context.setEventPort(new SynchronousRuntimeEventPort());

            new Scraper(new EventBus(), runtime).execute(context);

            assertEquals(DependencyProbePlugin.INJECTED_TOKEN.get(), token);
            assertTrue(readInjectorHelper() == null);
        }
    }

    @Test
    public void reflectivePortFailsDependencyPluginsInsteadOfSilentSuccess() {
        ImmutablePluginDispatchGeneration generation = ImmutablePluginDispatchGeneration.builder()
            .put("dep-probe", DependencyProbePlugin.class)
            .buildForRuntime("exec-reflective-fail");

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("exec-reflective-fail")
                .dispatchGeneration(generation)
                .constructionPort(new ReflectivePluginConstructionPort())
                .build()) {
            try {
                runtime.createPlugin("dep-probe", new DefaultPluginConfiguration(
                    "dep-probe", "urn:test", "dep-probe"));
                fail("Reflective construction must fail for constructor-injected plugins");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("DependencyProbePlugin"));
            }
        }
    }

    @Test
    public void runtimeClosureOccursOnSuccessAndFailureExitPaths() {
        CoreRuntime successRuntime = CoreRuntime.builder()
            .runtimeId("close-success")
            .dispatchGeneration(ImmutablePluginDispatchGeneration.builder()
                .put("track-child", TrackingChildPlugin.class)
                .buildForRuntime("close-success"))
            .build();
        assertTrue(successRuntime.isOpen());
        try {
            executeSingleChild(successRuntime);
        } finally {
            successRuntime.close();
        }
        assertFalse(successRuntime.isOpen());

        CoreRuntime failureRuntime = CoreRuntime.builder()
            .runtimeId("close-failure")
            .dispatchGeneration(ImmutablePluginDispatchGeneration.builder()
                .put("track-child", TrackingChildPlugin.class)
                .buildForRuntime("close-failure"))
            .build();
        assertTrue(failureRuntime.isOpen());
        try {
            DefaultPluginConfiguration unknown = new DefaultPluginConfiguration(
                "ghost", "urn:test", "ghost");
            PluginConfigurationTree rootTree =
                new PluginConfigurationTree(unknown, "ghost", TrackingChildPlugin.class);

            ScraperContext context = new ScraperContext();
            context.setConfig(new StubConfig(rootTree));
            context.setEventPort(new SynchronousRuntimeEventPort());
            try {
                new Scraper(new EventBus(), failureRuntime).execute(context);
                fail("Expected unknown plugin failure");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("ghost"));
            }
        } finally {
            failureRuntime.close();
        }
        assertFalse(failureRuntime.isOpen());
    }

    @Test
    public void configRootCharsetAndScriptSettingsRemainUnchanged() {
        try (CoreRuntime runtime = CoreRuntime.builder().runtimeId("exec-config").build()) {
            DefaultPluginConfiguration root = new DefaultPluginConfiguration(
                "config", "http://org.webharvest/schema/2.1/core", "config",
                Map.of("charset", "ISO-8859-1", "scriptlang", "groovy"));
            root.setChildren(Collections.emptyList());

            PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
            ScraperContext context = new ScraperContext();
            context.setConfig(new StubConfig(rootTree));
            context.setEventPort(new SynchronousRuntimeEventPort());

            new Scraper(new EventBus(), runtime).execute(context);

            assertEquals(context.getCharset(), "ISO-8859-1");
            assertEquals(context.getScriptingLanguage(), ScriptingLanguage.GROOVY);
            assertNotNull(context.getVar("configResult"));
        }
    }

    @Test
    public void scraperRejectsClosedRuntimeAndConflictingFactoryRebind() {
        CoreRuntime runtime = CoreRuntime.builder().runtimeId("exec-closed").build();
        runtime.close();
        try {
            new Scraper(new EventBus(), runtime);
            fail("Closed runtime must be rejected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("closed"));
        }

        try {
            new Scraper(new EventBus(), (RuntimePluginFactory) null);
            fail("Null factory must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("RuntimePluginFactory"));
        }

        try (CoreRuntime open = CoreRuntime.builder().runtimeId("exec-rebind").build()) {
            ScraperContext context = new ScraperContext();
            context.setPluginFactory(open.getPluginFactory());
            context.setPluginFactory(open.getPluginFactory()); // same instance is a no-op
            try {
                ImmutablePluginDispatchGeneration otherGeneration =
                    ImmutablePluginDispatchGeneration.builder()
                        .put("track-child", TrackingChildPlugin.class)
                        .buildForRuntime("other-runtime");
                RuntimePluginFactory other = new RuntimePluginFactory(
                    otherGeneration, new ReflectivePluginConstructionPort());
                context.setPluginFactory(other);
                fail("Conflicting factory rebind must fail");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("already bound"));
            }
            assertSame(DefaultPluginBodyExecutor.forContext(null).getPluginFactory(), null);
            assertSame(DefaultPluginBodyExecutor.forContext(context).getPluginFactory(),
                open.getPluginFactory());
        }
    }

    private static void executeSingleChild(CoreRuntime runtime) {
        DefaultPluginConfiguration child = new DefaultPluginConfiguration(
            "track-child", "urn:test", "track-child");
        DefaultPluginConfiguration root = new DefaultPluginConfiguration(
            "config", "http://org.webharvest/schema/2.1/core", "config");
        root.setChildren(List.of(child));

        PluginConfigurationTree childTree =
            new PluginConfigurationTree(child, "track-child", TrackingChildPlugin.class);
        PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
        rootTree.addChild(childTree);

        ScraperContext context = new ScraperContext();
        context.setConfig(new StubConfig(rootTree));
        context.setEventPort(new SynchronousRuntimeEventPort());
        new Scraper(new EventBus(), runtime).execute(context);
    }

    private static Object readInjectorHelper() throws Exception {
        Field field = InjectorHelper.class.getDeclaredField("injector");
        field.setAccessible(true);
        return field.get(null);
    }

    private static void writeInjectorHelper(Object injector) throws Exception {
        Field field = InjectorHelper.class.getDeclaredField("injector");
        field.setAccessible(true);
        field.set(null, injector);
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

    @CorePlugin(elementName = "track-child", description = "Tracking child", version = "1.0")
    public static class TrackingChildPlugin extends AbstractPlugin {
        private static final AtomicReference<RuntimePluginFactory> ROOT_FACTORY = new AtomicReference<>();
        private static final AtomicReference<RuntimePluginFactory> NESTED_FACTORY = new AtomicReference<>();
        private static final AtomicInteger EXECUTIONS = new AtomicInteger();

        @Override
        public PluginMetadata getMetadata() {
            return metadata("track-child", TrackingChildPlugin.class);
        }

        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
            EXECUTIONS.incrementAndGet();
            ROOT_FACTORY.compareAndSet(null, context.getPluginFactory());
            PluginConfiguration config = getConfiguration();
            if (config != null && Boolean.TRUE.equals(config.hasChildren())) {
                DefaultPluginBodyExecutor executor = DefaultPluginBodyExecutor.forContext(context);
                NESTED_FACTORY.set(executor.getPluginFactory());
                assertSame(executor.getPluginFactory(), context.getPluginFactory());
                return executor.executeBody(config, context);
            }
            return EmptyVariable.INSTANCE;
        }
    }

    @CorePlugin(elementName = "track-nested", description = "Tracking nested", version = "1.0")
    public static class TrackingNestedPlugin extends AbstractPlugin {
        @Override
        public PluginMetadata getMetadata() {
            return metadata("track-nested", TrackingNestedPlugin.class);
        }

        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) {
            TrackingChildPlugin.EXECUTIONS.incrementAndGet();
            return new NodeVariable("nested");
        }
    }

    public static class DependencyProbePlugin extends AbstractPlugin {
        private static final AtomicReference<String> INJECTED_TOKEN = new AtomicReference<>();

        private final String token;

        @com.google.inject.Inject
        public DependencyProbePlugin(@DependencyToken String token) {
            this.token = token;
        }

        @Override
        public PluginMetadata getMetadata() {
            return metadata("dep-probe", DependencyProbePlugin.class);
        }

        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) {
            INJECTED_TOKEN.set(token);
            return new NodeVariable(token);
        }
    }

    @com.google.inject.BindingAnnotation
    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @java.lang.annotation.Target({
        java.lang.annotation.ElementType.PARAMETER,
        java.lang.annotation.ElementType.FIELD
    })
    public @interface DependencyToken {
    }

    private static PluginMetadata metadata(String id, Class<? extends Plugin> type) {
        return new PluginMetadata() {
            @Override
            public String getId() {
                return id;
            }

            @Override
            public String getName() {
                return id;
            }

            @Override
            public String getVersion() {
                return "1.0";
            }

            @Override
            public String getDescription() {
                return id;
            }

            @Override
            public String getAuthor() {
                return "test";
            }

            @Override
            public String getCategory() {
                return "test";
            }

            @Override
            public String[] getTags() {
                return new String[] {"test"};
            }

            @Override
            public String[] getDependencies() {
                return new String[0];
            }

            @Override
            public String getClassName() {
                return type.getName();
            }

            @Override
            public boolean isCorePlugin() {
                return true;
            }

            @Override
            public String getElementName() {
                return id;
            }

            @Override
            public String getNamespace() {
                return "urn:test";
            }

            @Override
            public PluginConfigurationSchema getConfigurationSchema() {
                return new PluginConfigurationSchema() {
                    @Override
                    public AttributeDefinition[] getAttributeDefinitions() {
                        return new AttributeDefinition[0];
                    }

                    @Override
                    public AttributeDefinition getAttribute(String name) {
                        return null;
                    }

                    @Override
                    public String[] getRequiredAttributes() {
                        return new String[0];
                    }

                    @Override
                    public String[] getOptionalAttributes() {
                        return new String[0];
                    }

                    @Override
                    public boolean allowsBody() {
                        return true;
                    }

                    @Override
                    public String[] getRequiredSubElements() {
                        return new String[0];
                    }

                    @Override
                    public String[] getAllowedSubElements() {
                        return new String[0];
                    }

                    @Override
                    public String[] getRequiredParents() {
                        return new String[0];
                    }

                    @Override
                    public String getVersion() {
                        return "1.0";
                    }

                    @Override
                    public void validate(PluginConfiguration configuration)
                            throws PluginValidationException {
                        // no-op
                    }
                };
            }
        };
    }
}
