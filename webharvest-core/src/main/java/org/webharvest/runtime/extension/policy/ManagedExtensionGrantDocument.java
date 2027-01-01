/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.MalformedJsonException;

import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;

/**
 * Parses {@value #GRANTS_FILE_NAME} beside the managed extension incoming tree.
 *
 * <p>Uses a strict {@link JsonReader} (non-lenient JSON only), rejects duplicate object keys,
 * and enforces a field allow-list. Duplicate {@code providerId} values across the providers
 * array are rejected.</p>
 */
public final class ManagedExtensionGrantDocument {

    /** Grants document file name under the managed extension root. */
    public static final String GRANTS_FILE_NAME = "grants.json";

    /** Maximum grants file size accepted by the host (1 MiB). */
    public static final int MAX_GRANTS_FILE_BYTES = 1_048_576;

    private static final String ROOT_PROVIDERS = "providers";
    private static final String FIELD_PROVIDER_ID = "providerId";
    private static final String FIELD_ARTIFACT_DIGEST = "artifactDigest";
    private static final String FIELD_ENABLED = "enabled";
    private static final String FIELD_GRANTED_PERMISSIONS = "grantedPermissions";

    private static final Set<String> PROVIDER_FIELDS = Set.of(
            FIELD_PROVIDER_ID,
            FIELD_ARTIFACT_DIGEST,
            FIELD_ENABLED,
            FIELD_GRANTED_PERMISSIONS);

    private ManagedExtensionGrantDocument() {
    }

    /**
     * Signals that {@value #GRANTS_FILE_NAME} is present but not usable.
     */
    public static final class InvalidGrantDocumentException extends Exception {

        private static final long serialVersionUID = 1L;

        InvalidGrantDocumentException(String message) {
            super(message);
        }

        InvalidGrantDocumentException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Loads grants from {@code managedRoot}/{@value #GRANTS_FILE_NAME} when present.
     *
     * @param managedRoot managed extension root
     * @return parsed entries; empty when the file is absent
     * @throws IOException when the file exists but cannot be read
     * @throws InvalidGrantDocumentException when the file exists but is not valid grants JSON
     */
    public static List<ProviderGrantEntry> load(Path managedRoot)
            throws IOException, InvalidGrantDocumentException {
        Objects.requireNonNull(managedRoot, "managedRoot");
        Path file = managedRoot.resolve(GRANTS_FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        long size = Files.size(file);
        if (size > MAX_GRANTS_FILE_BYTES) {
            throw new InvalidGrantDocumentException(
                    "grants.json exceeds maximum size of "
                            + MAX_GRANTS_FILE_BYTES
                            + " bytes (was "
                            + size
                            + ")");
        }
        byte[] bytes;
        try (var input = Files.newInputStream(file)) {
            bytes = input.readNBytes(MAX_GRANTS_FILE_BYTES + 1);
        }
        if (bytes.length > MAX_GRANTS_FILE_BYTES) {
            throw new InvalidGrantDocumentException(
                    "grants.json exceeds maximum size of " + MAX_GRANTS_FILE_BYTES + " bytes");
        }
        return parse(new String(bytes, StandardCharsets.UTF_8));
    }

    /**
     * Parses grant entries from a grants document body.
     *
     * @param json document text
     * @return parsed entries
     * @throws InvalidGrantDocumentException when {@code json} is not valid grants JSON
     */
    static List<ProviderGrantEntry> parse(String json) throws InvalidGrantDocumentException {
        Objects.requireNonNull(json, "json");
        try (JsonReader reader = strictReader(json)) {
            return readDocument(reader);
        } catch (MalformedJsonException malformed) {
            throw new InvalidGrantDocumentException("grants.json is not valid JSON", malformed);
        } catch (IOException io) {
            throw new InvalidGrantDocumentException("grants.json could not be read", io);
        }
    }

    private static JsonReader strictReader(String json) {
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setLenient(false);
        return reader;
    }

    private static List<ProviderGrantEntry> readDocument(JsonReader reader)
            throws IOException, InvalidGrantDocumentException {
        JsonToken first = reader.peek();
        if (first != JsonToken.BEGIN_OBJECT) {
            throw new InvalidGrantDocumentException("grants.json root must be a JSON object");
        }
        Set<String> rootKeys = new HashSet<>();
        List<ProviderGrantEntry> entries = List.of();
        reader.beginObject();
        while (reader.hasNext()) {
            String key = readObjectKey(reader, rootKeys, "grants.json root");
            if (!ROOT_PROVIDERS.equals(key)) {
                throw new InvalidGrantDocumentException(
                        "grants.json root contains unknown field '" + key + "'");
            }
            entries = readProvidersArray(reader);
        }
        reader.endObject();
        rejectTrailingTokens(reader);
        return entries;
    }

    private static List<ProviderGrantEntry> readProvidersArray(JsonReader reader)
            throws IOException, InvalidGrantDocumentException {
        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
            throw new InvalidGrantDocumentException(
                    "grants.json '" + ROOT_PROVIDERS + "' must be a JSON array");
        }
        List<ProviderGrantEntry> entries = new ArrayList<>();
        Set<String> seenProviderIds = new LinkedHashSet<>();
        reader.beginArray();
        while (reader.hasNext()) {
            entries.add(readProvider(reader, seenProviderIds));
        }
        reader.endArray();
        return List.copyOf(entries);
    }

    private static ProviderGrantEntry readProvider(
            JsonReader reader, Set<String> seenProviderIds)
            throws IOException, InvalidGrantDocumentException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            throw new InvalidGrantDocumentException("each grants.json provider must be a JSON object");
        }
        String providerId = null;
        String artifactDigest = null;
        boolean enabled = false;
        boolean enabledPresent = false;
        Set<String> permissions = Set.of();

