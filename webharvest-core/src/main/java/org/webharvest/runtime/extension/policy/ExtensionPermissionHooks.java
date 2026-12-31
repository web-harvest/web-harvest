/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

/**
 * Host hooks consulted when an admitted external provider exercises a granted permission.
 *
 * <p>Permissions are an activation gate, not a sandbox; hooks exist for observability and
 * future enforcement. Default implementations are no-ops.</p>
 */
public interface ExtensionPermissionHooks {

    /** No permission enforcement beyond activation policy. */
    ExtensionPermissionHooks NO_OP = new ExtensionPermissionHooks() { };

    /**
     * Invoked before filesystem read on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeFilesystemRead(String providerId) {
    }

    /**
     * Invoked before filesystem write on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeFilesystemWrite(String providerId) {
    }

    /**
     * Invoked before outbound network use on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeNetworkOutbound(String providerId) {
    }

    /**
     * Invoked before database access on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeDatabase(String providerId) {
    }

    /**
     * Invoked before browser automation on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeBrowser(String providerId) {
    }

    /**
     * Invoked before script evaluation on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeScript(String providerId) {
    }

    /**
     * Invoked before process execution on behalf of an external provider.
     *
     * @param providerId external provider id
     */
    default void beforeProcessExec(String providerId) {
    }

    /**
     * Invokes the hook that corresponds to {@code permission} for {@code providerId}.
     *
     * @param providerId external provider id
     * @param permission canonical permission identifier
     */
    default void invokeForPermission(String providerId, String permission) {
        switch (permission) {
            case CanonicalPluginPermissions.FS_READ -> beforeFilesystemRead(providerId);
            case CanonicalPluginPermissions.FS_WRITE -> beforeFilesystemWrite(providerId);
            case CanonicalPluginPermissions.NET_OUTBOUND -> beforeNetworkOutbound(providerId);
            case CanonicalPluginPermissions.DB -> beforeDatabase(providerId);
            case CanonicalPluginPermissions.BROWSER -> beforeBrowser(providerId);
            case CanonicalPluginPermissions.SCRIPT -> beforeScript(providerId);
            case CanonicalPluginPermissions.PROCESS_EXEC -> beforeProcessExec(providerId);
            default -> {
                // Fail-closed activation already rejects unknown permissions.
            }
        }
    }
}