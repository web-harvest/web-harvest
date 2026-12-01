package org.webharvest.plugin.core;

import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.ScraperContext;

import java.util.Collections;

import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Regression tests for interruption propagation through nested regexp result bodies. */
public class RegexpPluginInterruptionTest {

    private static final String CORE_NAMESPACE = "http://org.webharvest/schema/2.1/core";

    @Test
    public void interruptedRegexpResultChildIsNotConvertedToEmptyMatchSuccess() throws Exception {
        CorePluginsRegistrar.registerCorePlugins();

        DefaultPluginConfiguration regexp =
                new DefaultPluginConfiguration("regexp", CORE_NAMESPACE, "regexp");
        regexp.setProperty("pattern", "\\d+");
        regexp.setProperty("source", "value 123");
        regexp.setProperty("result", "$0");

        DefaultPluginConfiguration result =
                new DefaultPluginConfiguration("regexp-result", CORE_NAMESPACE, "regexp-result");
        DefaultPluginConfiguration sleep =
                new DefaultPluginConfiguration("sleep", CORE_NAMESPACE, "sleep");
        sleep.setProperty("milliseconds", "5000");
        result.setChildren(Collections.<PluginConfiguration>singletonList(sleep));
        regexp.setChildren(Collections.<PluginConfiguration>singletonList(result));

        RegexpPlugin plugin = new RegexpPlugin();
        plugin.initialize(regexp);

        Thread.currentThread().interrupt();
        try {
            plugin.execute(new ScraperContext());
            fail("An interrupted nested regexp-result child must not become a successful match");
        } catch (InterruptedException expected) {
            assertTrue(Thread.currentThread().isInterrupted(),
                    "RegexpPlugin must restore the interrupt flag after propagating child cancellation");
        } finally {
            Thread.interrupted();
        }
    }
}
