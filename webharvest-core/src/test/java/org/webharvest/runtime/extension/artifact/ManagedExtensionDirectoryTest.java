package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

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

    @Test
    public void promoteIncoming_rejectsPathOutsideIncomingDirectory() throws Exception {
        Path root = Files.createTempDirectory("managed-ext-traversal");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        Path outside = Files.createTempFile(root, "outside", ".jar");
        expectThrows(
                IOException.class,
                () -> directory.promoteIncoming(outside, "outside.jar"));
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