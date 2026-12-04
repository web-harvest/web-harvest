package org.webharvest.plugin.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

import org.testng.annotations.Test;
import org.webharvest.exception.FileEffectException;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.ExternalEffectDispositionAware;
import org.webharvest.runtime.ScraperContext;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

/** Focused filesystem contract tests for FilePlugin write publication. */
public class FilePluginWriteSafetyTest {

    @Test
    public void replacementPublishesCompleteContent() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-replace-");
        Path target = directory.resolve("result.bin");
        byte[] original = new byte[] {1, 2, 3};
        byte[] replacement = new byte[] {9, 8, 7, 6};
        Files.write(target, original);

        try {
            FilePlugin.writeFileContent(target, replacement, false);

            assertTrue(Arrays.equals(replacement, Files.readAllBytes(target)),
                    "Replacement must publish the complete new byte sequence");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void appendPreservesExistingBytesAndAddsNewBytes() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-append-");
        Path target = directory.resolve("result.bin");
        byte[] original = new byte[] {1, 2};
        byte[] appended = new byte[] {3, 4};
        Files.write(target, original);

        try {
            FilePlugin.writeFileContent(target, appended, true);

            assertTrue(Arrays.equals(new byte[] {1, 2, 3, 4}, Files.readAllBytes(target)),
                    "Append must retain existing bytes and add the supplied bytes");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void appendMayLeaveWrittenPrefixWhenOutputFailsMidWrite() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-partial-append-");
        Path target = directory.resolve("result.bin");
        byte[] original = new byte[] {1, 2};
        byte[] appended = new byte[] {3, 4};
        Files.write(target, original);

        try {
            try {
                FilePlugin.writeFileContent(target, appended, true, path -> new OutputStream() {
                    private final OutputStream delegate = Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);

                    @Override
                    public void write(int value) throws IOException {
                        delegate.write(value);
                        throw new IOException("injected failure after append prefix");
                    }

                    @Override
                    public void write(byte[] bytes, int offset, int length) throws IOException {
                        delegate.write(bytes, offset, 1);
                        delegate.flush();
                        throw new IOException("injected failure after append prefix");
                    }

                    @Override
                    public void close() throws IOException {
                        delegate.close();
                    }
                });
                fail("An output failure after writing a prefix must propagate");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("injected failure"),
                        "The original append I/O failure must remain visible");
                assertEquals(findDisposition(expected), ExternalEffectDisposition.FAILED,
                        "A failed append may already have written a prefix");
            }

            assertTrue(Arrays.equals(new byte[] {1, 2, 3}, Files.readAllBytes(target)),
                    "Append I/O failure may leave the prefix already written to the target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void writeDoesNotCreateMissingParentDirectories() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-missing-parent-");
        Path missingParent = directory.resolve("missing").resolve("nested");
        Path target = missingParent.resolve("result.bin");
        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {1, 2, 3}, false);
                fail("A missing parent directory must retain the legacy failure behavior");
            } catch (java.nio.file.NoSuchFileException expected) {
                assertEquals(findDisposition(expected), ExternalEffectDisposition.NOT_STARTED,
                        "A missing parent prevents the target write from starting");
                assertTrue(!Files.exists(missingParent),
                        "A failed write must not create missing parent directories");
            }
        } finally {
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void interruptedReplacementDoesNotModifyExistingTarget() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-interrupt-");
        Path target = directory.resolve("result.bin");
        byte[] original = new byte[] {5, 4, 3};
        Files.write(target, original);

        try {
            Thread.currentThread().interrupt();
            try {
                FilePlugin.writeFileContent(target, new byte[] {1, 1, 1}, false);
                fail("Expected interruption before replacement");
            } catch (InterruptedException expected) {
                assertEquals(findDisposition(expected), ExternalEffectDisposition.NOT_STARTED,
                        "Cancellation before publication must not claim a target effect");
            } finally {
                Thread.interrupted();
            }

            assertTrue(Arrays.equals(original, Files.readAllBytes(target)),
                    "An interrupted replacement must leave the previous target unchanged");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
            Thread.interrupted();
        }
    }

    @Test
    public void replacementPreservesExistingPosixPermissions() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-permissions-");
        Path target = directory.resolve("result.bin");
        Set<PosixFilePermission> permissions = PosixFilePermissions.fromString("rw-r-----");
        Files.write(target, new byte[] {1, 2, 3});
        Files.setPosixFilePermissions(target, permissions);

        try {
            FilePlugin.writeFileContent(target, new byte[] {9, 8, 7}, false);

            assertTrue(Files.getPosixFilePermissions(target).equals(permissions),
                    "Replacement must preserve the existing POSIX mode");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void replacementThroughSymbolicLinkUpdatesLinkedFile() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-symlink-");
        Path target = directory.resolve("target.bin");
        Path link = directory.resolve("link.bin");
        byte[] replacement = new byte[] {7, 6, 5};
        Files.write(target, new byte[] {1, 2, 3});
        Files.createSymbolicLink(link, target.getFileName());

        try {
            FilePlugin.writeFileContent(link, replacement, false);

            assertTrue(Files.isSymbolicLink(link), "Write must not replace the symbolic link itself");
            assertTrue(Arrays.equals(replacement, Files.readAllBytes(target)),
                    "Write through a symbolic link must update its target");
        } finally {
            Files.deleteIfExists(link);
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }


    @Test
    public void replacementThroughDanglingSymbolicLinkCreatesLinkedTarget() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-dangling-symlink-");
        Path target = directory.resolve("new-target.bin");
        Path link = directory.resolve("link.bin");
        byte[] replacement = new byte[] {4, 5, 6};
        Files.createSymbolicLink(link, target.getFileName());

        try {
            FilePlugin.writeFileContent(link, replacement, false);

            assertTrue(Files.isSymbolicLink(link),
                    "Write must retain a symbolic link even when its target did not exist");
            assertTrue(Files.exists(target), "The missing symbolic-link target must be created");
            assertTrue(Arrays.equals(replacement, Files.readAllBytes(target)),
                    "Write through a dangling symbolic link must publish to its target");
        } finally {
            Files.deleteIfExists(link);
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void pluginSurfacesFailedWriteInsteadOfReturningEmptySuccess() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-failure-contract-");
        Path targetDirectory = directory.resolve("target");
        Files.createDirectory(targetDirectory);

        try {
            DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                    "file", "http://org.webharvest/schema/2.1/core", "file");
            configuration.setProperty("path", targetDirectory.toString());
            configuration.setProperty("action", "write");
            configuration.setProperty("type", "binary");
            DefaultPluginConfiguration textConfiguration = new DefaultPluginConfiguration(
                    "text", "http://org.webharvest/schema/2.1/core", "text");
            textConfiguration.setProperty("_textContent", "payload");
            configuration.setChildren(Collections.singletonList(textConfiguration));

            FilePlugin plugin = new FilePlugin();
            plugin.initialize(configuration);

            try {
                plugin.execute(new ScraperContext());
                fail("A failed write must not be reported as EmptyVariable success");
            } catch (RuntimeException expected) {
                assertTrue(expected.getCause() instanceof FileEffectException,
                        "The plugin execution boundary must preserve the file effect failure as its cause");
                FileEffectException fileFailure = (FileEffectException) expected.getCause();
                assertTrue(fileFailure.getExternalEffectDisposition() == ExternalEffectDisposition.UNKNOWN
                                || fileFailure.getExternalEffectDisposition() == ExternalEffectDisposition.FAILED,
                        "A failed target publication must expose its best-known outcome");
                assertTrue(fileFailure.getMessage().contains("Failed to write file"),
                        "The cause must identify the failed write");
            }

            assertTrue(Files.isDirectory(targetDirectory),
                    "A failed write must leave the pre-existing directory intact");
        } finally {
            Files.deleteIfExists(targetDirectory);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void failedAtomicPublicationLeavesExistingDirectoryIntact() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-publish-failure-");
        Path targetDirectory = directory.resolve("target");
        Files.createDirectory(targetDirectory);

        try {
            try {
                FilePlugin.writeFileContent(targetDirectory, new byte[] {1, 2, 3}, false);
                fail("Replacing a directory with a file must fail");
            } catch (IOException expected) {
                ExternalEffectDisposition disposition = findDisposition(expected);
                assertTrue(disposition == ExternalEffectDisposition.UNKNOWN
                                || disposition == ExternalEffectDisposition.FAILED,
                        "A failed publication must report either an explicit failure or an ambiguous outcome");
            }

            assertTrue(Files.isDirectory(targetDirectory),
                    "A failed atomic publication must leave the existing target intact");
            try (java.util.stream.Stream<Path> children = Files.list(directory)) {
                assertTrue(children.count() == 1,
                        "The temporary sibling file must be removed after publication failure");
            }
        } finally {
            Files.deleteIfExists(targetDirectory);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void ambiguousPublicationReportsUnknownEvenWhenMoveCommitted() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-ambiguous-publish-");
        Path target = directory.resolve("result.bin");
        byte[] original = new byte[] {1, 2, 3};
        byte[] replacement = new byte[] {9, 8, 7};
        Files.write(target, original);

        try {
            try {
                FilePlugin.writeFileContent(target, replacement, false,
                        path -> Files.newOutputStream(path),
                        (temporary, destination) -> {
                            Files.move(temporary, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            throw new IOException("injected failure after publication committed");
                        });
                fail("A post-publication transport-style failure must be surfaced");
            } catch (IOException expected) {
                assertEquals(findDisposition(expected), ExternalEffectDisposition.UNKNOWN,
                        "The move may have committed even though the provider reported failure");
            }

            assertTrue(Arrays.equals(replacement, Files.readAllBytes(target)),
                    "The test must prove that publication committed before the failure was observed");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    private static ExternalEffectDisposition findDisposition(Throwable failure) {
        for (Throwable suppressed : failure.getSuppressed()) {
            if (suppressed instanceof ExternalEffectDispositionAware) {
                return ((ExternalEffectDispositionAware) suppressed).getExternalEffectDisposition();
            }
        }
        return null;
    }

}
