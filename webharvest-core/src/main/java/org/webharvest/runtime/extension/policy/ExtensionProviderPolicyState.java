/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.policy;

/**
 * Separates discovery, enablement and authorization for one provider contribution.
 *
 * @param discovered provider metadata is known to the host
 * @param enabled host policy selects the provider for the effective registry
 * @param authorized required permissions are granted for the verified artifact digest
 * @param executable provider may be prepared on an execution backend
 */
public record ExtensionProviderPolicyState(
        boolean discovered,
        boolean enabled,
        boolean authorized,
        boolean executable) {
}