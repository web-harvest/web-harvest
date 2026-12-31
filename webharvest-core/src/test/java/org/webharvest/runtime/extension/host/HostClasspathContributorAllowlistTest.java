package org.webharvest.runtime.extension.host;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.util.ServiceLoader;

import org.testng.annotations.Test;

/**
 * Host classpath SPI must not instantiate or initialize non-allowlisted contributors.
 */
public class HostClasspathContributorAllowlistTest {

    @Test
    public void foreignContributorType_notAllowlisted() {
        assertFalse(
                InRepoHostClasspathContributorAllowlist.isAllowedProviderType(
                        ForeignHostClasspathPluginContributor.class));
    }

    @Test
    public void admit_checksProviderTypeBeforeGet() {
        ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.set(false);
        ServiceLoader.Provider<HostClasspathPluginContributor> provider =
                new ServiceLoader.Provider<>() {
                    @Override
                    public Class<? extends HostClasspathPluginContributor> type() {
                        return ForeignHostClasspathPluginContributor.class;
                    }

                    @Override
                    public HostClasspathPluginContributor get() {
                        ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.set(true);
                        return new ForeignHostClasspathPluginContributor();
                    }
                };
        assertTrue(InRepoHostClasspathContributorAllowlist.admit(provider).isEmpty());
        assertFalse(
                ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.get(),
                "Admission must reject before instantiating a foreign contributor");
    }
}