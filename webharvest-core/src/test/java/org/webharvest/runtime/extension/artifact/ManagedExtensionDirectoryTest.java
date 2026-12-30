package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class ManagedExtensionDirectoryTest {

    @Test
    public void promoteAfterCompleteWrite_assignsStableContentDigest() throws Exception {
        Path root = Files.createTempDirectory("managed-ext");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");

        PromotedArtifact first = directory.promoteIncoming(
                directory.incomingDir().resolve("plugin.jar"),
                "plugin.jar");
        PromotedArtifact second = directory.promoteIncoming(
                directory.incomingDir().resolve("plugin.jar"),
                "plugin.jar");

        assertEquals(first.contentDigest(), second.contentDigest());
        assertTrue(Files.exists(first.storedPath()));
        assertEquals(first, second);
    }

    @Test
    public void rejectIncompleteStaging_preservesPriorStoreState() throws Exception {
        Path root = Files.createTempDirectory("managed-ext-staging");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = directory.incomingDir().resolve("plugin.jar");
        Files.createDirectories(directory.incomingDir());
        Files.copy(TestExtensionJarBuilder.writeCsvFixtureJar(root, "seed.jar"), incoming);

        PromotedArtifact promoted = directory.promoteIncoming(incoming, "plugin.jar");
        Path stored = promoted.storedPath();

        try (ManagedExtensionDirectory.StagingSession session = directory.beginStaging("partial.jar")) {
            session.output().write(new byte[] {1, 2, 3});
            session.close();
        }

        assertTrue(Files.exists(stored));
        assertEquals(Files.list(directory.storeDir()).count(), Files.walk(directory.storeDir())
                .filter(Files::isRegularFile)
                .count());
    }

    @Test(expectedExceptions = IOException.class)
    public void promoteIncoming_rejectsPathOutsideIncomingDirectory() throws Exception {
        Path root = Files.createTempDirectory("managed-ext-traversal");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path outside = Files.createTempFile(root, "outside", ".jar");
        directory.promoteIncoming(outside, "outside.jar");
    }

    @Test(expectedExceptions = IOException.class)
    public void promoteIncoming_rejectsSymbolicLink() throws Exception {
        Path root = Files.createTempDirectory("managed-ext-symlink");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path realJar = TestExtensionJarBuilder.writeCsvFixtureJar(root, "real.jar");
        Path link = directory.incomingDir().resolve("link.jar");
        Files.createSymbolicLink(link, realJar);
        directory.promoteIncoming(link, "link.jar");
    }

    @Test
    public void verifyStoredArtifact_rejectsTamperedStoreBytes() throws Exception {
        Path root = Files.createTempDirectory("managed-ext-tamper");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path incoming = TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");
        PromotedArtifact promoted = directory.promoteIncoming(incoming, "plugin.jar");
        Files.write(
                promoted.storedPath(),
                new byte[] {1, 2, 3, 4},
                StandardOpenOption.TRUNCATE_EXISTING);
        try {
            directory.verifyStoredArtifact(promoted);
            throw new AssertionError("expected tampered bytes to fail verification");
        } catch (IOException expected) {
            // expected
        }
    }

    @Test
    public void stagedCommit_promotesIntoStore() throws Exception {
        Path root = Files.createTempDirectory("managed-ext-commit");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        byte[] bytes = Files.readAllBytes(TestExtensionJarBuilder.writeCsvFixtureJar(root, "artifact.jar"));

        try (ManagedExtensionDirectory.StagingSession session = directory.beginStaging("artifact.jar")) {
            session.output().write(bytes);
            PromotedArtifact promoted = session.commit();
            assertTrue(Files.exists(promoted.storedPath()));
        }
    }
}