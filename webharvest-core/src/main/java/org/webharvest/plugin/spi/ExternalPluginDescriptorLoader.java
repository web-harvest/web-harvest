package org.webharvest.plugin.spi;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Loads a bounded set of external provider descriptors and publishes them fail-closed.
 *
 * <p>Loading reads an explicit JSON document or an explicit descriptor collection.
 * It does not scan the classpath, discover artifacts, load provider classes,
 * hot-plug providers, or change Core XML dispatch. Invalid, oversized, or
 * unauthorized candidates preserve the caller-supplied last-known-good snapshot.</p>
 */
public final class ExternalPluginDescriptorLoader {

    /** Maximum UTF-8 document size accepted by {@link #load(Snapshot, Collection, InputStream, Collection, HostCompatibility)}. */
    public static final int MAX_DOCUMENT_BYTES = 64 * 1024;

    /** Maximum number of external providers accepted in one load. */
    public static final int MAX_PROVIDERS = 32;

    /** Maximum number of external components accepted in one load. */
    public static final int MAX_COMPONENTS = 128;

    private ExternalPluginDescriptorLoader() {
    }

    /**
     * Loads external descriptors from a bounded JSON document and publishes them
     * with the supplied built-in descriptors.
     *
     * @param lastKnownGood previously published snapshot, or {@code null} when none exists
     * @param builtInDescriptors built-in descriptors that remain part of the candidate set
     * @param document UTF-8 JSON document containing external providers
     * @param capabilities semantic capability declarations to attach
     * @param hostCompatibility optional explicit host compatibility policy; {@code null} skips version evaluation
     * @return load result with the active snapshot and ordered diagnostics
     */
    public static LoadResult load(
            ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood,
            Collection<PluginProviderDescriptor> builtInDescriptors,
            InputStream document,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) {
        Objects.requireNonNull(builtInDescriptors, "builtInDescriptors");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(capabilities, "capabilities");

        List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics = new ArrayList<>();
        byte[] bytes;
        try {
            bytes = readBounded(document);
        } catch (IOException exception) {
            diagnostics.add(diagnostic(
                    "LOAD_IO_ERROR", "", "External descriptor document could not be read"));
            return rejected(lastKnownGood, diagnostics);
        }
        if (bytes.length > MAX_DOCUMENT_BYTES) {
            diagnostics.add(diagnostic(
                    "DOCUMENT_TOO_LARGE",
                    "",
                    "External descriptor document exceeds " + MAX_DOCUMENT_BYTES + " bytes"));
            return rejected(lastKnownGood, diagnostics);
        }

        List<PluginProviderDescriptor> externalDescriptors;
        try {
            externalDescriptors = parseDocument(new String(bytes, StandardCharsets.UTF_8), diagnostics);
        } catch (JSONException | IllegalArgumentException exception) {
            diagnostics.add(diagnostic(
                    "LOAD_PARSE_ERROR",
                    "",
                    "External descriptor document is not a valid bounded descriptor JSON object"));
            return rejected(lastKnownGood, diagnostics);
        }
        if (!diagnostics.isEmpty()) {
            return rejected(lastKnownGood, diagnostics);
        }
        return loadDescriptors(
                lastKnownGood,
                builtInDescriptors,
                externalDescriptors,
                capabilities,
                hostCompatibility);
    }

    /**
     * Validates an explicit external descriptor collection and publishes it with
     * the supplied built-in descriptors.
     *
     * @param lastKnownGood previously published snapshot, or {@code null} when none exists
     * @param builtInDescriptors built-in descriptors that remain part of the candidate set
     * @param externalDescriptors explicit external provider descriptors
     * @param capabilities semantic capability declarations to attach
     * @param hostCompatibility optional explicit host compatibility policy; {@code null} skips version evaluation
     * @return load result with the active snapshot and ordered diagnostics
     */
    public static LoadResult loadDescriptors(
            ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood,
            Collection<PluginProviderDescriptor> builtInDescriptors,
            Collection<PluginProviderDescriptor> externalDescriptors,
            Collection<PluginCapabilityDescriptor> capabilities,
            ImmutablePluginDescriptorRegistry.HostCompatibility hostCompatibility) {
        Objects.requireNonNull(builtInDescriptors, "builtInDescriptors");
        Objects.requireNonNull(externalDescriptors, "externalDescriptors");
        Objects.requireNonNull(capabilities, "capabilities");

        List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics = new ArrayList<>();
        validateBuiltInProvenance(builtInDescriptors, diagnostics);
        validateExternalBoundsAndProvenance(externalDescriptors, diagnostics);

        List<PluginProviderDescriptor> candidate = new ArrayList<>();
        candidate.addAll(builtInDescriptors);
        candidate.addAll(externalDescriptors);

        if (!diagnostics.isEmpty()) {
            return rejected(lastKnownGood, diagnostics);
        }

        ImmutablePluginDescriptorRegistry.Publication publication =
                ImmutablePluginDescriptorRegistry.publish(
                        lastKnownGood, candidate, capabilities, hostCompatibility);
        return new LoadResult(
                publication.accepted(), publication.snapshot(), publication.diagnostics());
    }

