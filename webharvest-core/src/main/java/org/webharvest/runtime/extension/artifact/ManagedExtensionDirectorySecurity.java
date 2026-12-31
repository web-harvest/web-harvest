/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Objects;
import java.util.Set;

/**
 * Host security checks for a managed extension directory before activation.
 */
public final class ManagedExtensionDirectorySecurity {

    /** Diagnostic category when the directory is writable by group or others. */
    public static final String DIRECTORY_INSECURE_WRITABLE_BY_OTHERS =
            "DIRECTORY_INSECURE_WRITABLE_BY_OTHERS";

    private ManagedExtensionDirectorySecurity() {
    }

    /**
     * Verifies that {@code directoryRoot} is acceptable for managed-plugin storage.
     *
     * <p>On POSIX file systems, group or other write permission on the root directory
     * is rejected. When POSIX attributes are unavailable, the check is skipped and
     * {@code true} is returned so non-POSIX hosts are not blocked.</p>
     *
     * @param directoryRoot managed extension root path
     * @return {@code true} when the directory passes the check or POSIX is unavailable
     * @throws IOException when attributes cannot be read on POSIX
     */
    public static boolean isSecureForHost(Path directoryRoot) throws IOException {
        Objects.requireNonNull(directoryRoot, "directoryRoot");
        Path normalized = directoryRoot.normalize().toAbsolutePath();
        if (!Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        PosixFileAttributeView view = Files.getFileAttributeView(
                normalized, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            return true;
        }
        Set<PosixFilePermission> permissions = view.readAttributes().permissions();
        return !permissions.contains(PosixFilePermission.GROUP_WRITE)
                && !permissions.contains(PosixFilePermission.OTHERS_WRITE);
    }
}