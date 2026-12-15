package org.webharvest.runtime;

import org.testng.annotations.Test;

import static org.testng.Assert.fail;

/**
 * Guards the Core test runtime against accidental Guice or Guava dependencies.
 */
public class CoreDependencyIsolationTest {

    @Test
    public void coreTestClasspathDoesNotContainOptionalIoCFrameworks() {
        assertClassUnavailable("com.google.inject.Inject");
        assertClassUnavailable("com.google.common.eventbus.EventBus");
        assertClassUnavailable("com.google.common.util.concurrent.Monitor");
    }

    private void assertClassUnavailable(final String className) {
        try {
            Class.forName(className, false, getClass().getClassLoader());
            fail("Optional framework class must not be present on the Core classpath: " + className);
        } catch (ClassNotFoundException expected) {
            // Expected: Core does not require the optional framework.
        }
    }
}
