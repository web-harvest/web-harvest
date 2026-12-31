package org.webharvest.runtime.extension.host;

import static org.testng.Assert.assertFalse;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * Host classpath SPI must not instantiate or initialize non-allowlisted contributors.
 */
public class HostClasspathContributorAllowlistTest {

    @BeforeMethod
    public void resetProbe() {
        ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.set(false);
    }

    @Test
    public void loadAdmitted_skipsForeignContributorWithoutInitializing() {
        HostClasspathContributorLoader.loadAdmitted();
        assertFalse(
                ForeignHostClasspathContributorProbe.CONTRIBUTOR_CONSTRUCTED.get(),
                "Non-allowlisted contributor must not be instantiated");
    }
}