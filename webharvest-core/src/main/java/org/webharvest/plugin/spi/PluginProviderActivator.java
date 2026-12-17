package org.webharvest.plugin.spi;

import org.webharvest.plugin.spi.PluginProviderDescriptorValidator.ValidationIssue;
import org.webharvest.plugin.spi.PluginProviderDescriptorValidator.ValidationResult;
import org.webharvest.plugin.spi.PluginProviderDescriptorValidator;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Host-owned boundary for validating, authorizing and preparing a provider.
 *
 * <p>The activator performs descriptor-only checks before asking host policy
 * for authorization. Provider construction is delegated to an injected factory
 * and is not attempted until every preceding gate succeeds. This class does
 * not discover providers, resolve class names or load provider classes.</p>
 *
 * <p>This API is part of the preview/unstable Plugin SPI v1 integration.</p>
 */
public final class PluginProviderActivator {

    private final PluginSemanticVersionRange supportedDescriptorVersions;
    private final PluginSemanticVersionRange supportedSpiVersions;
    private final PluginSemanticVersion runningCoreVersion;
    private final HostPolicy hostPolicy;
    private final ProviderFactory providerFactory;

    /**
     * Creates an activator with explicit host compatibility and activation policy.
     *
     * <p>Collaborators are retained as supplied so that missing policy/factory
     * configuration is reported as a stable activation failure at activation
     * time rather than causing partial construction or provider side effects.</p>
     *
     * @param supportedDescriptorVersions host-supported descriptor-format range
     * @param supportedSpiVersions host-supported SPI range
     * @param runningCoreVersion current Core version
     * @param hostPolicy host authorization callback
     * @param providerFactory host-owned provider construction callback
     */
    public PluginProviderActivator(
            final PluginSemanticVersionRange supportedDescriptorVersions,
            final PluginSemanticVersionRange supportedSpiVersions,
            final PluginSemanticVersion runningCoreVersion,
            final HostPolicy hostPolicy,
            final ProviderFactory providerFactory) {
        this.supportedDescriptorVersions = supportedDescriptorVersions;
        this.supportedSpiVersions = supportedSpiVersions;
        this.runningCoreVersion = runningCoreVersion;
        this.hostPolicy = hostPolicy;
        this.providerFactory = providerFactory;
    }

    /**
     * Validates, authorizes, constructs and prepares one provider.
     *
     * @param descriptor data-only provider descriptor
     * @param hostContext narrow host context supplied to the provider
     * @return immutable activation handle owning the provider lifecycle
     * @throws ActivationException when any activation gate fails
     */
    public ActivationHandle activate(
            final PluginProviderDescriptor descriptor,
            final PluginHostContext hostContext) throws ActivationException {

        if (descriptor == null) {
            throw failure(FailureCode.NULL_DESCRIPTOR,
                    "Provider descriptor was not supplied.");
        }
        if (hostContext == null) {
            throw failure(FailureCode.NULL_HOST_CONTEXT,
                    "Provider host context was not supplied.");
        }

        final ValidationResult validation =
                PluginProviderDescriptorValidator.validate(List.of(descriptor));
        if (!validation.isValid()) {
            final String diagnostic = validation.issues().stream()
                    .map(PluginProviderActivator::formatValidationIssue)
                    .collect(Collectors.joining("; "));
            throw failure(FailureCode.INVALID_DESCRIPTOR,
                    "Provider descriptor failed structural validation: " + diagnostic);
        }

        final PluginDescriptorCompatibility.Result compatibility =
                PluginDescriptorCompatibility.evaluate(
                        descriptor,
                        supportedDescriptorVersions,
                        supportedSpiVersions,
                        runningCoreVersion);
        if (!compatibility.compatible()) {
            throw new ActivationException(
                    FailureCode.INCOMPATIBLE_DESCRIPTOR,
                    "Provider descriptor is incompatible (" + compatibility.failureCode()
                            + "): " + compatibility.diagnostic(),
                    null);
        }

        if (hostPolicy == null) {
            throw failure(FailureCode.HOST_POLICY_MISSING,
                    "Host authorization policy was not configured.");
        }

        final PolicyDecision decision;
        try {
            decision = hostPolicy.authorize(descriptor);
        } catch (Exception exception) {
            throw new ActivationException(
                    FailureCode.HOST_POLICY_FAILED,
                    "Host authorization policy failed: " + safeMessage(exception),
                    exception);
        }
        if (decision == null
                || decision.allowed() == null
                || isBlank(decision.code())
                || isBlank(decision.diagnostic())) {
            throw failure(FailureCode.HOST_POLICY_MALFORMED,
                    "Host authorization policy returned a missing or malformed decision.");
        }
        if (!decision.allowed()) {
            throw failure(FailureCode.HOST_POLICY_DENIED,
                    "Host policy denied provider activation (" + decision.code()
                            + "): " + decision.diagnostic());
        }

        if (providerFactory == null) {
            throw failure(FailureCode.PROVIDER_FACTORY_MISSING,
                    "Provider factory was not configured.");
        }

        final PluginProvider provider;
        try {
            provider = providerFactory.create(descriptor);
        } catch (Exception exception) {
            throw new ActivationException(
                    FailureCode.PROVIDER_CONSTRUCTION_FAILED,
                    "Provider factory failed: " + safeMessage(exception),
                    exception);
        }
        if (provider == null) {
            throw failure(FailureCode.NULL_PROVIDER,
                    "Provider factory returned no provider.");
        }

        final String actualProviderId;
        try {
            actualProviderId = provider.providerId();
        } catch (RuntimeException exception) {
            final ActivationException primary = new ActivationException(
                    FailureCode.PROVIDER_ID_CHECK_FAILED,
                    "Provider identity could not be read: " + safeMessage(exception),
                    exception);
            closeAfterFailure(provider, primary);
            throw primary;
        }
        if (!descriptor.providerId().equals(actualProviderId)) {
            final ActivationException primary = failure(
                    FailureCode.PROVIDER_ID_MISMATCH,
                    "Provider identity '" + actualProviderId
                            + "' does not match descriptor identity '"
                            + descriptor.providerId() + "'.");
            closeAfterFailure(provider, primary);
            throw primary;
        }

        try {
            provider.prepare(hostContext);
        } catch (Exception exception) {
            final ActivationException primary = new ActivationException(
                    FailureCode.PROVIDER_PREPARE_FAILED,
                    "Provider preparation failed: " + safeMessage(exception),
                    exception);
            closeAfterFailure(provider, primary);
            throw primary;
        }

        return new ActivationHandle(provider);
    }

