/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

/**
 * Indicates that a host secret reference could not be resolved for SMTP authentication.
 * Messages must not include secret material.
 */
public final class SmtpCredentialResolutionException extends Exception {

    /**
     * @param message safe failure description without secret material
     */
    public SmtpCredentialResolutionException(String message) {
        super(message);
    }

    /**
     * @param message safe failure description without secret material
     * @param cause underlying resolution failure; must not embed secret material
     */
    public SmtpCredentialResolutionException(String message, Throwable cause) {
        super(message, cause);
    }
}