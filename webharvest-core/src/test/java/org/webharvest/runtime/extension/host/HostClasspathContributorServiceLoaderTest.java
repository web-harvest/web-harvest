package org.webharvest.runtime.extension.host;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.testng.annotations.Test;

/**
 * Exercises the real {@link java.util.ServiceLoader} path with a foreign SPI entry.
 */
public class HostClasspathContributorServiceLoaderTest {

    private static final String SPI =
            "META-INF/services/org.webharvest.runtime.extension.host.HostClasspathPluginContributor";

    @Test
    public void serviceLoader_foreignContributor_notAdmittedOrInitialized() throws Exception {
        ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.set(false);
        Path serviceRoot = Files.createTempDirectory("foreign-spi-root");
        Path servicesDir = serviceRoot.resolve("META-INF/services");
        Files.createDirectories(servicesDir);
        Path serviceFile = servicesDir.resolve(
                "org.webharvest.runtime.extension.host.HostClasspathPluginContributor");
        Files.writeString(
                serviceFile,
                ForeignHostClasspathPluginContributor.class.getName() + "\n",
                StandardCharsets.UTF_8);

        URL testClasses = Path.of("target/test-classes").toUri().toURL();
        URL foreignServiceUrl = serviceFile.toUri().toURL();

        try (URLClassLoader isolated = new URLClassLoader(new URL[] {serviceRoot.toUri().toURL(), testClasses}) {
                    @Override
                    public Enumeration<URL> getResources(String name) throws IOException {
                        if (SPI.equals(name)) {
                            return Collections.enumeration(List.of(foreignServiceUrl));
                        }
                        return super.getResources(name);
                    }
                }) {
            List<InRepoHostClasspathContributorAllowlist.AdmittedContributor> admitted =
                    HostClasspathContributorLoader.loadAdmitted(isolated);
            assertTrue(admitted.isEmpty(), "Foreign SPI entry must not be admitted");
            assertFalse(
                    ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.get(),
                    "Foreign contributor must not be constructed");
        } finally {
            Files.walk(serviceRoot)
                    .sorted(java.util.Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                            // best effort temp cleanup
                        }
                    });
        }
    }
}