package org.webharvest.runtime.extension.spi;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.webharvest.runtime.extension.artifact.JarPluginDescriptorReader;
import org.webharvest.runtime.extension.artifact.TestExtensionJarBuilder;
import org.webharvest.runtime.extension.spi.fixture.AlternateMarkerSpiProvider;
import org.webharvest.runtime.extension.spi.fixture.TestSpiProvider;

/**
 * Builds managed-extension JARs that include a real {@link org.webharvest.plugin.spi.PluginProvider}
 * service for unit tests.
 */
public final class TestSpiExtensionJarBuilder {

    public static final String PROVIDER_ID = TestSpiProvider.PROVIDER_ID;

    private TestSpiExtensionJarBuilder() {
    }

    public static Path writeCsvSpiFixtureJar(Path directory, String jarName) throws IOException {
        Path jarPath = directory.resolve(jarName);
        String providersJson = TestExtensionJarBuilder.providersJsonWithDigest(
                "sha256:0000000000000000000000000000000000000000000000000000000000000000");
        try (OutputStream fileOutput = Files.newOutputStream(jarPath);
             JarOutputStream jar = new JarOutputStream(fileOutput)) {
            writeEntry(jar, JarPluginDescriptorReader.PROVIDERS_JSON_ENTRY, providersJson.getBytes(StandardCharsets.UTF_8));
            writeEntry(
                    jar,
                    "META-INF/services/org.webharvest.plugin.spi.PluginProvider",
                    (TestSpiProvider.class.getName() + "\n").getBytes(StandardCharsets.UTF_8));
            writeClassEntry(jar, TestSpiProvider.class);
            for (Class<?> nested : TestSpiProvider.class.getDeclaredClasses()) {
                writeClassEntry(jar, nested);
            }
        }
        return jarPath;
    }

    public static Path writeAlternateMarkerSpiFixtureJar(Path directory, String jarName) throws IOException {
        Path jarPath = directory.resolve(jarName);
        String providersJson = TestExtensionJarBuilder.providersJsonWithDigest(
                "sha256:0000000000000000000000000000000000000000000000000000000000000000");
        try (OutputStream fileOutput = Files.newOutputStream(jarPath);
             JarOutputStream jar = new JarOutputStream(fileOutput)) {
            writeEntry(jar, JarPluginDescriptorReader.PROVIDERS_JSON_ENTRY, providersJson.getBytes(StandardCharsets.UTF_8));
            writeEntry(
                    jar,
                    "META-INF/services/org.webharvest.plugin.spi.PluginProvider",
                    (AlternateMarkerSpiProvider.class.getName() + "\n").getBytes(StandardCharsets.UTF_8));
            writeClassEntry(jar, AlternateMarkerSpiProvider.class);
        }
        return jarPath;
    }

    private static void writeClassEntry(JarOutputStream jar, Class<?> type) throws IOException {
        String entryName = type.getName().replace('.', '/') + ".class";
        try (InputStream input = type.getClassLoader().getResourceAsStream(entryName)) {
            if (input == null) {
                throw new IOException("Missing compiled class: " + entryName);
            }
            writeEntry(jar, entryName, input.readAllBytes());
        }
    }

    private static void writeEntry(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        JarEntry entry = new JarEntry(name);
        jar.putNextEntry(entry);
        jar.write(bytes);
        jar.closeEntry();
    }
}