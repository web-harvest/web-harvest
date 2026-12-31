package org.webharvest.runtime.registry;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

public class QualifiedDispatchRejectedExceptionTest {

    @Test
    public void isQualifiedDispatchRejection_detectsDirectAndCause() {
        QualifiedDispatchRejectedException rejection =
                new QualifiedDispatchRejectedException("namespace mismatch");
        assertTrue(QualifiedDispatchRejectedException.isQualifiedDispatchRejection(rejection));
        assertTrue(QualifiedDispatchRejectedException.isQualifiedDispatchRejection(
                new IllegalStateException("wrapped", rejection)));
    }

    @Test
    public void isQualifiedDispatchRejection_returnsFalseForUnrelatedFailures() {
        assertFalse(QualifiedDispatchRejectedException.isQualifiedDispatchRejection(null));
        assertFalse(QualifiedDispatchRejectedException.isQualifiedDispatchRejection(
                new IllegalArgumentException("other")));
    }
}