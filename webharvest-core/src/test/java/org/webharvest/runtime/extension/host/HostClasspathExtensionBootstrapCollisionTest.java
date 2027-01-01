package org.webharvest.runtime.extension.host;

import static org.testng.Assert.assertEquals;

import java.util.List;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

public class HostClasspathExtensionBootstrapCollisionTest {

    private static final String ALLOW_TEST_CONTRIBUTORS =
            "webharvest.hostClasspath.allowTestContributors";

    @AfterMethod
    public void clearProperty() {
        System.clearProperty(ALLOW_TEST_CONTRIBUTORS);
    }

    @Test
    public void bootstrap_builtinBindingCollision_keepsPriorGeneration() {
        System.setProperty(ALLOW_TEST_CONTRIBUTORS, "true");
        RuntimePluginRegistryGeneration.Publication publication =
                RuntimePluginRegistryGeneration.Publication.forRuntime("host-classpath-collision");
        String generationBefore = publication.captureCurrent().getSnapshot().generationId();
        Class<?> setVarBefore = publication.captureCurrent().getClassesByPluginId().get("core.set-var");

        BuiltinCollisionHostClasspathContributor contributor =
                new BuiltinCollisionHostClasspathContributor();
        InRepoHostClasspathContributorAllowlist.AdmittedContributor admitted =
                InRepoHostClasspathContributorAllowlist.admit(
                                new ServiceLoaderProvider(contributor))
                        .orElseThrow();

        HostClasspathExtensionBootstrap.bootstrapAdmittedContributors(
                publication, List.of(admitted));

        assertEquals(
                publication.captureCurrent().getSnapshot().generationId(),
                generationBefore,
                "Binding collision must keep the prior generation active");
        assertEquals(
                publication.captureCurrent().getClassesByPluginId().get("core.set-var"),
                setVarBefore);
        assertEquals(setVarBefore, SetVarPlugin.class);
    }

    private static final class ServiceLoaderProvider
            implements java.util.ServiceLoader.Provider<HostClasspathPluginContributor> {

        private final HostClasspathPluginContributor contributor;

        ServiceLoaderProvider(HostClasspathPluginContributor contributor) {
            this.contributor = contributor;
        }

        @Override
        public Class<? extends HostClasspathPluginContributor> type() {
            return contributor.getClass();
        }

        @Override
        public HostClasspathPluginContributor get() {
            return contributor;
        }
    }
}