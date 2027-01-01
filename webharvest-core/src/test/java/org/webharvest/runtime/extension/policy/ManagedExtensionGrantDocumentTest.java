package org.webharvest.runtime.extension.policy;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.fail;

import java.util.List;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.testng.annotations.Test;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument.InvalidGrantDocumentException;

public class ManagedExtensionGrantDocumentTest {

    private static final String VALID_DIGEST =
            "sha256:abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";

    @Test
    public void parse_validProvider_roundTripsFields() throws InvalidGrantDocumentException {
        String json = ""
                + "{"
                + "\"providers\":[{"
                + "\"providerId\":\"com.example.csv\","
                + "\"artifactDigest\":\"" + VALID_DIGEST + "\","
                + "\"enabled\":true,"
                + "\"grantedPermissions\":[\"fs.read\"]"
                + "}]"
                + "}";
        var entry = ManagedExtensionGrantDocument.parse(json).get(0);
        assertEquals(entry.providerId(), "com.example.csv");
        assertEquals(entry.artifactDigest(), VALID_DIGEST);
        assertEquals(entry.grantedPermissions(), java.util.Set.of("fs.read"));
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void parse_duplicateProviderId_rejected() throws InvalidGrantDocumentException {
        String json = ""
                + "{"
                + "\"providers\":["
                + "{\"providerId\":\"dup\",\"artifactDigest\":\"" + VALID_DIGEST + "\"},"
                + "{\"providerId\":\"dup\",\"artifactDigest\":\"" + VALID_DIGEST + "\"}"
                + "]"
                + "}";
        try {
            ManagedExtensionGrantDocument.parse(json);
            fail("Expected duplicate providerId rejection");
        } catch (InvalidGrantDocumentException failure) {
            assertEquals(failure.getMessage(), "grants.json contains duplicate providerId 'dup'");
            throw failure;
        }
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void parse_unknownField_rejected() throws InvalidGrantDocumentException {
        String json = ""
                + "{"
                + "\"providers\":[{\"providerId\":\"p\",\"artifactDigest\":\""
                + VALID_DIGEST
                + "\",\"extra\":1}]"
                + "}";
        try {
            ManagedExtensionGrantDocument.parse(json);
            fail("Expected unknown field rejection");
        } catch (InvalidGrantDocumentException failure) {
            assertEquals(
                    failure.getMessage(),
                    "grants.json provider contains unknown field 'extra'");
            throw failure;
        }
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void load_malformedJson_throwsInvalidGrantDocument() throws Exception {
        Path root = Files.createTempDirectory("grants-malformed");
        Files.writeString(
                root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME),
                "{not-json",
                StandardCharsets.UTF_8);
        ManagedExtensionGrantDocument.load(root);
    }

    @Test
    public void load_absentFile_returnsEmpty() throws Exception {
        Path root = Files.createTempDirectory("grants-absent");
        assertEquals(ManagedExtensionGrantDocument.load(root), List.of());
    }

    @Test
    public void parse_missingProviders_returnsEmpty() throws InvalidGrantDocumentException {
        assertEquals(ManagedExtensionGrantDocument.parse("{}"), List.of());
    }

    @Test
    public void parse_emptyProvidersArray_returnsEmpty() throws InvalidGrantDocumentException {
        assertEquals(ManagedExtensionGrantDocument.parse("{\"providers\":[]}"), List.of());
    }

    @Test
    public void parse_enabledDefaultsFalseWhenAbsent() throws InvalidGrantDocumentException {
        String json = "{\"providers\":[{\"providerId\":\"p\",\"artifactDigest\":\"" + VALID_DIGEST + "\"}]}";
        assertFalse(ManagedExtensionGrantDocument.parse(json).get(0).enabled());
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void parse_unknownRootField_rejected() throws InvalidGrantDocumentException {
        ManagedExtensionGrantDocument.parse("{\"providers\":[],\"version\":1}");
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void parse_nonObjectRoot_rejected() throws InvalidGrantDocumentException {
        ManagedExtensionGrantDocument.parse("[]");
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void parse_invalidEnabledType_rejected() throws InvalidGrantDocumentException {
        String json = "{\"providers\":[{\"providerId\":\"p\",\"artifactDigest\":\""
                + VALID_DIGEST
                + "\",\"enabled\":\"yes\"}]}";
        ManagedExtensionGrantDocument.parse(json);
    }

    @Test(expectedExceptions = InvalidGrantDocumentException.class)
    public void parse_invalidGrantedPermissionsType_rejected() throws InvalidGrantDocumentException {
        String json = "{\"providers\":[{\"providerId\":\"p\",\"artifactDigest\":\""
                + VALID_DIGEST
                + "\",\"grantedPermissions\":\"fs.read\"}]}";
        ManagedExtensionGrantDocument.parse(json);
    }
}