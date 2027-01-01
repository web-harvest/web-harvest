/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;

/**
 * Host-local managed extension directory with staging, promotion and content-addressed storage.
 *
 * <p>Incoming artifacts are promoted only after a complete write is visible as a regular file.
 * Stored bytes are immutable and keyed by content digest.</p>
 */
public final class ManagedExtensionDirectory {

    /** Maximum accepted artifact size for promotion. */
    public static final long MAX_ARTIFACT_BYTES = 32L * 1024L * 1024L;

    private final Path root;
    private final Path incomingDir;
    private final Path stagingDir;
    private final Path storeDir;

    private ManagedExtensionDirectory(Path root) throws IOException {
        this.root = root.normalize().toAbsolutePath();
        this.incomingDir = ensureChildDirectory("incoming");
        this.stagingDir = ensureChildDirectory(".staging");
        this.storeDir = ensureChildDirectory("store");
    }

    /**
     * Opens or creates a managed directory rooted at {@code root}.
     *
     * @param root host-owned directory
     * @return managed directory handle
     * @throws IOException when directories cannot be created
     */
    public static ManagedExtensionDirectory open(Path root) throws IOException {
        Objects.requireNonNull(root, "root");
        return new ManagedExtensionDirectory(root);
    }

    /**
     * Returns the operator drop directory for complete artifacts.
     *
     * @return incoming path
     */
    public Path incomingDir() {
        return incomingDir;
    }

    /**
     * Returns the content-addressed store root.
     *
     * @return store path
     */
    public Path storeDir() {
        return storeDir;
    }

    /**
     * Promotes a complete incoming artifact into the immutable store.
     *
     * @param incomingFile file under {@link #incomingDir()}
     * @param logicalArtifactId stable logical identity for diagnostics and desired state
     * @return promoted immutable artifact reference
     * @throws IOException when promotion fails
     */
    public PromotedArtifact promoteIncoming(Path incomingFile, String logicalArtifactId) throws IOException {
        Objects.requireNonNull(incomingFile, "incomingFile");
        Path normalizedIncoming = incomingFile.normalize().toAbsolutePath();
        requireUnderDirectory(
                normalizedIncoming,
                incomingDir,
                PATH_TRAVERSAL("incoming file escapes incoming directory"));
        return promoteCompleteFile(normalizedIncoming, logicalArtifactId);
    }

