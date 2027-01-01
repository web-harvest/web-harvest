/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.host;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;

import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginProviderDescriptor;

/**
 * Hard-coded allowlist of in-repo optional module contributors the host may load from the classpath.
 */
final class InRepoHostClasspathContributorAllowlist {

    private record AllowedEntry(String providerId, String moduleArtifactId) {
    }

    private static final Map<String, AllowedEntry> BY_TYPE = orderedAllowlist();

    private InRepoHostClasspathContributorAllowlist() {
    }

    private static Map<String, AllowedEntry> orderedAllowlist() {
        Map<String, AllowedEntry> allowed = new LinkedHashMap<>();
        allowed.put(
                "org.webharvest.plugin.db.DatabaseHostClasspathPluginContributor",
                new AllowedEntry("webharvest.database", "webharvest-database"));
        allowed.put(
                "org.webharvest.plugin.ftp.FtpHostClasspathPluginContributor",
                new AllowedEntry("webharvest.ftp", "webharvest-ftp"));
        allowed.put(
                "org.webharvest.plugin.mail.MailHostClasspathPluginContributor",
                new AllowedEntry("webharvest.mail", "webharvest-mail"));
        allowed.put(
                "org.webharvest.plugin.webbrowser.WebBrowserHostClasspathPluginContributor",
                new AllowedEntry("webharvest.webbrowser", "webharvest-webbrowser"));
        allowed.put(
                "org.webharvest.plugin.zip.ZipHostClasspathPluginContributor",
                new AllowedEntry("webharvest.zip", "webharvest-zip"));
        return Map.copyOf(allowed);
    }

    static Optional<AdmittedContributor> admit(ServiceLoader.Provider<HostClasspathPluginContributor> provider) {
        Objects.requireNonNull(provider, "provider");
        Class<? extends HostClasspathPluginContributor> type = provider.type();
        String typeName = type.getName();
        if (!typeName.startsWith("org.webharvest.")) {
            return Optional.empty();
        }
        AllowedEntry entry = allowedEntryFor(typeName);
        if (entry == null) {
            return Optional.empty();
        }
        HostClasspathPluginContributor contributor = provider.get();
        PluginProviderDescriptor declared = contributor.descriptor();
        if (!entry.providerId.equals(declared.providerId())) {
            return Optional.empty();
        }
        PluginProviderDescriptor hostDescriptor = descriptorWithHostProvenance(declared, entry.moduleArtifactId);
        return Optional.of(new AdmittedContributor(contributor, hostDescriptor));
    }

    static boolean isAllowedProviderType(Class<?> type) {
        return type != null
                && type.getName().startsWith("org.webharvest.")
                && allowedEntryFor(type.getName()) != null;
    }

    private static AllowedEntry allowedEntryFor(String typeName) {
        AllowedEntry entry = BY_TYPE.get(typeName);
        if (entry != null) {
            return entry;
        }
        if (ideTestContributorsEnabled()
                && "org.webharvest.server.manager.PauseResumeBlockingPluginContributor".equals(
                        typeName)) {
            return new AllowedEntry("webharvest.ide.tests.pause", "webharvest-ide-test");
        }
        if (hostClasspathTestContributorsEnabled()
                && "org.webharvest.runtime.extension.host.BuiltinCollisionHostClasspathContributor"
                        .equals(typeName)) {
            return new AllowedEntry("webharvest.test.collision", "webharvest-core-test");
        }
        return null;
    }

    private static boolean ideTestContributorsEnabled() {
        return Boolean.getBoolean("webharvest.hostClasspath.allowIdeTestContributors");
    }

    private static boolean hostClasspathTestContributorsEnabled() {
        return Boolean.getBoolean("webharvest.hostClasspath.allowTestContributors");
    }

    private static PluginProviderDescriptor descriptorWithHostProvenance(
            PluginProviderDescriptor declared,
            String moduleArtifactId) {
        return new PluginProviderDescriptor(
                declared.providerId(),
                declared.providerVersion(),
                declared.descriptorVersion(),
                declared.spiVersion(),
                declared.coreCompatibility(),
                moduleArtifactId,
                "host-classpath:" + moduleArtifactId,
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.HOST_CLASSPATH,
                        moduleArtifactId),
                null,
                declared.components());
    }

    record AdmittedContributor(
            HostClasspathPluginContributor contributor,
            PluginProviderDescriptor hostDescriptor) {
    }
}