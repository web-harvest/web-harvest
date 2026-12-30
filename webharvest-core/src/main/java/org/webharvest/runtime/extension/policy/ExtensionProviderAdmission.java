/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

import java.util.Objects;
import java.util.Optional;

/**
 * Admission outcome for one provider against host policy.
 *
 * @param executable whether the provider may be prepared
 * @param diagnostic denial diagnostic when not executable
 */
public record ExtensionProviderAdmission(boolean executable, ExtensionPolicyDiagnostic diagnostic) {

    /** Validates admission invariants. */
    public ExtensionProviderAdmission {
        if (!executable && diagnostic == null) {
            throw new IllegalArgumentException("denied admission requires a diagnostic");
        }
        if (executable && diagnostic != null) {
            throw new IllegalArgumentException("executable admission must not carry a diagnostic");
        }
    }

    /**
     * Returns the denial diagnostic when present.
     *
     * @return optional diagnostic
     */
    public Optional<ExtensionPolicyDiagnostic> denial() {
        return Optional.ofNullable(diagnostic);
    }

    /**
     * Creates an executable admission.
     *
     * @return admission allowing preparation
     */
    public static ExtensionProviderAdmission permit() {
        return new ExtensionProviderAdmission(true, null);
    }

    /**
     * Creates a denied admission.
     *
     * @param diagnostic actionable denial diagnostic
     * @return admission blocking preparation
     */
    public static ExtensionProviderAdmission deny(ExtensionPolicyDiagnostic diagnostic) {
        return new ExtensionProviderAdmission(false, Objects.requireNonNull(diagnostic, "diagnostic"));
    }
}