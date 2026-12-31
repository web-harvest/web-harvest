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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;

/**
 * Parses {@value #GRANTS_FILE_NAME} beside the managed extension incoming tree.
 *
 * <p>Minimal JSON subset without external dependencies. Each provider entry requires
 * a pinned {@code artifactDigest} (SHA-256); missing or mismatched pins deny activation.</p>
 */
public final class ManagedExtensionGrantDocument {

    /** Grants document file name under the managed extension root. */
    public static final String GRANTS_FILE_NAME = "grants.json";

    private static final Pattern STRING_FIELD =
            Pattern.compile("\"([a-zA-Z]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern BOOL_FIELD =
            Pattern.compile("\"([a-zA-Z]+)\"\\s*:\\s*(true|false)");
    private static final Pattern PERMISSIONS_ARRAY =
            Pattern.compile("\"grantedPermissions\"\\s*:\\s*\\[([^\\]]*)]");

    private ManagedExtensionGrantDocument() {
    }

    /**
     * Loads grants from {@code managedRoot}/{@value #GRANTS_FILE_NAME} when present.
     *
     * @param managedRoot managed extension root
     * @return parsed entries; empty when the file is absent
     * @throws IOException when the file exists but cannot be read
     */
    public static List<ProviderGrantEntry> load(Path managedRoot) throws IOException {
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
     */
    static List<ProviderGrantEntry> parse(String json) {
        Objects.requireNonNull(json, "json");
        List<ProviderGrantEntry> entries = new ArrayList<>();
        int searchFrom = 0;
        while (true) {
            int start = json.indexOf("\"providerId\"", searchFrom);
            if (start < 0) {
                break;
            }
            int blockStart = json.lastIndexOf('{', start);
            int blockEnd = json.indexOf('}', start);
            if (blockStart < 0 || blockEnd < 0) {
                break;
            }
            String block = json.substring(blockStart, blockEnd + 1);
            entries.add(parseBlock(block));
            searchFrom = blockEnd + 1;
        }
        return List.copyOf(entries);
    }

    private static ProviderGrantEntry parseBlock(String block) {
        String providerId = requireField(STRING_FIELD, "providerId", block);
        String artifactDigest = requireField(STRING_FIELD, "artifactDigest", block);
        boolean enabled = booleanField(block, "enabled", false);
        Set<String> permissions = permissionsField(block);
        ArtifactContentDigest.parse(artifactDigest);
        return new ProviderGrantEntry(providerId, artifactDigest, enabled, permissions);
    }

    private static String requireField(Pattern pattern, String name, String block) {
        Matcher matcher = pattern.matcher(block);
        while (matcher.find()) {
            if (name.equals(matcher.group(1))) {
                return unescape(matcher.group(2));
            }
        }
        throw new IllegalArgumentException("Missing required field '" + name + "' in grant block");
    }

    private static boolean booleanField(String block, String name, boolean defaultValue) {
        Matcher matcher = BOOL_FIELD.matcher(block);
        while (matcher.find()) {
            if (name.equals(matcher.group(1))) {
                return Boolean.parseBoolean(matcher.group(2));
            }
        }
        return defaultValue;
    }

    private static Set<String> permissionsField(String block) {
        Matcher matcher = PERMISSIONS_ARRAY.matcher(block);
        if (!matcher.find()) {
            return Set.of();
        }
        String inner = matcher.group(1);
        Set<String> permissions = new LinkedHashSet<>();
        Matcher strings = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(inner);
        while (strings.find()) {
            permissions.add(unescape(strings.group(1)));
        }
        return Set.copyOf(permissions);
    }

    private static String unescape(String value) {
        return value.replace("\\\"", "\"").replace("\\\\", "\\");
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