    private static byte[] readBounded(InputStream document) throws IOException {
        byte[] buffer = document.readNBytes(MAX_DOCUMENT_BYTES + 1);
        return buffer;
    }

    private static List<PluginProviderDescriptor> parseDocument(
            String json, List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
        JSONObject root = new JSONObject(json);
        JSONArray providers = root.getJSONArray("providers");
        if (providers.length() > MAX_PROVIDERS) {
            diagnostics.add(diagnostic(
                    "TOO_MANY_PROVIDERS",
                    "",
                    "External descriptor document declares more than " + MAX_PROVIDERS + " providers"));
            return List.of();
        }

        List<PluginProviderDescriptor> descriptors = new ArrayList<>();
        int componentCount = 0;
        for (int index = 0; index < providers.length(); index++) {
            JSONObject provider = providers.getJSONObject(index);
            PluginProviderDescriptor descriptor = parseProvider(provider);
            componentCount += descriptor.components().size();
            descriptors.add(descriptor);
        }
        if (componentCount > MAX_COMPONENTS) {
            diagnostics.add(diagnostic(
                    "TOO_MANY_COMPONENTS",
                    "",
                    "External descriptor document declares more than " + MAX_COMPONENTS + " components"));
            return List.of();
        }
        return List.copyOf(descriptors);
    }