    private static void closeAfterFailure(
            final PluginProvider provider,
            final ActivationException primary) {
        try {
            provider.close();
        } catch (Exception cleanupFailure) {
            if (cleanupFailure != primary) {
                primary.addSuppressed(cleanupFailure);
            }
        }
    }

    private static String formatValidationIssue(final ValidationIssue issue) {
        return issue.code() + "[" + issue.subject() + "]: " + issue.message();
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }

    private static String safeMessage(final Exception exception) {
        final String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }

    private static ActivationException failure(
            final FailureCode code,
            final String diagnostic) {
        return new ActivationException(code, diagnostic, null);
    }

    /** Stable machine-readable activation outcomes. */
    public enum FailureCode {
        /** No descriptor was supplied. */
        NULL_DESCRIPTOR,
        /** No host context was supplied. */
        NULL_HOST_CONTEXT,
        /** The descriptor failed structural validation. */
        INVALID_DESCRIPTOR,
        /** The descriptor is outside host-supported compatibility constraints. */
        INCOMPATIBLE_DESCRIPTOR,
        /** No host authorization callback was configured. */
        HOST_POLICY_MISSING,
        /** The host authorization callback returned no valid decision. */
        HOST_POLICY_MALFORMED,
        /** Host policy explicitly denied activation. */
        HOST_POLICY_DENIED,
        /** Host policy threw while deciding authorization. */
        HOST_POLICY_FAILED,
        /** No provider factory was configured. */
        PROVIDER_FACTORY_MISSING,
        /** Provider construction failed. */
        PROVIDER_CONSTRUCTION_FAILED,
        /** The provider factory returned null. */
        NULL_PROVIDER,
        /** Provider identity could not be read. */
        PROVIDER_ID_CHECK_FAILED,
        /** Provider identity did not match the descriptor. */
        PROVIDER_ID_MISMATCH,
        /** Provider preparation failed. */
        PROVIDER_PREPARE_FAILED
    }

    /**
     * Checked failure with a stable activation code and deterministic diagnostic.
     */
    public static final class ActivationException extends Exception {
        private static final long serialVersionUID = 1L;

        private final FailureCode code;

        private ActivationException(
                final FailureCode code,
                final String diagnostic,
                final Throwable cause) {
            super(diagnostic, cause);
            this.code = Objects.requireNonNull(code, "code");
        }

        /** @return stable machine-readable activation failure code */
        public FailureCode code() {
            return code;
        }
    }

    /** Host policy callback; it receives only the validated data descriptor. */
    @FunctionalInterface
    public interface HostPolicy {
        /**
         * Decides whether the host permits this provider to be constructed.
         *
         * @param descriptor structurally valid and compatible descriptor
         * @return explicit policy decision; null or malformed decisions fail closed
         * @throws Exception when the host policy cannot make a decision
         */
        PolicyDecision authorize(PluginProviderDescriptor descriptor) throws Exception;
    }

    /** Narrow host-owned provider construction callback. */
    @FunctionalInterface
    public interface ProviderFactory {
        /**
         * Constructs the provider only after validation, compatibility and policy pass.
         *
         * @param descriptor validated and authorized descriptor
         * @return constructed provider; null is rejected
         * @throws Exception when provider construction fails
         */
        PluginProvider create(PluginProviderDescriptor descriptor) throws Exception;
    }

    /**
     * Explicit host-policy result. Null fields and blank code/diagnostic are malformed.
     *
     * @param allowed whether activation is authorized
     * @param code stable host-policy decision code
     * @param diagnostic deterministic human-readable explanation
     */
    public record PolicyDecision(Boolean allowed, String code, String diagnostic) {

        /** @return an explicit allow decision */
        public static PolicyDecision allow() {
            return new PolicyDecision(Boolean.TRUE, "ALLOW", "Host policy authorized provider activation.");
        }

        /**
         * @param code stable denial code
         * @param diagnostic human-readable reason
         * @return an explicit deny decision
         */
        public static PolicyDecision deny(final String code, final String diagnostic) {
            return new PolicyDecision(Boolean.FALSE, code, diagnostic);
        }
    }

    /**
     * Immutable provider view with idempotent ownership of provider close.
     */
    public static final class ActivationHandle implements AutoCloseable {
        private final PluginProvider provider;
        private boolean closed;

        private ActivationHandle(final PluginProvider provider) {
            this.provider = Objects.requireNonNull(provider, "provider");
        }

        /** @return the successfully prepared provider */
        public PluginProvider provider() {
            return provider;
        }

        /**
         * Closes the provider at most once, including when cleanup throws.
         *
         * @throws org.webharvest.plugin.spi.PluginException if provider cleanup fails
         */
        @Override
        public synchronized void close() throws org.webharvest.plugin.spi.PluginException {
            if (closed) {
                return;
            }
            closed = true;
            provider.close();
        }
    }
}
