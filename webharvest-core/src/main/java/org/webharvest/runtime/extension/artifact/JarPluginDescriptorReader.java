/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import java.util.zip.ZipException;

import org.webharvest.plugin.spi.CoreBuiltinDescriptorCatalog;
import org.webharvest.plugin.spi.ExternalPluginDescriptorLoader;
import org.webharvest.plugin.spi.ImmutablePluginDescriptorRegistry;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Descriptor-only reader for provider metadata packaged inside a JAR artifact.
 *
 * <p>Reads {@value #PROVIDERS_JSON_ENTRY} without loading provider implementation classes.
 * The promoted store digest from {@link PromotedArtifact#contentDigest()} replaces declared
 * descriptor digests during discovery; embedded self-referential JAR digests are not verified
 * in this slice.</p>
 */
public final class JarPluginDescriptorReader {

    /** Well-known provider descriptor document inside extension JARs. */
    public static final String PROVIDERS_JSON_ENTRY = "META-INF/webharvest/providers.json";

    /** Maximum accepted JAR size for descriptor scanning. */
    public static final long MAX_JAR_BYTES = ManagedExtensionDirectory.MAX_ARTIFACT_BYTES;

    /** Maximum accepted descriptor document bytes. */
    public static final int MAX_DESCRIPTOR_BYTES = ExternalPluginDescriptorLoader.MAX_DOCUMENT_BYTES;

    private JarPluginDescriptorReader() {
    }

    /**
     * Reads provider descriptors from one promoted JAR artifact.
     *
     * @param directory managed store supplying immutable bytes
     * @param artifact promoted artifact metadata
     * @return scan result with descriptors or diagnostics
     */
    public static DescriptorScanResult scan(ManagedExtensionDirectory directory, PromotedArtifact artifact) {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(artifact, "artifact");
        List<ReconcileDiagnostic> diagnostics = new ArrayList<>();
        if (!artifact.storedPath().getFileName().toString().endsWith(".bin")
                && !artifact.logicalArtifactId().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            // Allow .bin store names while still requiring JAR structure in bytes.
        }
        if (artifact.byteLength() > MAX_JAR_BYTES) {
            diagnostics.add(diagnostic(
                    ReconcileDiagnostic.ARTIFACT_TOO_LARGE,
                    artifact.logicalArtifactId(),
                    "JAR exceeds maximum scan size"));
            return DescriptorScanResult.failure(diagnostics);
        }
        final byte[] jarBytes;
        try {
            jarBytes = directory.readVerifiedArtifactBytes(artifact);
        } catch (IOException integrityFailure) {
            diagnostics.add(diagnostic(
                    ReconcileDiagnostic.DIGEST_MISMATCH,
                    artifact.logicalArtifactId(),
                    "Stored artifact failed integrity verification"));
            return DescriptorScanResult.failure(diagnostics);
        }
        if (!looksLikeZipArchive(jarBytes)) {
            diagnostics.add(diagnostic(
                    ReconcileDiagnostic.ARCHIVE_INVALID,
                    artifact.logicalArtifactId(),
                    "Archive is not a valid JAR"));
            return DescriptorScanResult.failure(diagnostics);
        }
        try (JarInputStream jarStream = new JarInputStream(new ByteArrayInputStream(jarBytes))) {
            JarEntry entry;
            byte[] document = null;
            while ((entry = jarStream.getNextJarEntry()) != null) {
                if (PROVIDERS_JSON_ENTRY.equals(entry.getName())) {
                    if (entry.isDirectory() || isUnsafeEntryName(entry.getName())) {
                        diagnostics.add(diagnostic(
                                ReconcileDiagnostic.PATH_TRAVERSAL,
                                artifact.logicalArtifactId(),
                                "Unsafe provider descriptor entry"));
                        return DescriptorScanResult.failure(diagnostics);
                    }
                    document = readBoundedEntry(jarStream);
                    break;
                }
            }
            if (document == null) {
                diagnostics.add(diagnostic(
                        ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR,
                        artifact.logicalArtifactId(),
                        "Missing " + PROVIDERS_JSON_ENTRY));
                return DescriptorScanResult.failure(diagnostics);
            }
            ExternalPluginDescriptorLoader.LoadResult load = ExternalPluginDescriptorLoader.load(
                    null,
                    List.of(CoreBuiltinDescriptorCatalog.descriptor()),
                    new ByteArrayInputStream(document),
                    List.of(),
                    null);
            if (!load.accepted()) {
                for (ImmutablePluginDescriptorRegistry.Diagnostic issue : load.diagnostics()) {
                    diagnostics.add(diagnostic(
                            ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR,
                            artifact.logicalArtifactId(),
                            issue.code() + ": " + issue.message()));
                }
                return DescriptorScanResult.failure(diagnostics);
            }
            List<PluginProviderDescriptor> externalProviders = load.snapshot().providers().stream()
                    .filter(provider -> provider.provenance().sourceKind()
                            == PluginDescriptorProvenance.SourceKind.EXTERNAL)
                    .toList();
            if (externalProviders.isEmpty()) {
                diagnostics.add(diagnostic(
                        ReconcileDiagnostic.DESCRIPTOR_PARSE_ERROR,
                        artifact.logicalArtifactId(),
                        "No external providers declared in " + PROVIDERS_JSON_ENTRY));
                return DescriptorScanResult.failure(diagnostics);
            }
            List<PluginProviderDescriptor> enriched = enrichDescriptors(
                    externalProviders,
                    artifact);
            return DescriptorScanResult.success(enriched);
        } catch (ZipException exception) {
            diagnostics.add(diagnostic(
                    ReconcileDiagnostic.ARCHIVE_INVALID,
                    artifact.logicalArtifactId(),
                    "Archive is not a valid JAR"));
            return DescriptorScanResult.failure(diagnostics);
        } catch (IOException exception) {
            diagnostics.add(diagnostic(
                    ReconcileDiagnostic.ARCHIVE_INVALID,
                    artifact.logicalArtifactId(),
                    "JAR could not be read"));
            return DescriptorScanResult.failure(diagnostics);
        }
    }

    private static List<PluginProviderDescriptor> enrichDescriptors(
            List<PluginProviderDescriptor> providers,
            PromotedArtifact artifact) {
        List<PluginProviderDescriptor> enriched = new ArrayList<>(providers.size());
        for (PluginProviderDescriptor provider : providers) {
            enriched.add(new PluginProviderDescriptor(
                    provider.providerId(),
                    provider.providerVersion(),
                    provider.descriptorVersion(),
                    provider.spiVersion(),
                    provider.coreCompatibility(),
                    provider.artifactId(),
                    artifact.contentDigest().value(),
                    new PluginDescriptorProvenance(
                            PluginDescriptorProvenance.SourceKind.EXTERNAL,
                            artifact.logicalArtifactId()),
                    null,
                    provider.components()));
        }
        return List.copyOf(enriched);
    }

    private static byte[] readBoundedEntry(InputStream entryStream) throws IOException {
        byte[] bytes = entryStream.readNBytes(MAX_DESCRIPTOR_BYTES + 1);
        if (bytes.length > MAX_DESCRIPTOR_BYTES) {
            throw new IOException("descriptor document exceeds size limit");
        }
        return bytes;
    }

    private static boolean looksLikeZipArchive(byte[] bytes) {
        return bytes.length >= 4
                && bytes[0] == 'P'
                && bytes[1] == 'K'
                && (bytes[2] == 3 || bytes[2] == 5 || bytes[2] == 7)
                && (bytes[3] == 4 || bytes[3] == 6 || bytes[3] == 8);
    }

    private static boolean isUnsafeEntryName(String name) {
        String normalized = name.replace('\\', '/');
        return normalized.startsWith("/") || normalized.contains("..");
    }

    private static ReconcileDiagnostic diagnostic(String category, String logicalId, String message) {
        return new ReconcileDiagnostic(category, logicalId, message);
    }

    /**
     * Descriptor-only scan outcome for one artifact.
     *
     * @param accepted whether descriptors were parsed
     * @param providers parsed providers when accepted
     * @param diagnostics ordered diagnostics when rejected
     */
    public record DescriptorScanResult(
            boolean accepted,
            List<PluginProviderDescriptor> providers,
            List<ReconcileDiagnostic> diagnostics) {

        static DescriptorScanResult success(List<PluginProviderDescriptor> providers) {
            return new DescriptorScanResult(true, List.copyOf(providers), List.of());
        }

        static DescriptorScanResult failure(List<ReconcileDiagnostic> diagnostics) {
            return new DescriptorScanResult(false, List.of(), List.copyOf(diagnostics));
        }

        /**
         * Validates scan result invariants.
         *
         * @throws IllegalArgumentException when accepted and diagnostics disagree
         */
        public DescriptorScanResult {
            providers = List.copyOf(Objects.requireNonNull(providers, "providers"));
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
            if (accepted && providers.isEmpty()) {
                throw new IllegalArgumentException("accepted scan must include providers");
            }
            if (!accepted && diagnostics.isEmpty()) {
                throw new IllegalArgumentException("rejected scan must include diagnostics");
            }
        }
    }
}