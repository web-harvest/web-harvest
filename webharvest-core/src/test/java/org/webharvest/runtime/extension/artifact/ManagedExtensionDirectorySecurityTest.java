package org.webharvest.runtime.extension.artifact;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import org.testng.annotations.Test;
import org.webharvest.runtime.extension.policy.ManagedExtensionGrantDocument;

public class ManagedExtensionDirectorySecurityTest {

    @Test
    public void rootOthersWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-root-ow");
        Files.setPosixFilePermissions(
                root,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.OTHERS_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void rootGroupWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-root-gw");
        Files.setPosixFilePermissions(
                root,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void incomingGroupWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-incoming-gw");
        secureRoot(root);
        Path incoming = root.resolve("incoming");
        Files.createDirectory(incoming);
        Files.setPosixFilePermissions(
                incoming,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void storeOthersWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-store-ow");
        secureRoot(root);
        Path store = root.resolve("store");
        Files.createDirectory(store);
        Files.setPosixFilePermissions(
                store,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.OTHERS_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void grantsJsonOthersWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-grants-ow");
        secureRoot(root);
        Path grants = root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME);
        Files.writeString(grants, "{\"providers\":[]}", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(
                grants,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OTHERS_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void incomingJarOthersWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-jar-ow");
        secureRoot(root);
        Path incoming = root.resolve("incoming");
        Files.createDirectory(incoming);
        secureDir(incoming);
        Path jar = incoming.resolve("plugin.jar");
        Files.write(jar, new byte[] {1, 2, 3});
        Files.setPosixFilePermissions(
                jar,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OTHERS_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void rootSymlink_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path real = Files.createTempDirectory("sec-real-root");
        secureRoot(real);
        Path linkParent = Files.createTempDirectory("sec-link-parent");
        Path link = linkParent.resolve("managed-link");
        Files.createSymbolicLink(link, real);
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(link));
    }

    @Test
    public void secureLayout_accepted() throws Exception {
        Path root = Files.createTempDirectory("sec-ok");
        if (posixSupported()) {
            secureRoot(root);
        }
        ManagedExtensionDirectory.open(root);
        Path grants = root.resolve(ManagedExtensionGrantDocument.GRANTS_FILE_NAME);
        Files.writeString(grants, "{\"providers\":[]}", StandardCharsets.UTF_8);
        if (posixSupported()) {
            secureFile(grants);
        }
        assertTrue(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

  @Test
  public void incomingSymlink_rejected() throws Exception {
    if (!posixSupported()) {
      return;
    }
    Path root = Files.createTempDirectory("sec-incoming-link");
    secureRoot(root);
    Path realIncoming = Files.createTempDirectory("sec-real-incoming");
    secureDir(realIncoming);
    Files.createSymbolicLink(root.resolve("incoming"), realIncoming);
    assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
  }

    @Test
    public void missingRootLayout_accepted() throws Exception {
        Path parent = Files.createTempDirectory("sec-missing-parent");
        Path missing = parent.resolve("no-managed-root");
        assertTrue(ManagedExtensionDirectorySecurity.isSecureForHost(missing));
    }

    @Test
    public void rootRegularFile_rejected() throws Exception {
        Path fileRoot = Files.createTempFile("sec-file-root", ".dat");
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(fileRoot));
    }

    @Test
    public void incomingRegularFile_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-incoming-file");
        secureRoot(root);
        Files.writeString(root.resolve("incoming"), "not-a-directory");
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void stagingGroupWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-staging-gw");
        secureRoot(root);
        Path staging = root.resolve(".staging");
        Files.createDirectory(staging);
        Files.setPosixFilePermissions(
                staging,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void nestedStoreDirectoryGroupWritable_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-nested-store");
        secureRoot(root);
        Path store = root.resolve("store");
        Files.createDirectory(store);
        secureDir(store);
        Path nested = store.resolve("provider");
        Files.createDirectory(nested);
        Files.setPosixFilePermissions(
                nested,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_WRITE));
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    @Test
    public void symlinkInsideIncomingWalk_rejected() throws Exception {
        if (!posixSupported()) {
            return;
        }
        Path root = Files.createTempDirectory("sec-walk-link");
        secureRoot(root);
        Path incoming = root.resolve("incoming");
        Files.createDirectory(incoming);
        secureDir(incoming);
        Path realJar = Files.createTempFile("sec-real-jar", ".jar");
        Files.createSymbolicLink(incoming.resolve("plugin.jar"), realJar);
        assertFalse(ManagedExtensionDirectorySecurity.isSecureForHost(root));
    }

    private static boolean posixSupported() {
        try {
            Path temp = Files.createTempDirectory("posix-probe");
            return Files.getFileAttributeView(
                    temp, java.nio.file.attribute.PosixFileAttributeView.class) != null;
        } catch (Exception failure) {
            return false;
        }
    }

    private static void secureRoot(Path root) throws Exception {
        Files.setPosixFilePermissions(
                root,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE));
    }

    private static void secureDir(Path dir) throws Exception {
        Files.setPosixFilePermissions(
                dir,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE));
    }

    private static void secureFile(Path file) throws Exception {
        Files.setPosixFilePermissions(
                file,
                EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
    }
}