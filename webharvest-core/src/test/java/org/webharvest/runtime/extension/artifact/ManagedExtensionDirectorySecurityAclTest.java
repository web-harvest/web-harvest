package org.webharvest.runtime.extension.artifact;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.List;
import org.testng.annotations.Test;

public class ManagedExtensionDirectorySecurityAclTest {

    @Test
    public void everyoneWriteData_denied() throws Exception {
        UserPrincipal owner = () -> "owner";
        UserPrincipal everyone = () -> "Everyone";
        List<AclEntry> entries = List.of(
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(everyone)
                        .setPermissions(AclEntryPermission.WRITE_DATA)
                        .build());
        assertTrue(ManagedExtensionDirectorySecurity.aclGrantsWriteToNonOwner(entries, owner));
    }

    @Test
    public void nonOwnerAppendData_denied() throws Exception {
        UserPrincipal owner = () -> "owner";
        UserPrincipal users = () -> "Users";
        List<AclEntry> entries = List.of(
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(users)
                        .setPermissions(AclEntryPermission.APPEND_DATA)
                        .build());
        assertTrue(ManagedExtensionDirectorySecurity.aclGrantsWriteToNonOwner(entries, owner));
    }

    @Test
    public void nonOwnerWriteAcl_denied() throws Exception {
        UserPrincipal owner = () -> "owner";
        UserPrincipal administrators = () -> "Administrators";
        List<AclEntry> entries = List.of(
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(administrators)
                        .setPermissions(AclEntryPermission.WRITE_ACL)
                        .build());
        assertTrue(ManagedExtensionDirectorySecurity.aclGrantsWriteToNonOwner(entries, owner));
    }

    @Test
    public void ownerAndSystemReadOnly_allowed() throws Exception {
        UserPrincipal owner = () -> "owner";
        UserPrincipal system = () -> "SYSTEM";
        List<AclEntry> entries = List.of(
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(owner)
                        .setPermissions(
                                AclEntryPermission.READ_DATA,
                                AclEntryPermission.READ_ATTRIBUTES,
                                AclEntryPermission.READ_ACL)
                        .build(),
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(system)
                        .setPermissions(
                                AclEntryPermission.READ_DATA,
                                AclEntryPermission.READ_ATTRIBUTES)
                        .build());
        assertFalse(ManagedExtensionDirectorySecurity.aclGrantsWriteToNonOwner(entries, owner));
    }

    @Test
    public void aclViewUnavailable_failClosed() throws Exception {
        Path path = Files.createTempFile("acl-unavailable", ".txt");
        assertTrue(ManagedExtensionDirectorySecurity.isWritableByOthers(
                path, null, null));
    }

    @Test
    public void mockedAclViewEveryoneWriteData_denied() throws Exception {
        Path path = Files.createTempFile("acl-mock", ".txt");
        UserPrincipal owner = Files.getOwner(path);
        AclFileAttributeView aclView = mock(AclFileAttributeView.class);
        UserPrincipal everyone = () -> "Everyone";
        when(aclView.getAcl()).thenReturn(List.of(
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(everyone)
                        .setPermissions(AclEntryPermission.WRITE_DATA)
                        .build()));
        assertTrue(ManagedExtensionDirectorySecurity.isWritableByOthers(path, null, aclView));
    }

    @Test
    public void mockedNullAclView_denied() throws Exception {
        Path path = Files.createTempFile("acl-null-view", ".txt");
        assertTrue(ManagedExtensionDirectorySecurity.isWritableByOthers(path, null, null));
    }

    @Test
    public void ownerOnlyWrite_allowed() throws Exception {
        UserPrincipal owner = () -> "owner";
        List<AclEntry> entries = List.of(
                AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(owner)
                        .setPermissions(EnumSet.of(
                                AclEntryPermission.WRITE_DATA,
                                AclEntryPermission.READ_DATA))
                        .build());
        assertFalse(ManagedExtensionDirectorySecurity.aclGrantsWriteToNonOwner(entries, owner));
    }
}