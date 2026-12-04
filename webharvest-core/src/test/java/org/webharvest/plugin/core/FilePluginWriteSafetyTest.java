package org.webharvest.plugin.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Set;

import org.testng.annotations.Test;
import org.webharvest.exception.FileException;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.ExternalEffectDispositionAware;
import org.webharvest.runtime.ScraperContext;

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
                assertTrue(expected.getMessage().contains("Failed while appending"),
                        "The append failure must retain its operation context");
                assertTrue(expected instanceof ExternalEffectDispositionAware,
                        "Append failures must expose their external-effect disposition");
                assertTrue(((ExternalEffectDispositionAware) expected).getExternalEffectDisposition()
                                == ExternalEffectDisposition.FAILED,
                        "A failed append write must report FAILED even when a prefix was written");
                assertTrue(expected.getCause().getMessage().contains("injected failure"),
                        "The original append I/O failure must remain visible as the cause");
            }

            assertTrue(Arrays.equals(new byte[] {1, 2, 3}, Files.readAllBytes(target)),
                    "Append I/O failure may leave the prefix already written to the target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void interruptedAppendAfterOpeningReportsUnknownDisposition() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-interrupted-append-");
        Path target = directory.resolve("result.bin");
        Files.write(target, new byte[] {1, 2});

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {3, 4}, true, path -> new OutputStream() {
                    private final OutputStream delegate = Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);

                    @Override
                    public void write(int value) throws IOException {
                        delegate.write(value);
                        throw new java.io.InterruptedIOException("injected append interruption");
                    }

                    @Override
                    public void write(byte[] bytes, int offset, int length) throws IOException {
                        delegate.write(bytes, offset, 1);
                        delegate.flush();
                        throw new java.io.InterruptedIOException("injected append interruption");
                    }

                    @Override
                    public void close() throws IOException {
                        delegate.close();
                    }
                });
                fail("An interrupted append must preserve cancellation");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted(),
                        "The interrupt flag must be restored after append cancellation");
                assertTrue(expected.getSuppressed().length == 1,
                        "Cancellation must carry one authoritative effect disposition");
                assertTrue(expected.getSuppressed()[0] instanceof ExternalEffectDispositionAware,
                        "Cancellation evidence must implement the shared disposition contract");
                assertTrue(((ExternalEffectDispositionAware) expected.getSuppressed()[0])
                                .getExternalEffectDisposition() == ExternalEffectDisposition.UNKNOWN,
                        "An interrupted in-place append may have partially modified the target");
            } finally {
                Thread.interrupted();
            }

            assertTrue(Arrays.equals(new byte[] {1, 2, 3}, Files.readAllBytes(target)),
                    "The interrupted append may leave the prefix already written to the target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
            Thread.interrupted();
        }
    }

    @Test
    public void interruptedAppendWhileOpeningReportsUnknownDisposition() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-interrupted-open-");
        Path target = directory.resolve("result.bin");

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {3, 4}, true, path -> {
                    try (OutputStream output = Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
                        output.write(1);
                    }
                    throw new java.io.InterruptedIOException("injected open interruption after create");
                });
                fail("An interrupted append open must preserve cancellation");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted(),
                        "The interrupt flag must be restored after append-open cancellation");
                assertTrue(expected.getSuppressed().length == 1,
                        "Cancellation must carry one authoritative effect disposition");
                assertTrue(((ExternalEffectDispositionAware) expected.getSuppressed()[0])
                                .getExternalEffectDisposition() == ExternalEffectDisposition.UNKNOWN,
                        "An interrupted append open may already have created the target");
            } finally {
                Thread.interrupted();
            }
            assertTrue(Files.exists(target), "The injected open failure must have created the target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
            Thread.interrupted();
        }
    }

    @Test
    public void interruptedAppendWhileClosingReportsUnknownDisposition() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-interrupted-close-");
        Path target = directory.resolve("result.bin");
        Files.write(target, new byte[] {1, 2});

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {3, 4}, true, path -> new OutputStream() {
                    private final OutputStream delegate = Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);

                    @Override
                    public void write(int value) throws IOException {
                        delegate.write(value);
                    }

                    @Override
                    public void write(byte[] bytes, int offset, int length) throws IOException {
                        delegate.write(bytes, offset, length);
                    }

                    @Override
                    public void close() throws IOException {
                        delegate.close();
                        throw new java.io.InterruptedIOException("injected close interruption");
                    }
                });
                fail("An interrupted append close must preserve cancellation");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted(),
                        "The interrupt flag must be restored after append-close cancellation");
                assertTrue(expected.getSuppressed().length == 1,
                        "Cancellation must carry one authoritative effect disposition");
                assertTrue(((ExternalEffectDispositionAware) expected.getSuppressed()[0])
                                .getExternalEffectDisposition() == ExternalEffectDisposition.UNKNOWN,
                        "A close interruption after a successful write has an inconclusive final outcome");
            } finally {
                Thread.interrupted();
            }
            assertTrue(Arrays.equals(new byte[] {1, 2, 3, 4}, Files.readAllBytes(target)),
                    "The append bytes may already be present when close is interrupted");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
            Thread.interrupted();
        }
    }

    @Test
    public void appendOpenFailureReportsUnknownWhenProviderMayHaveCreatedTarget() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-append-open-failure-");
        Path target = directory.resolve("result.bin");

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {1, 2}, true, path -> {
                    Files.newOutputStream(path, StandardOpenOption.CREATE,
                            StandardOpenOption.WRITE, StandardOpenOption.APPEND).close();
                    throw new IOException("injected failure after append target creation");
                });
                fail("An append-open failure must propagate");
            } catch (IOException expected) {
                assertTrue(expected instanceof ExternalEffectDispositionAware);
                assertTrue(((ExternalEffectDispositionAware) expected).getExternalEffectDisposition()
                                == ExternalEffectDisposition.UNKNOWN,
                        "The append target may have been created before open failed");
            }
            assertTrue(Files.exists(target), "The injected provider failure must leave the created target");
            assertTrue(Files.size(target) == 0L, "The injected provider failure must leave an empty target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void appendCloseFailureAfterSuccessfulWriteReportsUnknown() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-append-close-failure-");
        Path target = directory.resolve("result.bin");
        Files.write(target, new byte[] {1, 2});

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {3, 4}, true, path -> new OutputStream() {
                    private final OutputStream delegate = Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);

                    @Override
                    public void write(int value) throws IOException {
                        delegate.write(value);
                    }

                    @Override
                    public void write(byte[] bytes, int offset, int length) throws IOException {
                        delegate.write(bytes, offset, length);
                    }

                    @Override
                    public void close() throws IOException {
                        delegate.close();
                        throw new IOException("injected close failure after successful append");
                    }
                });
                fail("An append-close failure must propagate");
            } catch (IOException expected) {
                assertTrue(expected instanceof ExternalEffectDispositionAware);
                assertTrue(((ExternalEffectDispositionAware) expected).getExternalEffectDisposition()
                                == ExternalEffectDisposition.UNKNOWN,
                        "A close failure leaves the final append outcome inconclusive");
            }
            assertTrue(Arrays.equals(new byte[] {1, 2, 3, 4}, Files.readAllBytes(target)),
                    "The append may be fully present even when close reports failure");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void appendInterruptionFlagWithoutInterruptedIOExceptionPreservesUnknown() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-append-flag-interrupt-");
        Path target = directory.resolve("result.bin");
        Files.write(target, new byte[] {1, 2});

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {3, 4}, true, path -> new OutputStream() {
                    private final OutputStream delegate = Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);

                    @Override
                    public void write(int value) throws IOException {
                        delegate.write(value);
                    }

                    @Override
                    public void write(byte[] bytes, int offset, int length) throws IOException {
                        delegate.write(bytes, offset, 1);
                        Thread.currentThread().interrupt();
                        throw new IOException("provider failed after cancellation was requested");
                    }

                    @Override
                    public void close() throws IOException {
                        delegate.close();
                    }
                });
                fail("A provider failure after cancellation must preserve interruption");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted());
                assertTrue(expected.getSuppressed().length == 1);
                assertTrue(((ExternalEffectDispositionAware) expected.getSuppressed()[0])
                                .getExternalEffectDisposition() == ExternalEffectDisposition.UNKNOWN);
            } finally {
                Thread.interrupted();
            }
            assertTrue(Arrays.equals(new byte[] {1, 2, 3}, Files.readAllBytes(target)));
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
            Thread.interrupted();
        }
    }

    @Test
    public void appendRejectsMissingOutputFactoryBeforeOpeningTarget() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-append-null-factory-");
        Path target = directory.resolve("result.bin");

        try {
            try {
                FilePlugin.writeFileContent(target, new byte[] {1}, true, null);
                fail("A null append output factory must be rejected");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("cannot be null"));
            }
            assertTrue(!Files.exists(target), "Rejecting the missing factory must not create the target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void existingEffectEvidenceIsNotReplacedByLaterFallback() {
        InterruptedException controlFlow = new InterruptedException("cancelled");
        controlFlow.addSuppressed(new TestDispositionException(ExternalEffectDisposition.UNKNOWN));

        FilePlugin.addFileDispositionEvidence(controlFlow, ExternalEffectDisposition.NOT_STARTED);

        assertTrue(controlFlow.getSuppressed().length == 1,
                "The first concrete effect disposition must remain authoritative");
        assertTrue(((ExternalEffectDispositionAware) controlFlow.getSuppressed()[0])
                        .getExternalEffectDisposition() == ExternalEffectDisposition.UNKNOWN);
    }

    @Test
    public void confirmedEffectEvidenceIsNotReplacedByLaterFallback() {
        InterruptedException controlFlow = new InterruptedException("cancelled after publication");

        FilePlugin.addFileDispositionEvidence(controlFlow, ExternalEffectDisposition.CONFIRMED);
        FilePlugin.addFileDispositionEvidence(controlFlow, ExternalEffectDisposition.NOT_STARTED);

        assertTrue(controlFlow.getSuppressed().length == 1,
                "A later fallback must not overwrite confirmed target publication");
        assertTrue(((ExternalEffectDispositionAware) controlFlow.getSuppressed()[0])
                        .getExternalEffectDisposition() == ExternalEffectDisposition.CONFIRMED);
    }

    @Test
    public void fallbackEvidenceIsAddedWhenExistingSuppressedEvidenceHasNoDisposition() {
        InterruptedException controlFlow = new InterruptedException("cancelled");
        controlFlow.addSuppressed(new TestDispositionException(null));

        FilePlugin.addFileDispositionEvidence(controlFlow, ExternalEffectDisposition.NOT_STARTED);

        assertTrue(controlFlow.getSuppressed().length == 2);
        assertTrue(((ExternalEffectDispositionAware) controlFlow.getSuppressed()[1])
                        .getExternalEffectDisposition() == ExternalEffectDisposition.NOT_STARTED);
    }

    private static final class TestDispositionException extends RuntimeException
            implements ExternalEffectDispositionAware {
        private static final long serialVersionUID = 1L;
        private final ExternalEffectDisposition disposition;

        private TestDispositionException(ExternalEffectDisposition disposition) {
            this.disposition = disposition;
        }

        @Override
        public ExternalEffectDisposition getExternalEffectDisposition() {
            return disposition;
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
                // Expected: replacement must not begin when cancellation is already visible.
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

            FilePlugin plugin = new FilePlugin();
            plugin.initialize(configuration);

            try {
                plugin.execute(new ScraperContext());
                fail("A failed write must not be reported as EmptyVariable success");
            } catch (RuntimeException expected) {
                assertTrue(expected.getCause() instanceof FileException,
                        "The plugin execution boundary must preserve the file failure as its cause");
                assertTrue(expected.getCause().getMessage().contains("Failed to write file"),
                        "The cause must identify the failed write");
                assertTrue(expected.getCause() instanceof ExternalEffectDispositionAware,
                        "File write failures must expose their effect disposition");
                assertTrue(((ExternalEffectDispositionAware) expected.getCause()).getExternalEffectDisposition() != null,
                        "The plugin boundary must preserve a concrete file-effect disposition");
            }

            assertTrue(Files.isDirectory(targetDirectory),
                    "A failed write must leave the pre-existing directory intact");
        } finally {
            Files.deleteIfExists(targetDirectory);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void pluginReportsNotStartedWhenParentDirectoryIsMissing() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-not-started-");
        Path target = directory.resolve("missing").resolve("result.bin");

        try {
            DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                    "file", "http://org.webharvest/schema/2.1/core", "file");
            configuration.setProperty("path", target.toString());
            configuration.setProperty("action", "write");
            configuration.setProperty("type", "binary");

            FilePlugin plugin = new FilePlugin();
            plugin.initialize(configuration);

            try {
                plugin.execute(new ScraperContext());
                fail("A write with a missing parent directory must fail");
            } catch (RuntimeException expected) {
                assertTrue(expected.getCause() instanceof ExternalEffectDispositionAware,
                        "Preflight file failures must expose the shared disposition");
                assertTrue(((ExternalEffectDispositionAware) expected.getCause())
                                .getExternalEffectDisposition() == ExternalEffectDisposition.NOT_STARTED,
                        "A preflight failure must report that the target write was not started");
            }
            assertTrue(!Files.exists(target.getParent()),
                    "A preflight failure must not create missing parent directories");
        } finally {
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void interruptedPluginReplacementReportsNotStarted() throws Exception {
        Path directory = Files.createTempDirectory("file-plugin-interrupted-plugin-");
        Path target = directory.resolve("result.bin");
        byte[] original = new byte[] {5, 4, 3};
        Files.write(target, original);

        try {
            DefaultPluginConfiguration configuration = new DefaultPluginConfiguration(
                    "file", "http://org.webharvest/schema/2.1/core", "file");
            configuration.setProperty("path", target.toString());
            configuration.setProperty("action", "write");
            configuration.setProperty("type", "binary");

            FilePlugin plugin = new FilePlugin();
            plugin.initialize(configuration);

            Thread.currentThread().interrupt();
            try {
                plugin.execute(new ScraperContext());
                fail("An interrupted replacement must propagate cancellation");
            } catch (InterruptedException expected) {
                assertTrue(Thread.currentThread().isInterrupted(),
                        "The interrupt flag must be restored by the plugin boundary");
                assertTrue(expected.getSuppressed().length == 1,
                        "Cancellation must carry one authoritative file-effect disposition");
                assertTrue(expected.getSuppressed()[0] instanceof ExternalEffectDispositionAware,
                        "Cancellation evidence must implement the shared disposition contract");
                assertTrue(((ExternalEffectDispositionAware) expected.getSuppressed()[0])
                                .getExternalEffectDisposition() == ExternalEffectDisposition.NOT_STARTED,
                        "Cancellation before publication must report NOT_STARTED");
            } finally {
                Thread.interrupted();
            }

            assertTrue(Arrays.equals(original, Files.readAllBytes(target)),
                    "Cancellation before publication must preserve the previous target");
        } finally {
            Files.deleteIfExists(target);
            Files.deleteIfExists(directory);
            Thread.interrupted();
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
                // The staged file must not replace or damage the existing directory.
                assertTrue(expected instanceof ExternalEffectDispositionAware,
                        "Atomic publication failures must expose their external-effect disposition");
                assertTrue(((ExternalEffectDispositionAware) expected).getExternalEffectDisposition()
                                == ExternalEffectDisposition.UNKNOWN,
                        "A failed atomic move must be reported conservatively as UNKNOWN");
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
}
