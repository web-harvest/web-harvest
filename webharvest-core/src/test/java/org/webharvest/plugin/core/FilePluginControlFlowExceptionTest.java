/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.plugin.core;

import org.testng.annotations.Test;
import org.webharvest.exception.ScraperExecutionExitException;

import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;

/**
 * Control-flow exception preservation tests for FilePlugin.
 */
public class FilePluginControlFlowExceptionTest {

    @Test
    public void wrappedExecutionExitIsRecoveredFromNestedFailure() {
        ScraperExecutionExitException exit = new ScraperExecutionExitException("requested exit");
        RuntimeException failure = new RuntimeException(
            "file body wrapper", new IllegalStateException("templater wrapper", exit));

        assertSame(FilePlugin.findExecutionExitException(failure), exit);
        assertNull(FilePlugin.findExecutionExitException(
            new IllegalStateException("ordinary file failure")));
        FilePlugin.rethrowExecutionExitIfPresent(new IllegalStateException("ordinary failure"));
        try {
            FilePlugin.rethrowExecutionExitIfPresent(failure);
            org.testng.Assert.fail("Expected execution exit to propagate");
        } catch (ScraperExecutionExitException actual) {
            assertSame(actual, exit);
        }
    }
}