    private static PluginProviderDescriptor parseProvider(JSONObject provider) {
        JSONObject range = provider.getJSONObject("coreCompatibility");
        JSONArray componentsJson = provider.getJSONArray("components");
        List<PluginProviderDescriptor.Component> components = new ArrayList<>();
        for (int index = 0; index < componentsJson.length(); index++) {
            components.add(parseComponent(componentsJson.getJSONObject(index)));
        }
        String sourceId = provider.optString("sourceId", provider.getString("artifactId"));
        return new PluginProviderDescriptor(
                provider.getString("providerId"),
                provider.getString("providerVersion"),
                provider.getString("descriptorVersion"),
                provider.getString("spiVersion"),
                new PluginProviderDescriptor.VersionRange(
                        range.getString("minimumInclusive"),
                        range.optString("maximumExclusive", "")),
                provider.getString("artifactId"),
                provider.getString("artifactDigest"),
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, sourceId),
                null,
                components);
    }

    private static PluginProviderDescriptor.Component parseComponent(JSONObject component) {
        JSONObject xmlName = component.getJSONObject("xmlName");
        return new PluginProviderDescriptor.Component(
                component.getString("pluginId"),
                component.getString("factoryId"),
                new PluginProviderDescriptor.XmlName(
                        xmlName.optString("namespaceUri", ""),
                        xmlName.getString("localName")),
                parseXmlNames(component.optJSONArray("aliases")),
                parseStrings(component.optJSONArray("capabilityIds")),
                parseStrings(component.optJSONArray("dependencies")),
                Set.copyOf(parseStrings(component.optJSONArray("requiredPermissions"))),
                PluginProviderDescriptor.InvocationMode.valueOf(
                        component.optString("invocationMode", "SERIALIZED")));
    }

    private static List<PluginProviderDescriptor.XmlName> parseXmlNames(JSONArray values) {
        if (values == null) {
            return List.of();
        }
        List<PluginProviderDescriptor.XmlName> names = new ArrayList<>();
        for (int index = 0; index < values.length(); index++) {
            JSONObject xmlName = values.getJSONObject(index);
            names.add(new PluginProviderDescriptor.XmlName(
                    xmlName.optString("namespaceUri", ""),
                    xmlName.getString("localName")));
        }
        return List.copyOf(names);
    }

    private static List<String> parseStrings(JSONArray values) {
        if (values == null) {
            return List.of();
        }
        List<String> strings = new ArrayList<>();
        for (int index = 0; index < values.length(); index++) {
            strings.add(values.getString(index));
        }
        return List.copyOf(strings);
    }

    private static void validateBuiltInProvenance(
            Collection<PluginProviderDescriptor> builtInDescriptors,
            List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
        for (PluginProviderDescriptor descriptor : builtInDescriptors) {
            if (descriptor == null) {
                diagnostics.add(diagnostic(
                        "NULL_DESCRIPTOR", "", "Built-in provider descriptor must not be null"));
                continue;
            }
            if (descriptor.provenance().sourceKind()
                    != PluginDescriptorProvenance.SourceKind.BUILT_IN) {
                diagnostics.add(diagnostic(
                        "BUILT_IN_PROVENANCE_REQUIRED",
                        descriptor.providerId(),
                        "Built-in load input must declare BUILT_IN provenance"));
            }
        }
    }

    private static void validateExternalBoundsAndProvenance(
            Collection<PluginProviderDescriptor> externalDescriptors,
            List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
        if (externalDescriptors.size() > MAX_PROVIDERS) {
            diagnostics.add(diagnostic(
                    "TOO_MANY_PROVIDERS",
                    "",
                    "External load declares more than " + MAX_PROVIDERS + " providers"));
        }
        int componentCount = 0;
        Set<String> providerIds = new LinkedHashSet<>();
        for (PluginProviderDescriptor descriptor : externalDescriptors) {
            if (descriptor == null) {
                diagnostics.add(diagnostic(
                        "NULL_DESCRIPTOR", "", "External provider descriptor must not be null"));
                continue;
            }
            componentCount += descriptor.components().size();
            if (!providerIds.add(descriptor.providerId())) {
                diagnostics.add(diagnostic(
                        "DUPLICATE_PROVIDER_ID",
                        descriptor.providerId(),
                        "External provider identity is declared more than once"));
            }
            if (descriptor.provenance().sourceKind()
                    != PluginDescriptorProvenance.SourceKind.EXTERNAL) {
                diagnostics.add(diagnostic(
                        "EXTERNAL_PROVENANCE_REQUIRED",
                        descriptor.providerId(),
                        "External load input must declare EXTERNAL provenance"));
            }
            if (CoreBuiltinDescriptorCatalog.PROVIDER_ID.equals(descriptor.providerId())) {
                diagnostics.add(diagnostic(
                        "RESERVED_PROVIDER_ID",
                        descriptor.providerId(),
                        "External providers must not reuse the built-in Core provider identity"));
            }
        }
        if (componentCount > MAX_COMPONENTS) {
            diagnostics.add(diagnostic(
                    "TOO_MANY_COMPONENTS",
                    "",
                    "External load declares more than " + MAX_COMPONENTS + " components"));
        }
    }

    private static LoadResult rejected(
            ImmutablePluginDescriptorRegistry.Snapshot lastKnownGood,
            List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
        diagnostics.sort(Comparator.comparing(ImmutablePluginDescriptorRegistry.Diagnostic::code)
                .thenComparing(ImmutablePluginDescriptorRegistry.Diagnostic::subject)
                .thenComparing(ImmutablePluginDescriptorRegistry.Diagnostic::message));
        return new LoadResult(false, lastKnownGood, List.copyOf(diagnostics));
    }

    private static ImmutablePluginDescriptorRegistry.Diagnostic diagnostic(
            String code, String subject, String message) {
        return new ImmutablePluginDescriptorRegistry.Diagnostic(code, subject, message);
    }

    /**
     * Result of one bounded external descriptor load.
     *
     * @param accepted whether the candidate snapshot was published
     * @param snapshot active snapshot after this load attempt; may be the last-known-good value
     * @param diagnostics ordered diagnostics; empty when {@code accepted} is true
     */
    public record LoadResult(
            boolean accepted,
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            List<ImmutablePluginDescriptorRegistry.Diagnostic> diagnostics) {
        /**
         * Creates an immutable load result.
         *
         * @throws IllegalArgumentException if the accepted flag and diagnostics disagree
         */
        public LoadResult {
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
            if (accepted && !diagnostics.isEmpty()) {
                throw new IllegalArgumentException("accepted load must not include diagnostics");
            }
            if (!accepted && diagnostics.isEmpty()) {
                throw new IllegalArgumentException("rejected load must include diagnostics");
            }
        }
    }
}
