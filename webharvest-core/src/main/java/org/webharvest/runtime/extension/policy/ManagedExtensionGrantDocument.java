/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;

/**
 * Parses {@value #GRANTS_FILE_NAME} beside the managed extension incoming tree.
 *
 * <p>Uses Gson with a strict field allow-list. Duplicate {@code providerId} values and unknown
 * JSON fields are rejected.</p>
 */
public final class ManagedExtensionGrantDocument {

    /** Grants document file name under the managed extension root. */
    public static final String GRANTS_FILE_NAME = "grants.json";

    private static final String ROOT_PROVIDERS = "providers";
    private static final String FIELD_PROVIDER_ID = "providerId";
    private static final String FIELD_ARTIFACT_DIGEST = "artifactDigest";
    private static final String FIELD_ENABLED = "enabled";
    private static final String FIELD_GRANTED_PERMISSIONS = "grantedPermissions";

    private static final Set<String> ROOT_FIELDS = Set.of(ROOT_PROVIDERS);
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
        String text = Files.readString(file, StandardCharsets.UTF_8);
        return parse(text);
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
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                throw new InvalidGrantDocumentException("grants.json root must be a JSON object");
            }
            JsonObject rootObject = root.getAsJsonObject();
            rejectUnknownFields(rootObject, ROOT_FIELDS, "grants.json root");
            if (!rootObject.has(ROOT_PROVIDERS)) {
                return List.of();
            }
            JsonElement providersElement = rootObject.get(ROOT_PROVIDERS);
            if (!providersElement.isJsonArray()) {
                throw new InvalidGrantDocumentException(
                        "grants.json '" + ROOT_PROVIDERS + "' must be a JSON array");
            }
            JsonArray providers = providersElement.getAsJsonArray();
            List<ProviderGrantEntry> entries = new ArrayList<>(providers.size());
            Set<String> seenProviderIds = new LinkedHashSet<>();
            for (JsonElement providerElement : providers) {
                entries.add(parseProvider(providerElement, seenProviderIds));
            }
            return List.copyOf(entries);
        } catch (JsonParseException malformed) {
            throw new InvalidGrantDocumentException("grants.json is not valid JSON", malformed);
        }
    }

    private static ProviderGrantEntry parseProvider(
            JsonElement providerElement, Set<String> seenProviderIds)
            throws InvalidGrantDocumentException {
        if (!providerElement.isJsonObject()) {
            throw new InvalidGrantDocumentException("each grants.json provider must be a JSON object");
        }
        JsonObject provider = providerElement.getAsJsonObject();
        rejectUnknownFields(provider, PROVIDER_FIELDS, "grants.json provider");
        String providerId = requireString(provider, FIELD_PROVIDER_ID);
        if (!seenProviderIds.add(providerId)) {
            throw new InvalidGrantDocumentException(
                    "grants.json contains duplicate providerId '" + providerId + "'");
        }
        String artifactDigest = requireString(provider, FIELD_ARTIFACT_DIGEST);
        boolean enabled = booleanField(provider, FIELD_ENABLED, false);
        Set<String> permissions = permissionsField(provider);
        try {
            ArtifactContentDigest.parse(artifactDigest);
        } catch (IllegalArgumentException digestFailure) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider '" + providerId + "' has invalid artifactDigest: "
                            + digestFailure.getMessage(),
                    digestFailure);
        }
        return new ProviderGrantEntry(providerId, artifactDigest, enabled, permissions);
    }

    private static void rejectUnknownFields(
            JsonObject object, Set<String> allowedFields, String context)
            throws InvalidGrantDocumentException {
        for (String key : object.keySet()) {
            if (!allowedFields.contains(key)) {
                throw new InvalidGrantDocumentException(
                        context + " contains unknown field '" + key + "'");
            }
        }
    }

    private static String requireString(JsonObject object, String field)
            throws InvalidGrantDocumentException {
        JsonElement element = object.get(field);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider missing required string field '" + field + "'");
        }
        String value = element.getAsString();
        if (value.isEmpty()) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider field '" + field + "' must not be empty");
        }
        return value;
    }

    private static boolean booleanField(JsonObject object, String field, boolean defaultValue)
            throws InvalidGrantDocumentException {
        JsonElement element = object.get(field);
        if (element == null || element.isJsonNull()) {
            return defaultValue;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider field '" + field + "' must be a boolean");
        }
        return element.getAsBoolean();
    }

    private static Set<String> permissionsField(JsonObject provider)
            throws InvalidGrantDocumentException {
        JsonElement element = provider.get(FIELD_GRANTED_PERMISSIONS);
        if (element == null || element.isJsonNull()) {
            return Set.of();
        }
        if (!element.isJsonArray()) {
            throw new InvalidGrantDocumentException(
                    "grants.json provider field '" + FIELD_GRANTED_PERMISSIONS + "' must be a JSON array");
        }
        Set<String> permissions = new LinkedHashSet<>();
        for (JsonElement permissionElement : element.getAsJsonArray()) {
            if (!permissionElement.isJsonPrimitive() || !permissionElement.getAsJsonPrimitive().isString()) {
                throw new InvalidGrantDocumentException(
                        "grants.json grantedPermissions entries must be strings");
            }
            String permission = permissionElement.getAsString();
            if (permission.isEmpty()) {
                throw new InvalidGrantDocumentException(
                        "grants.json grantedPermissions must not contain empty strings");
            }
            permissions.add(permission);
        }
        return Set.copyOf(permissions);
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