        Set<String> providerKeys = new HashSet<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String key = readObjectKey(reader, providerKeys, "grants.json provider");
            if (!PROVIDER_FIELDS.contains(key)) {
                throw new InvalidGrantDocumentException(
                        "grants.json provider contains unknown field '" + key + "'");
            }
            switch (key) {
                case FIELD_PROVIDER_ID -> providerId = readNonEmptyString(reader, FIELD_PROVIDER_ID);
                case FIELD_ARTIFACT_DIGEST ->
                        artifactDigest = readNonEmptyString(reader, FIELD_ARTIFACT_DIGEST);
                case FIELD_ENABLED -> {
                    enabled = readBoolean(reader, FIELD_ENABLED);
                    enabledPresent = true;
                }
                case FIELD_GRANTED_PERMISSIONS -> permissions = readPermissionsArray(reader);
                default -> throw new InvalidGrantDocumentException(
                        "grants.json provider contains unknown field '" + key + "'");
            }
        }
        reader.endObject();

        if (providerId == null) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider missing required string field '" + FIELD_PROVIDER_ID + "'");
        }
        if (artifactDigest == null) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider missing required string field '" + FIELD_ARTIFACT_DIGEST
                            + "'");
        }
        if (!seenProviderIds.add(providerId)) {
            throw new InvalidGrantDocumentException(
                    "grants.json contains duplicate providerId '" + providerId + "'");
        }
        try {
            ArtifactContentDigest.parse(artifactDigest);
        } catch (IllegalArgumentException digestFailure) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider '" + providerId + "' has invalid artifactDigest: "
                            + digestFailure.getMessage(),
                    digestFailure);
        }
        if (!enabledPresent) {
            enabled = false;
        }
        return new ProviderGrantEntry(providerId, artifactDigest, enabled, permissions);
    }

    private static Set<String> readPermissionsArray(JsonReader reader)
            throws IOException, InvalidGrantDocumentException {
        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider field '"
                            + FIELD_GRANTED_PERMISSIONS
                            + "' must be a JSON array");
        }
        Set<String> permissions = new LinkedHashSet<>();
        reader.beginArray();
        while (reader.hasNext()) {
            if (reader.peek() != JsonToken.STRING) {
                throw new InvalidGrantDocumentException(
                        "grants.json grantedPermissions entries must be strings");
            }
            String permission = reader.nextString();
            if (permission.isEmpty()) {
                throw new InvalidGrantDocumentException(
                        "grants.json grantedPermissions must not contain empty strings");
            }
            permissions.add(permission);
        }
        reader.endArray();
        return Set.copyOf(permissions);
    }

    private static String readObjectKey(JsonReader reader, Set<String> seen, String context)
            throws IOException, InvalidGrantDocumentException {
        String name = reader.nextName();
        if (!seen.add(name)) {
            throw new InvalidGrantDocumentException(
                    context + " contains duplicate key '" + name + "'");
        }
        return name;
    }

    private static String readNonEmptyString(JsonReader reader, String field)
            throws IOException, InvalidGrantDocumentException {
        if (reader.peek() != JsonToken.STRING) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider missing required string field '" + field + "'");
        }
        String value = reader.nextString();
        if (value.isEmpty()) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider field '" + field + "' must not be empty");
        }
        return value;
    }

    private static boolean readBoolean(JsonReader reader, String field)
            throws IOException, InvalidGrantDocumentException {
        JsonToken token = reader.peek();
        if (token != JsonToken.BOOLEAN) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider field '" + field + "' must be a boolean");
        }
        return reader.nextBoolean();
    }

    private static void rejectTrailingTokens(JsonReader reader)
            throws IOException, InvalidGrantDocumentException {
        if (reader.peek() != JsonToken.END_DOCUMENT) {
            throw new InvalidGrantDocumentException(
                    "grants.json contains trailing content after root object");
        }
    }

    /**
     * One provider grant row from {@value #GRANTS_FILE_NAME}.
     *
     * @param providerId provider identity
     * @param artifactDigest pinned SHA-256 digest
     * @param enabled whether the host enables this provider
     * @param grantedPermissions granted permission identifiers
     */
    public record ProviderGrantEntry(
            String providerId,
            String artifactDigest,
            boolean enabled,
            Set<String> grantedPermissions) {

        /** Validates entry fields. */
        public ProviderGrantEntry {
            Objects.requireNonNull(providerId, "providerId");
            Objects.requireNonNull(artifactDigest, "artifactDigest");
            grantedPermissions = Set.copyOf(Objects.requireNonNull(grantedPermissions, "grantedPermissions"));
        }
    }
}