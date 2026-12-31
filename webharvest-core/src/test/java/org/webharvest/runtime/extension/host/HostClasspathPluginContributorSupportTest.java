package org.webharvest.runtime.extension.host;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.util.List;
import java.util.Set;

import org.testng.annotations.Test;
import org.webharvest.plugin.core.ConstantPlugin;

public class HostClasspathPluginContributorSupportTest {

    @Test
    public void module_buildsContributorWithAnnotatedPlugins() {
        HostClasspathPluginContributor contributor = HostClasspathPluginContributorSupport.module(
                "webharvest.tests.host",
                "webharvest-tests-host",
                Set.of(),
                List.of(ConstantPlugin.class));

        assertNotNull(contributor.descriptor());
        assertEquals(contributor.descriptor().providerId(), "webharvest.tests.host");
        assertTrue(contributor.classBindingsByPluginId().size() >= 1);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void module_rejectsEmptyPluginList() {
        HostClasspathPluginContributorSupport.module(
                "webharvest.tests.host",
                "webharvest-tests-host",
                Set.of(),
                List.of());
    }

}