/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument;

/**
 * Host security checks for a managed extension directory before activation.
 */
public final class ManagedExtensionDirectorySecurity {

    /** Diagnostic category when the directory is writable by group or others. */
    public static final String DIRECTORY_INSECURE_WRITABLE_BY_OTHERS =
            "DIRECTORY_INSECURE_WRITABLE_BY_OTHERS";

    /** Diagnostic when POSIX/ACL attributes cannot be read for a path. */
    public static final String DIRECTORY_PERMISSIONS_UNDETERMINED =
            "DIRECTORY_PERMISSIONS_UNDETERMINED";

    private static final String INCOMING_DIR = "incoming";
    private static final String STORE_DIR = "store";
    private static final String STAGING_DIR = ".staging";

    private ManagedExtensionDirectorySecurity() {
    }

    /**
     * Creates a managed-extension host root with explicit owner-only permissions when POSIX is available.
     *
     * @param directoryRoot managed extension root path
     * @throws IOException when directory creation fails
     */
    public static void createSecureHostRoot(Path directoryRoot) throws IOException {
        Objects.requireNonNull(directoryRoot, "directoryRoot");
        Path root = directoryRoot.normalize().toAbsolutePath();
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        PosixFileAttributeView posix = Files.getFileAttributeView(
                root, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            FileAttribute<Set<PosixFilePermission>> mode = PosixFilePermissions.asFileAttribute(EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE));
            Files.createDirectories(root, mode);
            return;
        }
        Files.createDirectories(root);
    }

    /**
     * Verifies that {@code directoryRoot} and its managed layout are acceptable for host activation.
     *
     * <p>Checks the root, {@code incoming/}, {@code store/}, {@code .staging/}, {@code grants.json}
     * when present, and every regular file under {@code incoming/} and {@code store/} (including
     * promoted JAR bytes). Symbolic links are rejected. On POSIX file systems, group or other write
     * permission is rejected. On non-POSIX file systems, ACLs are inspected and the check fails closed
     * when permissions cannot be determined.</p>
     *
     * @param directoryRoot managed extension root path
     * @return {@code true} when the layout passes all checks
     * @throws IOException when attribute reads fail on POSIX paths that require them
     */
    public static boolean isSecureForHost(Path directoryRoot) throws IOException {
        Objects.requireNonNull(directoryRoot, "directoryRoot");
        Path root = directoryRoot.normalize().toAbsolutePath();
        if (Files.isSymbolicLink(root)) {
            return false;
        }
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            if (!isSecureDirectory(root)) {
                return false;
            }
        }
        Path grants = root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME);
        if (Files.exists(grants, LinkOption.NOFOLLOW_LINKS)
                && !isSecureRegularFile(grants)) {
            return false;
        }
        if (!isSecureIfPresent(root.resolve(INCOMING_DIR), true)) {
            return false;
        }
        if (!isSecureIfPresent(root.resolve(STORE_DIR), true)) {
            return false;
        }
        return isSecureIfPresent(root.resolve(STAGING_DIR), false);
    }

    private static boolean isSecureIfPresent(Path path, boolean scanRegularFiles) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        if (Files.isSymbolicLink(path)) {
            return false;
        }
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        if (!isSecureDirectory(path)) {
            return false;
        }
        if (!scanRegularFiles) {
            return true;
        }
        final boolean[] secure = {true};
        Files.walkFileTree(path, EnumSet.noneOf(java.nio.file.FileVisitOption.class), Integer.MAX_VALUE,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
                            throws IOException {
                        if (Files.isSymbolicLink(dir)) {
                            secure[0] = false;
                            return FileVisitResult.TERMINATE;
                        }
                        if (!dir.equals(path) && !isSecureDirectory(dir)) {
                            secure[0] = false;
                            return FileVisitResult.TERMINATE;
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                            throws IOException {
                        if (!isSecureRegularFile(file)) {
                            secure[0] = false;
                            return FileVisitResult.TERMINATE;
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
        return secure[0];
    }

    private static boolean isSecureDirectory(Path directory) throws IOException {
        if (Files.isSymbolicLink(directory)) {
            return false;
        }
        return !isWritableByOthers(directory);
    }

    private static boolean isSecureRegularFile(Path file) throws IOException {
        if (Files.isSymbolicLink(file)) {
            return false;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        return !isWritableByOthers(file);
    }

    private static boolean isWritableByOthers(Path path) throws IOException {
        return isWritableByOthers(
                path,
                Files.getFileAttributeView(path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS),
                Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS));
    }

    static boolean isWritableByOthers(
            Path path,
            PosixFileAttributeView posix,
            AclFileAttributeView aclView) throws IOException {
        if (posix != null) {
            Set<PosixFilePermission> permissions = posix.readAttributes().permissions();
            return permissions.contains(PosixFilePermission.GROUP_WRITE)
                    || permissions.contains(PosixFilePermission.OTHERS_WRITE);
        }
        if (aclView == null) {
            return true;
        }
        UserPrincipal owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS);
        return aclGrantsWriteToNonOwner(aclView.getAcl(), owner);
    }

    static boolean aclGrantsWriteToNonOwner(List<AclEntry> entries, UserPrincipal owner) {
        for (AclEntry entry : entries) {
            if (entry.type() != AclEntryType.ALLOW) {
                continue;
            }
            if (entry.principal().equals(owner)) {
                continue;
            }
            if (aclEntryGrantsWrite(entry.permissions())) {
                return true;
            }
        }
        return false;
    }

    private static boolean aclEntryGrantsWrite(Set<AclEntryPermission> permissions) {
        return permissions.contains(AclEntryPermission.WRITE_DATA)
                || permissions.contains(AclEntryPermission.APPEND_DATA)
                || permissions.contains(AclEntryPermission.WRITE_ATTRIBUTES)
                || permissions.contains(AclEntryPermission.WRITE_ACL)
                || permissions.contains(AclEntryPermission.WRITE_OWNER)
                || permissions.contains(AclEntryPermission.DELETE)
                || permissions.contains(AclEntryPermission.DELETE_CHILD);
    }
}