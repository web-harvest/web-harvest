/*
 * Copyright (c) 2006-2025 the original author or authors.
 */

package org.webharvest.plugin.zip;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipOutputStream;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/**
 * ZIP archive creation must preserve nested child interruption instead of
 * returning a successful archive or writing a later entry.
 *
 * @author WebHarvest Team
 * @since 2.2.0
 */
public class ZipPluginInterruptionTest {

    private static final String CORE_NAMESPACE = "http://org.webharvest/schema/2.1/core";
    private static final String ZIP_NAMESPACE = "http://org.webharvest/schema/2.1/zip";

    @BeforeMethod
    public void setUp() {
        CorePluginsRegistrar.reset();
        CorePluginsRegistrar.registerCorePlugins();
        ZipPluginRegistrar.register(CorePluginRegistry.getInstance());
    }

    @AfterMethod
    public void tearDown() {
        CorePluginsRegistrar.reset();
        CorePluginsRegistrar.registerCorePlugins();
    }

    @Test
    public void zipCreatesArchiveWhenNestedSleepCompletes() throws Exception {
        ZipPlugin plugin = initializedZip(zipWithSleepEntry("payload.txt", "0"));

        Variable result = plugin.execute(new ScraperContext());

        assertTrue(result instanceof NodeVariable, "A completed ZIP execution must return archive bytes");
        byte[] archive = ((NodeVariable) result).toBinary("UTF-8");
        assertTrue(archive.length >= 4, "A completed ZIP archive must contain header bytes");
        assertEquals(archive[0], 'P');
        assertEquals(archive[1], 'K');
    }

    @Test
    public void zipDoesNotConvertInterruptedNestedChildToSuccessfulArchive() throws Exception {
        ZipPlugin plugin = initializedZip(zipWithSleepEntry("interrupted.txt", "5000"));
        assertInterrupted(plugin, new ScraperContext());
    }

    @Test
    public void zipDoesNotExecuteLaterEntryAfterNestedInterruption() throws Exception {
        DefaultPluginConfiguration zip = new DefaultPluginConfiguration("zip", ZIP_NAMESPACE, "zip");
        zip.setChildren(Arrays.<PluginConfiguration>asList(
                zipEntryWithSleep("interrupted.txt", "5000"),
                zipEntryWithSleep("later.txt", "0")));

        ZipPlugin plugin = initializedZip(zip);
        assertInterrupted(plugin, new ScraperContext());
    }

    @Test
    public void zipEntryDoesNotWriteInterruptedNestedChild() throws Exception {
        DefaultPluginConfiguration entry = zipEntryWithSleep("interrupted.txt", "5000");
        ZipEntryPlugin plugin = new ZipEntryPlugin();
        plugin.initialize(entry);
        plugin.validateConfiguration(entry);

        ScraperContext context = new ScraperContext();
        ZipOutputStream zipOutputStream = new ZipOutputStream(new ByteArrayOutputStream());
        context.setLocalVar(ZipPlugin.ZIP_OUTPUT_STREAM_CONTEXT_KEY, new NodeVariable(zipOutputStream));
        try {
            assertInterrupted(plugin, context);
        } finally {
            zipOutputStream.close();
        }
    }

    private static ZipPlugin initializedZip(DefaultPluginConfiguration configuration) throws Exception {
        ZipPlugin plugin = new ZipPlugin();
        plugin.initialize(configuration);
        plugin.validateConfiguration(configuration);
        return plugin;
    }

    private static DefaultPluginConfiguration zipWithSleepEntry(String entryName, String milliseconds) {
        DefaultPluginConfiguration zip = new DefaultPluginConfiguration("zip", ZIP_NAMESPACE, "zip");
        zip.setChildren(Collections.<PluginConfiguration>singletonList(zipEntryWithSleep(entryName, milliseconds)));
        return zip;
    }

    private static DefaultPluginConfiguration zipEntryWithSleep(String entryName, String milliseconds) {
        DefaultPluginConfiguration entry = new DefaultPluginConfiguration("zip-entry", ZIP_NAMESPACE, "zip-entry");
        entry.setProperty("name", entryName);
        DefaultPluginConfiguration sleep = new DefaultPluginConfiguration("sleep", CORE_NAMESPACE, "sleep");
        sleep.setProperty("milliseconds", milliseconds);
        entry.setChildren(Collections.<PluginConfiguration>singletonList(sleep));
        return entry;
    }

    private static void assertInterrupted(Plugin plugin, ScraperContext context) throws Exception {
        Thread.currentThread().interrupt();
        try {
            plugin.execute(context);
            fail("An interrupted nested ZIP plugin must propagate InterruptedException");
        } catch (InterruptedException expected) {
            assertTrue(Thread.currentThread().isInterrupted(),
                    "The interrupt flag must be restored after plugin cleanup");
        } finally {
            Thread.interrupted();
        }
    }
}
