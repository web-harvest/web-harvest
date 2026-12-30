package org.webharvest.runtime.extension.artifact;

import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ManagedExtensionReconcilerTest {

    @Test
    public void reconcileDetectsAddUpdateRemoveReadd_inDeterministicOrder() throws Exception {
        Path root = Files.createTempDirectory("reconcile");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        ManagedExtensionReconciler reconciler = new ManagedExtensionReconciler();

        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        ManagedExtensionReconcileResult first = reconciler.reconcile(directory);
        assertEquals(first.changeKind().get("a.jar"), ManagedExtensionReconcileResult.ChangeKind.ADDED);
        assertTrue(first.scanResults().get("a.jar").accepted());
        assertEquals(first.descriptors().size(), 1);
        reconciler.commitBaseline(first);

        ManagedExtensionReconcileResult unchangedPass = reconciler.reconcile(directory);
        assertEquals(
                unchangedPass.changeKind().get("a.jar"),
                ManagedExtensionReconcileResult.ChangeKind.UNCHANGED);
        assertEquals(first.desiredStateFingerprint(), unchangedPass.desiredStateFingerprint());

        Files.delete(directory.incomingDir().resolve("a.jar"));
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        Files.writeString(directory.incomingDir().resolve("a.jar"), "updated-bytes");
        ManagedExtensionReconcileResult corruptOnDisk = reconciler.reconcile(directory);
        assertEquals(
                corruptOnDisk.changeKind().get("a.jar"),
                ManagedExtensionReconcileResult.ChangeKind.UNCHANGED);
        assertEquals(
                first.desiredStateFingerprint(),
                corruptOnDisk.desiredStateFingerprint());

        TestExtensionJarBuilder.writeJar(
                directory.incomingDir(),
                "a.jar",
                TestExtensionJarBuilder.providersJsonWithDigest(
                        "sha256:1111111111111111111111111111111111111111111111111111111111111111")
                        .replace("\"1.0.0\"", "\"2.0.0\""));
        ManagedExtensionReconcileResult updated = reconciler.reconcile(directory);
        assertEquals(updated.changeKind().get("a.jar"), ManagedExtensionReconcileResult.ChangeKind.UPDATED);
        assertFalse(first.desiredStateFingerprint().equals(updated.desiredStateFingerprint()));

        Files.delete(directory.incomingDir().resolve("a.jar"));
        ManagedExtensionReconcileResult removed = reconciler.reconcile(directory);
        assertEquals(removed.changeKind().get("a.jar"), ManagedExtensionReconcileResult.ChangeKind.REMOVED);
        assertTrue(removed.artifacts().isEmpty());
        reconciler.commitBaseline(removed);

        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "a.jar");
        ManagedExtensionReconcileResult readded = reconciler.reconcile(directory);
        assertEquals(readded.changeKind().get("a.jar"), ManagedExtensionReconcileResult.ChangeKind.ADDED);
    }

    @Test
    public void reconcileFingerprint_stableAcrossEquivalentDirectoryOrder() throws Exception {
        Path leftRoot = Files.createTempDirectory("reconcile-left");
        Path rightRoot = Files.createTempDirectory("reconcile-right");
        ManagedExtensionDirectory leftDir = ManagedExtensionDirectory.open(leftRoot);
        ManagedExtensionDirectory rightDir = ManagedExtensionDirectory.open(rightRoot);

        TestExtensionJarBuilder.writeCsvFixtureJar(leftDir.incomingDir(), "alpha.jar");
        TestExtensionJarBuilder.writeCsvFixtureJar(leftDir.incomingDir(), "beta.jar");
        TestExtensionJarBuilder.writeCsvFixtureJar(rightDir.incomingDir(), "beta.jar");
        TestExtensionJarBuilder.writeCsvFixtureJar(rightDir.incomingDir(), "alpha.jar");

        ManagedExtensionReconcileResult left = new ManagedExtensionReconciler().reconcile(leftDir);
        ManagedExtensionReconcileResult right = new ManagedExtensionReconciler().reconcile(rightDir);

        assertEquals(left.desiredStateFingerprint(), right.desiredStateFingerprint());
    }

    @Test
    public void corruptDescriptor_rejectsArtifact_isolatesOthersInBatch() throws Exception {
        Path root = Files.createTempDirectory("reconcile-corrupt");
        ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
        TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "good.jar");
        TestExtensionJarBuilder.writeJar(
                directory.incomingDir(),
                "bad.jar",
                "{not-json");

        ManagedExtensionReconcileResult result = new ManagedExtensionReconciler().reconcile(directory);
        assertTrue(result.scanResults().get("good.jar").accepted());
        assertFalse(result.scanResults().get("bad.jar").accepted());
        assertEquals(result.descriptors().size(), 1);
        assertFalse(result.diagnostics().isEmpty());
    }
}