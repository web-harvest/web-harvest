package org.webharvest.server.validation;

import java.util.List;

/**
 * Holds the outcome and collected errors of a configuration validation operation.
 */
public class ValidationResult {
    private final boolean valid;
    private final List<ValidationError> errors;
    
    /**
     * Creates a validation result using the supplied error list.
     *
     * <p>The list reference is retained; subsequent changes to that list are visible through
     * {@link #getErrors()}.</p>
     *
     * @param valid {@code true} when validation succeeded
     * @param errors list of validation errors to retain; may be {@code null}
     */
    public ValidationResult(boolean valid, List<ValidationError> errors) {
        this.valid = valid;
        this.errors = errors;
    }
    
    /**
     * Indicates whether the configuration passed validation.
     *
     * @return {@code true} when the result represents successful validation
     */
    public boolean isValid() {
        return valid;
    }
    
    /**
     * Returns the error list retained by this result.
     *
     * <p>The returned reference is the same list supplied to the constructor; it is not copied
     * or wrapped as an unmodifiable list.</p>
     *
     * @return retained validation error list, or {@code null} if the constructor received null
     */
    public List<ValidationError> getErrors() {
        return errors;
    }
}











