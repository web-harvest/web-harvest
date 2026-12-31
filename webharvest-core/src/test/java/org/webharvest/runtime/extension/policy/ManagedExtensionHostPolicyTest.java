package org.webharvest.runtime.extension.policy;

import org.testng.annotations.Test;
import org.webharvest.plugin.spi.CoreBuiltinDescriptorCatalog;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.extension.artifact.ArtifactContentDigest;
import org.webharvest.runtime.extension.artifact.JarPluginDescriptorReader;
import org.webharvest.runtime.extension.artifact.ManagedExtensionDirectory;
import org.webharvest.runtime.extension.artifact.TestExtensionJarBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ManagedExtensionHostPolicyTest {

  private static final Set<String> KNOWN = CanonicalPluginPermissions.all();

  @Test
  public void builtInProvider_isAlwaysExecutable() {
    ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(KNOWN);
    PluginProviderDescriptor builtIn = CoreBuiltinDescriptorCatalog.descriptor();
    ExtensionProviderAdmission admission = policy.admission(builtIn);
    assertTrue(admission.executable());
    assertTrue(policy.describe(builtIn).executable());
  }

  @Test
  public void externalProvider_defaultDeny_withoutEnablementOrGrant() throws Exception {
    PluginProviderDescriptor external = externalCsvProvider();
    ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(KNOWN);
    ExtensionProviderAdmission admission = policy.admission(external);
    assertFalse(admission.executable());
    assertEquals(
            admission.denial().orElseThrow().category(),
            ExtensionPolicyDiagnostic.NOT_ENABLED);
    ExtensionProviderPolicyState state = policy.describe(external);
    assertTrue(state.discovered());
    assertFalse(state.enabled());
    assertFalse(state.authorized());
    assertFalse(state.executable());
  }

  @Test
  public void externalProvider_enabledButUnauthorized_whenGrantMissing() throws Exception {
    PluginProviderDescriptor external = externalCsvProvider();
    ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(KNOWN);
    policy.enableExternalProvider(external.providerId());
    ExtensionProviderAdmission admission = policy.admission(external);
    assertFalse(admission.executable());
    assertEquals(
            admission.denial().orElseThrow().category(),
            ExtensionPolicyDiagnostic.DEFAULT_DENY);
    ExtensionProviderPolicyState state = policy.describe(external);
    assertTrue(state.enabled());
    assertFalse(state.authorized());
  }

  @Test
  public void externalProvider_grantInvalidated_whenArtifactDigestChanges() throws Exception {
    PluginProviderDescriptor first = externalCsvProvider();
    ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(KNOWN);
    policy.enableExternalProvider(first.providerId());
    policy.grantExternal(new ExternalExtensionProviderGrant(
            first.providerId(),
            ArtifactContentDigest.parse(first.artifactDigest()),
            Set.of()));
    assertTrue(policy.admission(first).executable());

    PluginProviderDescriptor updated = new PluginProviderDescriptor(
            first.providerId(),
            "2.0.0",
            first.descriptorVersion(),
            first.spiVersion(),
            first.coreCompatibility(),
            first.artifactId(),
            ArtifactContentDigest.sha256OfBytes(new byte[] {9}).value(),
            first.provenance(),
            null,
            first.components());
    ExtensionProviderAdmission admission = policy.admission(updated);
    assertFalse(admission.executable());
    assertEquals(
            admission.denial().orElseThrow().category(),
            ExtensionPolicyDiagnostic.GRANT_DIGEST_MISMATCH);
  }

  @Test
  public void externalProvider_unknownPermissionDenied() throws Exception {
    PluginProviderDescriptor external = externalProviderRequiring("secret.capability");
    ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(KNOWN);
    policy.enableExternalProvider(external.providerId());
    policy.grantExternal(new ExternalExtensionProviderGrant(
            external.providerId(),
            ArtifactContentDigest.parse(external.artifactDigest()),
            Set.of("secret.capability")));
    ExtensionProviderAdmission admission = policy.admission(external);
    assertFalse(admission.executable());
    assertEquals(
            admission.denial().orElseThrow().category(),
            ExtensionPolicyDiagnostic.UNKNOWN_PERMISSION);
  }

  @Test
  public void externalProvider_permitted_whenEnabledGrantedAndPermissionsKnown() throws Exception {
    PluginProviderDescriptor external = externalProviderRequiring(CanonicalPluginPermissions.NET_OUTBOUND);
    ManagedExtensionHostPolicy policy = new ManagedExtensionHostPolicy(KNOWN);
    policy.enableExternalProvider(external.providerId());
    policy.grantExternal(new ExternalExtensionProviderGrant(
            external.providerId(),
            ArtifactContentDigest.parse(external.artifactDigest()),
            Set.of(CanonicalPluginPermissions.NET_OUTBOUND)));
    assertTrue(policy.admission(external).executable());
    ExtensionProviderPolicyState state = policy.describe(external);
    assertTrue(state.enabled());
    assertTrue(state.authorized());
    assertTrue(state.executable());
  }

  private static PluginProviderDescriptor externalCsvProvider() throws Exception {
    Path root = Files.createTempDirectory("policy-external");
    ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
    TestExtensionJarBuilder.writeCsvFixtureJar(directory.incomingDir(), "plugin.jar");
    var artifact = directory.promoteIncoming(
            directory.incomingDir().resolve("plugin.jar"),
            "plugin.jar");
    var scan = JarPluginDescriptorReader.scan(directory, artifact);
    assertTrue(scan.accepted(), scan.diagnostics().toString());
  return scan.providers().get(0);
  }

  private static PluginProviderDescriptor externalProviderRequiring(String permission) throws Exception {
    Path root = Files.createTempDirectory("policy-perm");
    ManagedExtensionDirectory directory = ManagedExtensionDirectory.open(root);
    String json = ""
            + "{"
            + "\"providers\":[{"
            + "\"providerId\":\"com.example.perm\","
            + "\"providerVersion\":\"1.0.0\","
            + "\"descriptorVersion\":\"1\","
            + "\"spiVersion\":\"1.0.0-preview\","
            + "\"coreCompatibility\":{\"minimumInclusive\":\"2.3.1\",\"maximumExclusive\":\"\"},"
            + "\"artifactId\":\"perm\","
            + "\"artifactDigest\":\"sha256:0000000000000000000000000000000000000000000000000000000000000000\","
            + "\"sourceId\":\"perm\","
            + "\"components\":[{"
            + "\"pluginId\":\"perm.plugin\","
            + "\"factoryId\":\"perm.factory\","
            + "\"xmlName\":{\"namespaceUri\":\"\",\"localName\":\"perm\"},"
            + "\"requiredPermissions\":[\"" + permission + "\"],"
            + "\"invocationMode\":\"SERIALIZED\""
            + "}]"
            + "}]"
            + "}";
    TestExtensionJarBuilder.writeJar(directory.incomingDir(), "perm.jar", json);
    var artifact = directory.promoteIncoming(directory.incomingDir().resolve("perm.jar"), "perm.jar");
    var scan = JarPluginDescriptorReader.scan(directory, artifact);
    assertTrue(scan.accepted(), scan.diagnostics().toString());
    return scan.providers().get(0);
  }
}