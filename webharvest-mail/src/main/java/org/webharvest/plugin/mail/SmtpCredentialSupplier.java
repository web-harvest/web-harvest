/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import org.webharvest.runtime.DynamicScopeContext;

/**
 * Optional host integration surface for resolving SMTP credentials from an opaque
 * secret reference. Production hosts are expected to bridge the #424 secret-provider
 * contract to this interface; the mail plugin does not resolve plaintext passwords
 * from XML attributes.
 */
public interface SmtpCredentialSupplier {

    /**
     * Resolves username/password material for the given secret reference.
     *
     * @param context execution context requesting the credential
     * @param secretReference opaque reference configured on the mail element
     * @return resolved credentials that the caller must close
     * @throws SmtpCredentialResolutionException when resolution is denied or fails
     */
    SmtpCredentials resolveSmtpCredentials(DynamicScopeContext context, String secretReference)
            throws SmtpCredentialResolutionException;
}