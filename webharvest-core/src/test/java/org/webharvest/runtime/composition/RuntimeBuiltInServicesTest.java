/*
 * Copyright (c) 2006-2026 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the following disclaimer
 *   in the documentation and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.runtime.composition;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.ConfigFactory;
import org.webharvest.definition.FileConfigSource;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.events.ScraperExecutionExitEvent;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.core.FilePlugin;
import org.webharvest.plugin.core.IncludePlugin;
import org.webharvest.plugin.core.ScriptPlugin;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.scripting.ScriptEngineFactory;

/**
 * Plain-Java composition contracts for the built-ins that previously required
 * Guice field injection.
 */
public class RuntimeBuiltInServicesTest {

    private static final String NAMESPACE = "http://org.webharvest/schema/2.1/core";

    @Test
    public void plainJavaRuntimeConstructsAndExecutesIncludeExitFileAndScript() throws Exception {
        Path directory = Files.createTempDirectory("core-runtime-builtins-");
        Path workingDirectory = Files.createDirectory(directory.resolve("work"));
        Path subDirectory = Files.createDirectory(directory.resolve("sub"));
        Path nestedDirectory = Files.createDirectory(subDirectory.resolve("nested"));
        Path mainFile = directory.resolve("main.xml");
        Path firstInclude = subDirectory.resolve("first.xml");
        Path nestedInclude = nestedDirectory.resolve("second.xml");

        write(mainFile, configuration(
            "<include path=\"sub/first.xml\"/>"
                + "<file action=\"write\" path=\"written.txt\">plain-java-file</file>"));
        write(firstInclude, configuration("<include path=\"nested/second.xml\"/>"));
        write(nestedInclude, configuration("<def var=\"nestedValue\" value=\"included\"/>"));

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("plain-java-builtins")
                .workingDirectory(workingDirectory.toString())
                .build()) {
            Config parent = load(mainFile);
            ScraperContext context = new ScraperContext();
            context.initContext();
            context.setCharset(StandardCharsets.UTF_8.name());
            context.setConfig(parent);
            context.setEventPort(runtime.getEventPort());
            context.setPluginFactory(runtime.getPluginFactory());

            PluginConfiguration root = parent.getConfigurationTree().getConfiguration();
            PluginConfiguration includeConfig = root.getChildren().get(0);
            PluginConfiguration fileConfig = root.getChildren().get(1);

            PluginInstanceLease include = runtime.createPlugin("include", includeConfig);
            assertTrue(include.isInitialized());
            assertEquals(include.getMetadata().getClassName(), IncludePlugin.class.getName());
            include.execute(context);
            assertEquals(context.getVar("nestedValue").toString(), "included");
            assertEquals(context.getConfig(), parent,
                "Nested Include must restore the parent Config after execution");

            PluginInstanceLease file = runtime.createPlugin("file", fileConfig);
            assertTrue(file.isInitialized());
            assertEquals(file.getMetadata().getClassName(), FilePlugin.class.getName());
            file.execute(context);
            assertEquals(new String(Files.readAllBytes(workingDirectory.resolve("written.txt")),
                StandardCharsets.UTF_8), "plain-java-file");

            PluginInstanceLease script = runtime.createPlugin("script", scriptConfiguration("1 + 2"));
            assertTrue(script.isInitialized());
            assertEquals(script.getMetadata().getClassName(), ScriptPlugin.class.getName());
            assertEquals(script.execute(context).toString(), "3");

            AtomicReference<ScraperExecutionExitEvent> exitEvent = new AtomicReference<>();
            runtime.getEventPort().subscribe(
                ScraperExecutionExitEvent.class, event -> exitEvent.set((ScraperExecutionExitEvent) event));
            DefaultPluginConfiguration exitConfig = new DefaultPluginConfiguration(
                "exit", NAMESPACE, "exit");
            exitConfig.setProperty("condition", "true");
            exitConfig.setProperty("message", "plain-java-exit");
            Plugin exit = runtime.createPlugin("exit", exitConfig);
            assertNotNull(exit);

            try {
                exit.execute(context);
                fail("A true Exit condition must terminate the execution");
            } catch (ScraperExecutionExitException expected) {
                assertEquals(expected.getMessage(), "plain-java-exit");
            }
            assertNotNull(exitEvent.get());
            assertEquals(exitEvent.get().getMessage(), "plain-java-exit");
            assertNull(exitEvent.get().getHarvester(),
                "Plain-Java Exit has no container-owned execution scope");
        } finally {
            deleteTree(directory);
        }
    }

    @Test
    public void builderSuppliedServicesAreUsedByPlainJavaConstruction() throws Exception {
        Path directory = Files.createTempDirectory("core-runtime-builder-services-");
        Path workingDirectory = Files.createDirectory(directory.resolve("work"));
        Path mainFile = directory.resolve("main.xml");
        Path includedFile = directory.resolve("included.xml");
        write(mainFile, configuration(
            "<include path=\"included.xml\"/>"
                + "<file action=\"write\" path=\"builder.txt\">builder-file</file>"));
        write(includedFile, configuration("<def var=\"builderInclude\" value=\"used\"/>"));

        AtomicInteger configFactoryCalls = new AtomicInteger();
        ConfigFactory configFactory = source -> {
            configFactoryCalls.incrementAndGet();
            return new XMLConfig(source, new StreamingXmlParser());
        };
        ScriptEngineFactory scriptFactory = source -> (context, script) -> "builder-script";

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("builder-services")
                .configFactory(configFactory)
                .scriptEngineFactory(scriptFactory)
                .workingDirectory(workingDirectory.toString())
                .build()) {
            Config parent = load(mainFile);
            ScraperContext context = new ScraperContext(
                source -> (scriptContext, scriptSource) -> "context-script");
            context.setEventPort(runtime.getEventPort());
            context.setPluginFactory(runtime.getPluginFactory());
            context.initContext();
            context.setCharset(StandardCharsets.UTF_8.name());
            context.setConfig(parent);
            PluginConfiguration root = parent.getConfigurationTree().getConfiguration();

            runtime.createPlugin("include", root.getChildren().get(0)).execute(context);
            assertEquals(context.getVar("builderInclude").toString(), "used");
            assertEquals(configFactoryCalls.get(), 1);

            runtime.createPlugin("file", root.getChildren().get(1)).execute(context);
            assertEquals(new String(Files.readAllBytes(workingDirectory.resolve("builder.txt")),
                StandardCharsets.UTF_8), "builder-file");

            assertEquals(runtime.createPlugin("script", scriptConfiguration("1 + 2"))
                .execute(context).toString(), "builder-script",
                "Builder-supplied host factory must win over the context factory");
        } finally {
            deleteTree(directory);
        }
    }

    @Test
    public void hostConstructionServicesTakePrecedenceOverRuntimeDefaults() throws Exception {
        Path directory = Files.createTempDirectory("core-runtime-host-services-");
        Path builderDirectory = Files.createDirectory(directory.resolve("builder-work"));
        Path hostDirectory = Files.createDirectory(directory.resolve("host-work"));
        Path mainFile = directory.resolve("main.xml");
        Path includedFile = directory.resolve("included.xml");
        write(mainFile, configuration(
            "<include path=\"included.xml\"/>"
                + "<file action=\"write\" path=\"host.txt\">host-file</file>"));
        write(includedFile, configuration("<def var=\"hostInclude\" value=\"used\"/>"));

        AtomicInteger builderConfigFactoryCalls = new AtomicInteger();
        ConfigFactory builderConfigFactory = source -> {
            builderConfigFactoryCalls.incrementAndGet();
            return new XMLConfig(source, new StreamingXmlParser());
        };
        ScriptEngineFactory builderScriptFactory = source -> (context, script) -> "builder-script";

        AtomicInteger hostConfigFactoryCalls = new AtomicInteger();
        ConfigFactory hostConfigFactory = source -> {
            hostConfigFactoryCalls.incrementAndGet();
            return new XMLConfig(source, new StreamingXmlParser());
        };
        ScriptEngineFactory hostScriptFactory = source -> (context, script) -> "host-script";
        ScriptEngineFactory contextScriptFactory = source -> (context, script) -> "context-script";

        PluginConstructionPort hostPort = pluginClass -> {
            Plugin plugin = new ReflectivePluginConstructionPort().create(pluginClass);
            if (plugin instanceof IncludePlugin) {
                ((IncludePlugin) plugin).setConfigFactoryIfAbsent(hostConfigFactory);
            } else if (plugin instanceof FilePlugin) {
                ((FilePlugin) plugin).setWorkingDirIfAbsent(hostDirectory.toString());
            } else if (plugin instanceof ScriptPlugin) {
                ((ScriptPlugin) plugin).setScriptEngineFactoryIfAbsent(hostScriptFactory);
            }
            return plugin;
        };

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("host-service-precedence")
                .constructionPort(hostPort)
                .configFactory(builderConfigFactory)
                .scriptEngineFactory(builderScriptFactory)
                .workingDirectory(builderDirectory.toString())
                .build()) {
            assertSame(runtime.getBuiltInServices().getConfigFactory(), builderConfigFactory);
            assertSame(runtime.getBuiltInServices().getScriptEngineFactory(), builderScriptFactory);
            assertEquals(runtime.getBuiltInServices().getWorkingDirectory(), builderDirectory.toString());

            Config parent = load(mainFile);
            ScraperContext context = new ScraperContext(contextScriptFactory);
            context.initContext();
            context.setCharset(StandardCharsets.UTF_8.name());
            context.setConfig(parent);
            context.setEventPort(runtime.getEventPort());
            context.setPluginFactory(runtime.getPluginFactory());
            PluginConfiguration root = parent.getConfigurationTree().getConfiguration();

            runtime.createPlugin("include", root.getChildren().get(0)).execute(context);
            assertEquals(context.getVar("hostInclude").toString(), "used");
            assertEquals(hostConfigFactoryCalls.get(), 1);
            assertEquals(builderConfigFactoryCalls.get(), 0,
                "Host construction injection must not be overwritten by the runtime default");

            runtime.createPlugin("file", root.getChildren().get(1)).execute(context);
            assertTrue(Files.exists(hostDirectory.resolve("host.txt")));
            assertFalse(Files.exists(builderDirectory.resolve("host.txt")),
                "Host-injected working directory must win over the runtime default");

            assertEquals(runtime.createPlugin("script", scriptConfiguration("1 + 2"))
                .execute(context).toString(), "host-script",
                "Host-injected factory must win over the execution-context factory");
        } finally {
            deleteTree(directory);
        }
    }

    @Test
    public void contextFactoryOverridesRuntimeCreatedDefault() throws Exception {
        ScriptEngineFactory contextScriptFactory = source -> (context, script) -> "context-script";

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("context-over-runtime-script-factory")
                .build()) {
            ScraperContext context = new ScraperContext(contextScriptFactory);
            context.initContext();
            context.setEventPort(runtime.getEventPort());
            context.setPluginFactory(runtime.getPluginFactory());

            assertEquals(runtime.createPlugin("script", scriptConfiguration("1 + 2"))
                .execute(context).toString(), "context-script",
                "Execution-context factory may override the runtime-created default");
        }
    }

    @Test
    public void runtimeOwnedResourcesCloseAfterSuccessfulAndExceptionalBuiltInExecution() throws Exception {
        AtomicInteger successClosed = new AtomicInteger();
        try (CoreRuntime runtime = CoreRuntime.builder().runtimeId("close-after-success").build()) {
            runtime.getResourceManager().register("success-marker", successClosed::incrementAndGet);
            DefaultPluginConfiguration config = new DefaultPluginConfiguration(
                "def", NAMESPACE, "def");
            config.setProperty("var", "completed");
            config.setProperty("value", "yes");
            ScraperContext context = new ScraperContext();
            runtime.createPlugin("def", config).execute(context);
        }
        assertEquals(successClosed.get(), 1);

        AtomicInteger failureClosed = new AtomicInteger();
        try {
            try (CoreRuntime runtime = CoreRuntime.builder().runtimeId("close-after-exit").build()) {
                runtime.getResourceManager().register("failure-marker", failureClosed::incrementAndGet);
                runtime.getEventPort().subscribe(ScraperExecutionExitEvent.class, event -> { });
                DefaultPluginConfiguration config = new DefaultPluginConfiguration(
                    "exit", NAMESPACE, "exit");
                config.setProperty("condition", "true");
                config.setProperty("message", "expected-exit");
                runtime.createPlugin("exit", config).execute(contextFor(runtime));
                fail("ExitPlugin should throw after publishing its event");
            }
        } catch (ScraperExecutionExitException expected) {
            assertEquals(expected.getMessage(), "expected-exit");
        }
        assertEquals(failureClosed.get(), 1);
    }

    private static PluginConfiguration scriptConfiguration(String sourceCode) {
        DefaultPluginConfiguration script = new DefaultPluginConfiguration(
            "script", NAMESPACE, "script");
        script.setProperty("language", "groovy");
        DefaultPluginConfiguration body = new DefaultPluginConfiguration(
            "constant", NAMESPACE, "constant");
        body.setProperty("_textContent", sourceCode);
        script.setChildren(Collections.singletonList(body));
        return script;
    }

    private static ScraperContext contextFor(CoreRuntime runtime) {
        ScraperContext context = new ScraperContext();
        context.setEventPort(runtime.getEventPort());
        context.setPluginFactory(runtime.getPluginFactory());
        context.initContext();
        return context;
    }

    private static Config load(Path path) {
        Config config = new XMLConfig(new FileConfigSource(path.toFile()), new StreamingXmlParser());
        config.reload();
        return config;
    }

    private static String configuration(String children) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<config xmlns=\"" + NAMESPACE + "\">" + children + "</config>";
    }

    private static void write(Path path, String content) throws Exception {
        Files.write(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void deleteTree(Path directory) throws Exception {
        if (!Files.exists(directory)) {
            return;
        }
        try (java.util.stream.Stream<Path> paths = Files.walk(directory)) {
            Path[] ordered = paths.sorted((left, right) -> right.compareTo(left)).toArray(Path[]::new);
            for (Path path : ordered) {
                Files.deleteIfExists(path);
            }
        }
    }
}
