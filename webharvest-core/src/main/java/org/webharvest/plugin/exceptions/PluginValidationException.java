/*  Copyright (c) 2006-2025 the original author or authors.
    All rights reserved.

    Redistribution and use of this software in source and binary forms,
    with or without modification, are permitted provided that the following
    conditions are met:

    * Redistributions of source code must retain the above
      copyright notice, this list of conditions and the
      following disclaimer.

    * Redistributions in binary form must reproduce the above
      copyright notice, this list of conditions and the
      following disclaimer in the documentation and/or other
      materials provided with the distribution.

    * The name of Web-Harvest may not be used to endorse or promote
      products derived from this software without specific prior
      written permission.

    THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
    AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
    IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
    ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
    LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
    CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
    SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
    INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
    CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
    ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
    POSSIBILITY OF SUCH DAMAGE.

    You can contact Vladimir Nikic by sending e-mail to
    nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
    subject line.
*/
package org.webharvest.plugin.exceptions;

import java.util.List;

/**
 * Checked exception indicating that plugin configuration validation failed.
 *
 * <p>Structured validation details are optional. Constructors that do not
 * receive a validation-error list leave {@link #getValidationErrors()} null.</p>
 *
 * @author Robert Bala
 * @since 2.1.0
 */
public class PluginValidationException extends PluginException {

    private static final long serialVersionUID = 1L;
    
    private final List<ValidationError> validationErrors;

    /**
     * Creates a validation failure with a message and no structured error list.
     *
     * @param message human-readable validation failure message; may be {@code null}
     */
    public PluginValidationException(String message) {
        super(message);
        this.validationErrors = null;
    }

    /**
     * Creates a validation failure with a message and underlying cause.
     *
     * @param message human-readable validation failure message; may be {@code null}
     * @param cause underlying validation failure; may be {@code null}
     */
    public PluginValidationException(String message, Throwable cause) {
        super(message, cause);
        this.validationErrors = null;
    }

    /**
     * Creates a validation failure whose message includes the supplied error count.
     *
     * <p>The supplied list is retained by reference rather than copied.</p>
     *
     * @param validationErrors structured validation errors
     * @throws NullPointerException if {@code validationErrors} is {@code null}
     */
    public PluginValidationException(List<ValidationError> validationErrors) {
        super("Plugin configuration validation failed: " + validationErrors.size() + " errors");
        this.validationErrors = validationErrors;
    }

    /**
     * Creates a validation failure with a message and optional structured errors.
     *
     * <p>The supplied list is retained by reference rather than copied.</p>
     *
     * @param message human-readable validation failure message; may be {@code null}
     * @param validationErrors structured validation errors, or {@code null} when unavailable
     */
    public PluginValidationException(String message, List<ValidationError> validationErrors) {
        super(message);
        this.validationErrors = validationErrors;
    }

    /**
     * Returns the structured validation errors supplied to the constructor.
     *
     * <p>The original list reference is returned; it is not copied or wrapped.</p>
     *
     * @return supplied validation-error list, or {@code null} when no list was supplied
     */
    public List<ValidationError> getValidationErrors() {
        return validationErrors;
    }

    /**
     * Reports whether this exception contains at least one structured validation error.
     *
     * @return {@code true} when the supplied list is non-null and non-empty
     */
    public boolean hasValidationErrors() {
        return validationErrors != null && !validationErrors.isEmpty();
    }

    /**
     * Describes one field-level plugin configuration validation error.
     */
    public static class ValidationError {
        private final String field;
        private final String message;
        private final Object value;

        /**
         * Creates a field-level validation error.
         *
         * @param field configuration field name; may be {@code null}
         * @param message explanation of the validation failure; may be {@code null}
         * @param value value associated with the failure; may be {@code null}
         */
        public ValidationError(String field, String message, Object value) {
            this.field = field;
            this.message = message;
            this.value = value;
        }

        /**
         * Returns the configuration field associated with this error.
         *
         * @return field name supplied to the constructor, possibly {@code null}
         */
        public String getField() {
            return field;
        }

        /**
         * Returns the validation message.
         *
         * @return message supplied to the constructor, possibly {@code null}
         */
        public String getMessage() {
            return message;
        }

        /**
         * Returns the value associated with this validation error.
         *
         * @return value supplied to the constructor, possibly {@code null}
         */
        public Object getValue() {
            return value;
        }

        /**
         * Returns a formatted representation of this field-level validation error.
         *
         * @return formatted field, message and value description
         */
        @Override
        public String toString() {
            return String.format("Field '%s': %s (value: %s)", field, message, value);
        }
    }
}


