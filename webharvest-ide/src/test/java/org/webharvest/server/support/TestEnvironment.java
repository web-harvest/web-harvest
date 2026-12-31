package org.webharvest.server.support;

import org.webharvest.server.manager.ExecutionManager;

/**
 * Shared test environment bootstrap utilities.
 * Ensures common system properties are applied before core singletons are initialised.
 */
public final class TestEnvironment {

    private static final TestEnvironment INSTANCE = new TestEnvironment();

    private static final String ALLOW_IDE_TEST_HOST_CLASSPATH_PROPERTY =
            "webharvest.hostClasspath.allowIdeTestContributors";

    private TestEnvironment() {
        if (System.getProperty(ExecutionManager.INJECTOR_OVERRIDE_MODULE_PROPERTY) == null
                || System.getProperty(ExecutionManager.INJECTOR_OVERRIDE_MODULE_PROPERTY).isBlank()) {
            System.setProperty(ExecutionManager.INJECTOR_OVERRIDE_MODULE_PROPERTY, TestHttpModule.class.getName());
        }
        if (System.getProperty(ALLOW_IDE_TEST_HOST_CLASSPATH_PROPERTY) == null) {
            System.setProperty(ALLOW_IDE_TEST_HOST_CLASSPATH_PROPERTY, "true");
        }
    }

    /**
     * Ensure the shared test environment has been initialised.
     */
    public static void ensure() {
        // Accessing INSTANCE triggers static initialisation.
        INSTANCE.toString();
    }
}