    private PromotedArtifact promoteCompleteFile(Path completeFile, String logicalArtifactId) throws IOException {
        if (Files.isSymbolicLink(completeFile)) {
            throw new IOException("symbolic links are not accepted");
        }
        if (!Files.isRegularFile(completeFile)) {
            throw new IllegalArgumentException("artifact file must be a regular file");
        }
        Path promotionStaging = stagingDir.resolve(UUID.randomUUID() + ".partial");
        ArtifactContentDigest.LimitedCopyResult copied = ArtifactContentDigest.copyFileWithSha256(
                completeFile,
                promotionStaging,
                MAX_ARTIFACT_BYTES);
        ArtifactContentDigest digest = copied.digest();
        long size = copied.byteCount();
        Path storedPath = storedPathForDigest(digest);
        if (!Files.exists(storedPath)) {
            try {
                Files.createDirectories(storedPath.getParent());
                try {
                    Files.move(promotionStaging, storedPath, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException exception) {
                    Files.move(promotionStaging, storedPath, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (FileAlreadyExistsException ignored) {
                Files.deleteIfExists(promotionStaging);
            } finally {
                Files.deleteIfExists(promotionStaging);
            }
        } else {
            Files.deleteIfExists(promotionStaging);
        }
        verifyStoredBytes(storedPath, digest, size);
        return new PromotedArtifact(logicalArtifactId, digest, storedPath, size);
    }

    /**
     * Verifies that a promoted artifact still references immutable store bytes.
     *
     * @param artifact promoted artifact metadata
     * @throws IOException when the stored file is missing, escapes the store, or disagrees with metadata
     */
    public void verifyStoredArtifact(PromotedArtifact artifact) throws IOException {
        Objects.requireNonNull(artifact, "artifact");
        Path storedPath = artifact.storedPath().normalize().toAbsolutePath();
        requireUnderDirectory(storedPath, storeDir, new IOException("stored path escapes store"));
        verifyStoredBytes(storedPath, artifact.contentDigest(), artifact.byteLength());
    }

    /**
     * Writes staged bytes and atomically promotes them after the stream closes successfully.
     *
     * @param logicalArtifactId logical identity assigned on promotion
     * @return output stream writing to a staging file; close to promote
     * @throws IOException when staging cannot begin
     * @throws IllegalArgumentException when the logical id is blank
     */
    public StagingSession beginStaging(String logicalArtifactId) throws IOException {
        Objects.requireNonNull(logicalArtifactId, "logicalArtifactId");
        String trimmed = logicalArtifactId.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("logicalArtifactId must not be blank");
        }
        Path stagingFile = stagingDir.resolve(UUID.randomUUID() + ".staging");
        OutputStream output = Files.newOutputStream(
                stagingFile,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE);
        return new StagingSession(trimmed, stagingFile, output);
    }

    /**
     * Returns immutable stored bytes for a promoted artifact.
     *
     * @param artifact promoted artifact
     * @return input stream over store bytes
     * @throws IOException when the store file cannot be opened
     */
    public InputStream openStored(PromotedArtifact artifact) throws IOException {
        return new java.io.ByteArrayInputStream(readVerifiedArtifactBytes(artifact));
    }

    /**
     * Reads and digests stored artifact bytes in one pass so scanners and future class
     * loaders observe the same verified content.
     *
     * <p>Future managed-extension class loading must load from this method (or an
     * equivalent verified copy), not by reopening the store path after a separate digest pass.</p>
     *
     * @param artifact promoted artifact metadata
     * @return immutable byte content matching {@link PromotedArtifact#contentDigest()}
     * @throws IOException when verification fails
     */
    public byte[] readVerifiedArtifactBytes(PromotedArtifact artifact) throws IOException {
        Objects.requireNonNull(artifact, "artifact");
        Path storedPath = artifact.storedPath().normalize().toAbsolutePath();
        requireUnderDirectory(storedPath, storeDir, new IOException("stored path escapes store"));
        if (Files.isSymbolicLink(storedPath)) {
            throw new IOException("symbolic links are not accepted");
        }
        if (!Files.isRegularFile(storedPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("stored artifact must be a regular file");
        }
        long size = Files.size(storedPath);
        if (size != artifact.byteLength()) {
            throw new IOException("stored artifact size does not match promoted metadata");
        }
        if (size > MAX_ARTIFACT_BYTES) {
            throw new IOException("stored artifact exceeds maximum size");
        }
        byte[] bytes = Files.readAllBytes(storedPath);
        ArtifactContentDigest actual = ArtifactContentDigest.sha256OfBytes(bytes);
        if (!actual.equals(artifact.contentDigest())) {
            throw new IOException("stored artifact digest does not match promoted metadata");
        }
        return bytes;
    }

    private static void verifyStoredBytes(
            Path storedPath,
            ArtifactContentDigest expectedDigest,
            long expectedSize) throws IOException {
        if (Files.isSymbolicLink(storedPath)) {
            throw new IOException("symbolic links are not accepted");
        }
        if (!Files.isRegularFile(storedPath)) {
            throw new IOException("stored artifact must be a regular file");
        }
        long size = Files.size(storedPath);
        if (size != expectedSize) {
            throw new IOException("stored artifact size does not match promoted metadata");
        }
        ArtifactContentDigest actual = ArtifactContentDigest.sha256OfFile(storedPath);
        if (!actual.equals(expectedDigest)) {
            throw new IOException("stored artifact digest does not match promoted metadata");
        }
    }

    private Path storedPathForDigest(ArtifactContentDigest digest) {
        String hex = digest.value().substring("sha256:".length());
        return storeDir.resolve("sha256").resolve(hex.substring(0, 2)).resolve(hex).resolve("artifact.bin");
    }

    /**
     * Reconstructs promoted metadata for bytes already present in the content-addressed store.
     *
     * @param digest verified artifact digest
     * @return promoted artifact reference
     * @throws IOException when the store file is missing or fails verification
     */
    public PromotedArtifact promotedArtifactForDigest(ArtifactContentDigest digest) throws IOException {
        Objects.requireNonNull(digest, "digest");
        Path storedPath = storedPathForDigest(digest);
        if (!Files.isRegularFile(storedPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("no stored artifact for digest " + digest.value());
        }
        long size = Files.size(storedPath);
        verifyStoredBytes(storedPath, digest, size);
        return new PromotedArtifact(digest.value(), digest, storedPath, size);
    }

    private Path ensureChildDirectory(String name) throws IOException {
        Path directory = root.resolve(name).normalize().toAbsolutePath();
        requireUnderDirectory(directory, root, PATH_TRAVERSAL("managed child escapes root"));
        if (Files.isSymbolicLink(directory)) {
            throw new IOException("symbolic links are not accepted: " + name);
        }
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("managed path exists and is not a directory: " + name);
            }
            return directory;
        }
        Files.createDirectory(directory);
        return directory;
    }

    private static IOException PATH_TRAVERSAL(String message) {
        return new IOException(message);
    }

    private static void requireUnderDirectory(Path candidate, Path directory, IOException failure) throws IOException {
        if (!candidate.startsWith(directory.normalize().toAbsolutePath())) {
            throw failure;
        }
    }

    /**
     * Staging handle that promotes on successful {@link #commit()}.
     */
    public final class StagingSession implements AutoCloseable {

        private final String logicalArtifactId;
        private final Path stagingFile;
        private final OutputStream output;
        private boolean committed;
        private boolean closed;

        private StagingSession(String logicalArtifactId, Path stagingFile, OutputStream output) {
            this.logicalArtifactId = logicalArtifactId;
            this.stagingFile = stagingFile;
            this.output = output;
        }

        /**
         * Returns the staging output stream.
         *
         * @return stream
         */
        public OutputStream output() {
            return output;
        }

        /**
         * Finishes the staged write and promotes it into the immutable store.
         *
         * @return promoted artifact
         * @throws IOException when promotion fails
         * @throws IllegalStateException when the session is already closed
         */
        public PromotedArtifact commit() throws IOException {
            if (closed) {
                throw new IllegalStateException("staging session is closed");
            }
            output.close();
            committed = true;
            closed = true;
            requireUnderDirectory(
                    stagingFile.normalize().toAbsolutePath(),
                    stagingDir,
                    PATH_TRAVERSAL("staging file escapes staging directory"));
            return promoteCompleteFile(stagingFile, logicalArtifactId);
        }

        /**
         * Abandons or finalizes staging; deletes partial bytes unless {@link #commit()} succeeded.
         *
         * @throws IOException when staged bytes cannot be deleted
         */
        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            try {
                output.close();
            } finally {
                closed = true;
                if (!committed) {
                    Files.deleteIfExists(stagingFile);
                }
            }
        }
    }
}