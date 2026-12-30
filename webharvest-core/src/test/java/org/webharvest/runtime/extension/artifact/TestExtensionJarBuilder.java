package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

final class TestExtensionJarBuilder {

    static final String SENTINEL_CLASS_ENTRY = "sentinel/internal/JarOnlySentinel.class";

    private static final byte[] SENTINEL_CLASS_BYTES = Base64.getDecoder().decode(
            "yv66vgAAADcALQoACwAUCAAVCgAWABcKAAUAGAcAGQsAGgAbBwAcCgAdAB4HAB8HACAHACEBAAY8aW5pdD4BAAMoKVYBAARDb2RlAQAPTGluZU51bWJlclRhYmxlAQAIPGNsaW5pdD4BAA1TdGFja01hcFRhYmxlAQAKU291cmNlRmlsZQEAFEphck9ubHlTZW50aW5lbC5qYXZhDAAMAA0BABJ3aC5zZW50aW5lbC5tYXJrZXIHACIMACMAJAwAJQAmAQAQamF2YS9sYW5nL1N0cmluZwcAJwwAKAApAQAlamF2YS9uaW8vZmlsZS9hdHRyaWJ1dGUvRmlsZUF0dHJpYnV0ZQcAKgwAKwAsAQATamF2YS9sYW5nL0V4Y2VwdGlvbgEAIXNlbnRpbmVsL2ludGVybmFsL0phck9ubHlTZW50aW5lbAEAEGphdmEvbGFuZy9PYmplY3QBABBqYXZhL2xhbmcvU3lzdGVtAQALZ2V0UHJvcGVydHkBACYoTGphdmEvbGFuZy9TdHJpbmc7KUxqYXZhL2xhbmcvU3RyaW5nOwEAB2lzRW1wdHkBAAMoKVoBABJqYXZhL25pby9maWxlL1BhdGgBAAJvZgEAOyhMamF2YS9sYW5nL1N0cmluZztbTGphdmEvbGFuZy9TdHJpbmc7KUxqYXZhL25pby9maWxlL1BhdGg7AQATamF2YS9uaW8vZmlsZS9GaWxlcwEACmNyZWF0ZUZpbGUBAFIoTGphdmEvbmlvL2ZpbGUvUGF0aDtbTGphdmEvbmlvL2ZpbGUvYXR0cmlidXRlL0ZpbGVBdHRyaWJ1dGU7KUxqYXZhL25pby9maWxlL1BhdGg7ADEACgALAAAAAAACAAEADAANAAEADgAAAB0AAQABAAAABSq3AAGxAAAAAQAPAAAABgABAAAABAAIABAADQABAA4AAABqAAIAAgAAACYSArgAA0sqxgAeKrYABJoAFyoDvQAFuAAGA70AB7gACFenAARMsQABABEAIQAkAAkAAgAPAAAAEgAEAAAABgAGAAcAEQAIACUACgARAAAAEgAC/wAkAAEHAAUAAQcACfoAAAABABIAAAACABM=");

    private TestExtensionJarBuilder() {
    }

    static Path writeJar(Path directory, String jarName, String providersJson) throws IOException {
        Path jarPath = directory.resolve(jarName);
        try (OutputStream fileOutput = Files.newOutputStream(jarPath);
             JarOutputStream jar = new JarOutputStream(fileOutput)) {
            writeEntry(jar, JarPluginDescriptorReader.PROVIDERS_JSON_ENTRY, providersJson.getBytes(StandardCharsets.UTF_8));
            writeEntry(jar, SENTINEL_CLASS_ENTRY, SENTINEL_CLASS_BYTES);
        }
        return jarPath;
    }

    static String providersJsonWithDigest(String artifactDigest) {
        return ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"com.example.csv\","
                + "\"providerVersion\":\"1.0.0\","
                + "\"descriptorVersion\":\"1\","
                + "\"spiVersion\":\"1.0.0-preview\","
                + "\"coreCompatibility\":{\"minimumInclusive\":\"2.3.1\",\"maximumExclusive\":\"\"},"
                + "\"artifactId\":\"example-csv\","
                + "\"artifactDigest\":\"" + artifactDigest + "\","
                + "\"sourceId\":\"example-csv\","
                + "\"components\":[{"
                + "\"pluginId\":\"csv.read\","
                + "\"factoryId\":\"csv.read.factory\","
                + "\"xmlName\":{\"namespaceUri\":\"urn:example:csv\",\"localName\":\"csv\"},"
                + "\"capabilityIds\":[\"data.csv\"],"
                + "\"invocationMode\":\"SERIALIZED\""
                + "}]"
                + "}]"
                + "}";
    }

    static Path writeCsvFixtureJar(Path directory, String jarName) throws IOException {
        Path scratch = Files.createTempFile(directory, "scratch-", ".jar");
        try {
            String placeholder = providersJsonWithDigest(
                    "sha256:0000000000000000000000000000000000000000000000000000000000000000");
            writeJar(directory, "scratch-temp.jar", placeholder);
            Files.move(
                    directory.resolve("scratch-temp.jar"),
                    scratch,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            ArtifactContentDigest digest = ArtifactContentDigest.sha256OfFile(scratch);
            Files.deleteIfExists(scratch);
            return writeJar(directory, jarName, providersJsonWithDigest(digest.value()));
        } finally {
            Files.deleteIfExists(scratch);
        }
    }

    private static void writeEntry(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        JarEntry entry = new JarEntry(name);
        jar.putNextEntry(entry);
        jar.write(bytes);
        jar.closeEntry();
    }
}