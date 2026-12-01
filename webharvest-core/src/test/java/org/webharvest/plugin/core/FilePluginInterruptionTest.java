package org.webharvest.plugin.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.UUID;

import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.ScraperContext;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Regression tests for interruption propagation through file plugin body handling. */
public class FilePluginInterruptionTest {

    private static final String CORE_NAMESPACE = "http://org.webharvest/schema/2.1/core";

    @Test
    public void interruptedNestedBodyIsNotConvertedToEmptyFileWriteSuccess() throws Exception {
        CorePluginsRegistrar.registerCorePlugins();

        Path output = Paths.get("target", "test-output",
                "file-interrupted-" + UUID.randomUUID() + ".txt");
        DefaultPluginConfiguration file = new DefaultPluginConfiguration("file", CORE_NAMESPACE, "file");
        file.setProperty("path", output.toString());
        file.setProperty("action", "write");
        file.setProperty("type", "text");
        file.setProperty("charset", "UTF-8");

        DefaultPluginConfiguration sleep = new DefaultPluginConfiguration("sleep", CORE_NAMESPACE, "sleep");
        sleep.setProperty("milliseconds", "5000");
        file.setChildren(Collections.<PluginConfiguration>singletonList(sleep));

        FilePlugin plugin = new FilePlugin();
        plugin.initialize(file);
        Thread.currentThread().interrupt();
        try {
            plugin.execute(new ScraperContext());
            fail("An interrupted child plugin must not become an empty/successful file write");
        } catch (InterruptedException expected) {
            assertTrue(Thread.currentThread().isInterrupted(),
                    "The interrupt flag must be restored after plugin cleanup");
        } finally {
            Thread.interrupted();
            Files.deleteIfExists(output);
        }

        assertFalse(Files.exists(output), "The interrupted file operation must not create its target");
    }

    @Test
    public void interruptedTemplateEvaluationIsNotSwallowedAsLiteralContent() throws Exception {
        CorePluginsRegistrar.registerCorePlugins();

        Path output = Paths.get("target", "test-output",
                "file-template-interrupted-" + UUID.randomUUID() + ".txt");
        DefaultPluginConfiguration file = new DefaultPluginConfiguration("file", CORE_NAMESPACE, "file");
        file.setProperty("path", output.toString());
        file.setProperty("action", "write");
        file.setProperty("type", "text");
        file.setProperty("charset", "UTF-8");

        DefaultPluginConfiguration text = new DefaultPluginConfiguration("text", CORE_NAMESPACE, "text");
        text.setProperty("_textContent", "${interruptedCanary}");
        file.setChildren(Collections.<PluginConfiguration>singletonList(text));

        ScraperContext context = new ScraperContext() {
            @Override
            public org.webharvest.runtime.scripting.ScriptEngineFactory getScriptEngineFactory() {
                return script -> (executionContext, source) -> {
                    throw new IllegalStateException("script engine aborted",
                            new InterruptedException("controlled template interruption"));
                };
            }
        };
        context.setScriptingLanguage(org.webharvest.runtime.scripting.ScriptingLanguage.BEANSHELL);

        FilePlugin plugin = new FilePlugin();
        plugin.initialize(file);
        try {
            plugin.execute(context);
            fail("An interrupted template evaluation must not fall back to writing the unevaluated template");
        } catch (InterruptedException expected) {
            assertTrue(Thread.currentThread().isInterrupted(),
                    "The interrupt flag must be restored when a script engine wraps interruption");
        } finally {
            Thread.interrupted();
            Files.deleteIfExists(output);
        }

        assertFalse(Files.exists(output), "No file should be published after interrupted template evaluation");
    }

    @Test
    public void preInterruptedReadIsPropagatedInsteadOfEmptySuccess() throws Exception {
        Path input = Files.createTempFile("file-read-interrupted-", ".txt");
        Files.write(input, "content".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        try {
            DefaultPluginConfiguration file = new DefaultPluginConfiguration("file", CORE_NAMESPACE, "file");
            file.setProperty("path", input.toString());
            file.setProperty("action", "read");
            file.setProperty("type", "text");
            file.setProperty("charset", "UTF-8");

            FilePlugin plugin = new FilePlugin();
            plugin.initialize(file);
            Thread.currentThread().interrupt();
            try {
                plugin.execute(new ScraperContext());
                fail("An interrupted read must not be converted to EmptyVariable success");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted(),
                        "The interrupt flag must remain set after the read is aborted");
            } finally {
                Thread.interrupted();
            }
        } finally {
            Files.deleteIfExists(input);
        }
    }

    @Test
    public void preInterruptedDirectoryListingIsPropagatedInsteadOfEmptySuccess() throws Exception {
        Path directory = Files.createTempDirectory("file-list-interrupted-");
        try {
            DefaultPluginConfiguration file = new DefaultPluginConfiguration("file", CORE_NAMESPACE, "file");
            file.setProperty("path", directory.toString());
            file.setProperty("action", "list");
            file.setProperty("type", "text");

            FilePlugin plugin = new FilePlugin();
            plugin.initialize(file);
            Thread.currentThread().interrupt();
            try {
                plugin.execute(new ScraperContext());
                fail("An interrupted directory listing must not be converted to EmptyVariable success");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted(),
                        "The interrupt flag must remain set after the listing is aborted");
            } finally {
                Thread.interrupted();
            }
        } finally {
            Files.deleteIfExists(directory);
        }
    }
}
