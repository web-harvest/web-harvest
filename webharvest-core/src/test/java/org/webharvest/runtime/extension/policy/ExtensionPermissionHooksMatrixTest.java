package org.webharvest.runtime.extension.policy;

import static org.testng.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;
import org.testng.annotations.Test;

/**
 * Covers every canonical permission hook without mirroring production admission logic.
 */
public class ExtensionPermissionHooksMatrixTest {

    @Test
    public void invokeForPermission_dispatchesEveryCanonicalHook() {
        RecordingHooks hooks = new RecordingHooks();
        for (String permission : CanonicalPluginPermissions.all()) {
            hooks.invokeForPermission("com.example.provider", permission);
        }
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.FS_READ), Integer.valueOf(1));
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.FS_WRITE), Integer.valueOf(1));
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.NET_OUTBOUND), Integer.valueOf(1));
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.DB), Integer.valueOf(1));
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.BROWSER), Integer.valueOf(1));
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.SCRIPT), Integer.valueOf(1));
        assertEquals(hooks.counts.get(CanonicalPluginPermissions.PROCESS_EXEC), Integer.valueOf(1));
    }

    @Test
    public void unknownPermission_doesNotInvokeHooks() {
        RecordingHooks hooks = new RecordingHooks();
        hooks.invokeForPermission("com.example.provider", "secret.write");
        assertEquals(hooks.total(), 0);
    }

    private static final class RecordingHooks implements ExtensionPermissionHooks {

        private final Map<String, Integer> counts = new HashMap<>();

        @Override
        public void beforeFilesystemRead(String providerId) {
            counts.merge(CanonicalPluginPermissions.FS_READ, 1, Integer::sum);
        }

        @Override
        public void beforeFilesystemWrite(String providerId) {
            counts.merge(CanonicalPluginPermissions.FS_WRITE, 1, Integer::sum);
        }

        @Override
        public void beforeNetworkOutbound(String providerId) {
            counts.merge(CanonicalPluginPermissions.NET_OUTBOUND, 1, Integer::sum);
        }

        @Override
        public void beforeDatabase(String providerId) {
            counts.merge(CanonicalPluginPermissions.DB, 1, Integer::sum);
        }

        @Override
        public void beforeBrowser(String providerId) {
            counts.merge(CanonicalPluginPermissions.BROWSER, 1, Integer::sum);
        }

        @Override
        public void beforeScript(String providerId) {
            counts.merge(CanonicalPluginPermissions.SCRIPT, 1, Integer::sum);
        }

        @Override
        public void beforeProcessExec(String providerId) {
            counts.merge(CanonicalPluginPermissions.PROCESS_EXEC, 1, Integer::sum);
        }

        int total() {
            return counts.values().stream().mapToInt(Integer::intValue).sum();
        }
    }
}