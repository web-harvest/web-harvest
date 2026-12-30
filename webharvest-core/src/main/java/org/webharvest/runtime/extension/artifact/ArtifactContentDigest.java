/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable SHA-256 digest of artifact bytes in {@code sha256:<hex>} form.
 */
public final class ArtifactContentDigest {

    private static final String PREFIX = "sha256:";
    private static final int HEX_LENGTH = 64;

    private final String value;

    private ArtifactContentDigest(String value) {
        this.value = value;
    }

    /**
     * Returns the canonical digest string.
     *
     * @return value prefixed with {@code sha256:}
     */
    public String value() {
        return value;
    }

    /**
     * Parses a verified digest value.
     *
     * @param digest canonical digest string
     * @return digest value object
     * @throws IllegalArgumentException when the digest format is invalid
     */
    public static ArtifactContentDigest parse(String digest) {
        Objects.requireNonNull(digest, "digest");
        String trimmed = digest.trim();
        if (!trimmed.startsWith(PREFIX)) {
            throw new IllegalArgumentException("digest must start with " + PREFIX);
        }
        String hex = trimmed.substring(PREFIX.length());
        if (hex.length() != HEX_LENGTH || !isLowerHex(hex)) {
            throw new IllegalArgumentException("digest hex must be 64 lowercase hex characters");
        }
        return new ArtifactContentDigest(PREFIX + hex);
    }

    /**
     * Computes the SHA-256 digest of a regular file.
     *
     * @param file path to a complete artifact file
     * @return content digest
     * @throws IOException when the file cannot be read
     */
    public static ArtifactContentDigest sha256OfFile(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        rejectSymbolicLink(file);
        MessageDigest digest = newMessageDigest();
        try (InputStream input = Files.newInputStream(file)) {
            hashStreaming(digest, input, Long.MAX_VALUE);
        }
        return fromDigestBytes(digest.digest());
    }

    /**
     * Copies a regular file while computing SHA-256 and enforcing a byte ceiling.
     *
     * @param source complete artifact file
     * @param target destination path (created exclusively)
     * @param maxBytes inclusive maximum accepted size
     * @return digest and byte length of copied content
     * @throws IOException when the source cannot be read or is a symbolic link
     * @throws IllegalArgumentException when the source exceeds {@code maxBytes}
     */
    public static LimitedCopyResult copyFileWithSha256(Path source, Path target, long maxBytes)
            throws IOException {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        rejectSymbolicLink(source);
        if (!Files.isRegularFile(source)) {
            throw new IOException("artifact file must be a regular file");
        }
        MessageDigest digest = newMessageDigest();
        long byteCount;
        try (InputStream input = Files.newInputStream(source);
                OutputStream output = Files.newOutputStream(
                        target,
                        StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
            byteCount = copyWhileHashing(digest, input, output, maxBytes);
        }
        return new LimitedCopyResult(fromDigestBytes(digest.digest()), byteCount);
    }

    /**
     * Result of a bounded copy with a content digest.
     *
     * @param digest digest of copied bytes
     * @param byteCount number of bytes copied
     */
    public record LimitedCopyResult(ArtifactContentDigest digest, long byteCount) {
        /**
         * Validates copy result fields.
         *
         * @throws IllegalArgumentException when {@code byteCount} is negative
         */
        public LimitedCopyResult {
            digest = Objects.requireNonNull(digest, "digest");
            if (byteCount < 0) {
                throw new IllegalArgumentException("byteCount must not be negative");
            }
        }
    }

    /**
     * Computes the SHA-256 digest of in-memory bytes.
     *
     * @param bytes artifact bytes
     * @return content digest
     */
    public static ArtifactContentDigest sha256OfBytes(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        MessageDigest digest = newMessageDigest();
        digest.update(bytes);
        return fromDigestBytes(digest.digest());
    }

    /**
     * Fingerprint text for a logical artifact binding.
     *
     * @param logicalArtifactId stable operator-facing artifact name
     * @return fingerprint segment {@code id=digest}
     */
    public String fingerprintSegment(String logicalArtifactId) {
        Objects.requireNonNull(logicalArtifactId, "logicalArtifactId");
        return logicalArtifactId.trim() + '=' + value;
    }

    /** {@inheritDoc} */
    @Override
    public boolean equals(Object other) {
        return other instanceof ArtifactContentDigest that && value.equals(that.value);
    }

    /** {@inheritDoc} */
    @Override
    public int hashCode() {
        return value.hashCode();
    }

    /**
     * Returns the canonical digest text.
     *
     * @return digest string
     */
    @Override
    public String toString() {
        return value;
    }

    private static ArtifactContentDigest fromDigestBytes(byte[] digestBytes) {
        StringBuilder hex = new StringBuilder(HEX_LENGTH);
        for (byte value : digestBytes) {
            hex.append(String.format(Locale.ROOT, "%02x", value));
        }
        return new ArtifactContentDigest(PREFIX + hex);
    }

    private static MessageDigest newMessageDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 not available", exception);
        }
    }

    private static void rejectSymbolicLink(Path path) throws IOException {
        if (Files.isSymbolicLink(path)) {
            throw new IOException("symbolic links are not accepted");
        }
    }

    private static long hashStreaming(MessageDigest digest, InputStream input, long maxBytes)
            throws IOException {
        byte[] buffer = new byte[8192];
        long byteCount = 0;
        int read;
        while ((read = input.read(buffer)) >= 0) {
            byteCount += read;
            if (byteCount > maxBytes) {
                throw new IllegalArgumentException(
                        "artifact exceeds maximum size of " + maxBytes + " bytes");
            }
            digest.update(buffer, 0, read);
        }
        return byteCount;
    }

    private static long copyWhileHashing(
            MessageDigest digest,
            InputStream input,
            OutputStream output,
            long maxBytes) throws IOException {
        byte[] buffer = new byte[8192];
        long byteCount = 0;
        int read;
        while ((read = input.read(buffer)) >= 0) {
            byteCount += read;
            if (byteCount > maxBytes) {
                throw new IllegalArgumentException(
                        "artifact exceeds maximum size of " + maxBytes + " bytes");
            }
            digest.update(buffer, 0, read);
            output.write(buffer, 0, read);
        }
        return byteCount;
    }

    private static boolean isLowerHex(String hex) {
        for (int index = 0; index < hex.length(); index++) {
            char character = hex.charAt(index);
            boolean digit = character >= '0' && character <= '9';
            boolean lower = character >= 'a' && character <= 'f';
            if (!digit && !lower) {
                return false;
            }
        }
        return true;
    }
}