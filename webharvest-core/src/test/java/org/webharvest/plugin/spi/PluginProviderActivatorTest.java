package org.webharvest.plugin.spi;

import org.testng.annotations.Test;
import org.webharvest.plugin.spi.PluginProviderActivator.ActivationException;
import org.webharvest.plugin.spi.PluginProviderActivator.ActivationHandle;
import org.webharvest.plugin.spi.PluginProviderActivator.FailureCode;
import org.webharvest.plugin.spi.PluginProviderActivator.PolicyDecision;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class PluginProviderActivatorTest {

    private static final PluginSemanticVersionRange DESCRIPTOR_RANGE =
            new PluginSemanticVersionRange("1.0.0", "2.0.0");
    private static final PluginSemanticVersionRange SPI_RANGE =
            new PluginSemanticVersionRange("1.0.0", "2.0.0");
    private static final PluginSemanticVersion CORE_VERSION =
            PluginSemanticVersion.parse("2.3.1");

    @Test
    public void activatesInRequiredOrderAndReturnsPreparedProviderHandle() throws Exception {
        List<String> events = new ArrayList<>();
        TestProvider provider = new TestProvider("provider.one", events);
        PluginProviderActivator activator = activator(
                descriptor(), descriptor -> {
                    events.add("policy");
                    return PolicyDecision.allow();
                }, supplied -> {
                    events.add("factory");
                    return provider;
                });

        ActivationHandle handle = activator.activate(descriptor(), hostContext());

        assertEquals(events, List.of("policy", "factory", "providerId", "prepare"));
        assertSame(handle.provider(), provider);
        assertEquals(provider.prepareCount, 1);
        assertEquals(provider.closeCount, 0);
    }

    @Test
    public void structuralValidationFailureStopsBeforePolicyAndFactory() throws Exception {
        AtomicInteger policyCalls = new AtomicInteger();
        AtomicInteger factoryCalls = new AtomicInteger();
        PluginProviderDescriptor invalid = descriptor(List.of(
                component("duplicate", "first"),
                component("duplicate", "second")));
        PluginProviderActivator activator = activator(
                invalid,
                ignored -> {
                    policyCalls.incrementAndGet();
                    return PolicyDecision.allow();
                },
                ignored -> {
                    factoryCalls.incrementAndGet();
                    return new TestProvider("provider.one", new ArrayList<>());
                });

        ActivationException failure = activateFailure(activator, invalid, hostContext());

        assertEquals(failure.code(), FailureCode.INVALID_DESCRIPTOR);
        assertTrue(failure.getMessage().contains("DUPLICATE_PLUGIN_ID"));
        assertEquals(policyCalls.get(), 0);
        assertEquals(factoryCalls.get(), 0);
    }

    @Test
    public void everyCompatibilityFailureStopsBeforePolicyAndFactory() throws Exception {
        assertCompatibilityFailure(descriptor("2.0.0", "1.0.0", "2.0.0", "3.0.0"),
                FailureCode.INCOMPATIBLE_DESCRIPTOR);
        assertCompatibilityFailure(descriptor("1.0.0", "2.0.0", "2.0.0", "3.0.0"),
                FailureCode.INCOMPATIBLE_DESCRIPTOR);
        assertCompatibilityFailure(descriptor("1.0.0", "1.0.0", "3.0.0", "4.0.0"),
                FailureCode.INCOMPATIBLE_DESCRIPTOR);
        assertCompatibilityFailure(descriptor("not-semver", "1.0.0", "2.0.0", "3.0.0"),
                FailureCode.INCOMPATIBLE_DESCRIPTOR);
        assertCompatibilityFailure(descriptor("1.0.0", "not-semver", "2.0.0", "3.0.0"),
                FailureCode.INCOMPATIBLE_DESCRIPTOR);
        assertCompatibilityFailure(descriptor("1.0.0", "1.0.0", "not-semver", "4.0.0"),
                FailureCode.INCOMPATIBLE_DESCRIPTOR);
    }

    @Test
    public void policyDenialNullDecisionMalformedDecisionAndExceptionFailClosed() throws Exception {
        assertPolicyFailure(
                ignored -> PolicyDecision.deny("HOST_DENIED", "Provider is not approved."),
                FailureCode.HOST_POLICY_DENIED);
        assertPolicyFailure(ignored -> null, FailureCode.HOST_POLICY_MALFORMED);
        assertPolicyFailure(
                ignored -> new PolicyDecision(null, "ALLOW", "Malformed decision."),
                FailureCode.HOST_POLICY_MALFORMED);
        assertPolicyFailure(
                ignored -> new PolicyDecision(Boolean.TRUE, " ", "Malformed decision."),
                FailureCode.HOST_POLICY_MALFORMED);

        PluginProviderActivator throwingPolicy = activator(
                descriptor(),
                ignored -> {
                    throw new IllegalStateException("policy unavailable");
                },
                ignored -> {
                    fail("factory must not run after policy failure");
                    return null;
                });
        ActivationException failure = activateFailure(
                throwingPolicy, descriptor(), hostContext());
        assertEquals(failure.code(), FailureCode.HOST_POLICY_FAILED);
        assertTrue(failure.getMessage().contains("policy unavailable"));
        assertNotNull(failure.getCause());
    }

    @Test
    public void missingPolicyOrFactoryFailsClosed() throws Exception {
        PluginProviderActivator missingPolicy = new PluginProviderActivator(
                DESCRIPTOR_RANGE, SPI_RANGE, CORE_VERSION, null,
                ignored -> {
                    fail("factory must not run without host policy");
                    return null;
                });
        assertEquals(activateFailure(missingPolicy, descriptor(), hostContext()).code(),
                FailureCode.HOST_POLICY_MISSING);

        PluginProviderActivator missingFactory = new PluginProviderActivator(
                DESCRIPTOR_RANGE, SPI_RANGE, CORE_VERSION,
                ignored -> PolicyDecision.allow(), null);
        assertEquals(activateFailure(missingFactory, descriptor(), hostContext()).code(),
                FailureCode.PROVIDER_FACTORY_MISSING);
    }

    @Test
    public void factoryFailureAndNullFactoryResultDoNotActivateProvider() throws Exception {
        PluginProviderActivator throwingFactory = activator(
                descriptor(),
                ignored -> PolicyDecision.allow(),
                ignored -> {
                    throw new IllegalStateException("construction failed");
                });
        ActivationException constructionFailure = activateFailure(
                throwingFactory, descriptor(), hostContext());
        assertEquals(constructionFailure.code(), FailureCode.PROVIDER_CONSTRUCTION_FAILED);
        assertTrue(constructionFailure.getMessage().contains("construction failed"));
        assertNotNull(constructionFailure.getCause());

        PluginProviderActivator nullFactoryResult = activator(
                descriptor(), ignored -> PolicyDecision.allow(), ignored -> null);
        assertEquals(activateFailure(nullFactoryResult, descriptor(), hostContext()).code(),
                FailureCode.NULL_PROVIDER);
    }

    @Test
    public void providerIdentityMismatchClosesProviderExactlyOnce() throws Exception {
        TestProvider provider = new TestProvider("provider.other", new ArrayList<>());
        PluginProviderActivator activator = activator(
                descriptor(),
                ignored -> PolicyDecision.allow(),
                ignored -> provider);

        ActivationException failure = activateFailure(
                activator, descriptor(), hostContext());

        assertEquals(failure.code(), FailureCode.PROVIDER_ID_MISMATCH);
        assertEquals(provider.closeCount, 1);
        assertEquals(provider.prepareCount, 0);
    }

    @Test
    public void prepareFailureClosesProviderAndSuppressesCleanupFailure() throws Exception {
        List<String> events = new ArrayList<>();
        TestProvider provider = new TestProvider("provider.one", events);
        PluginException prepareFailure = new PluginException("PREPARE_FAILED", "prepare failed");
        PluginException closeFailure = new PluginException("CLOSE_FAILED", "close failed");
        provider.prepareFailure = prepareFailure;
        provider.closeFailure = closeFailure;
        PluginProviderActivator activator = activator(
                descriptor(),
                ignored -> PolicyDecision.allow(),
                ignored -> provider);

        ActivationException failure = activateFailure(
                activator, descriptor(), hostContext());

        assertEquals(failure.code(), FailureCode.PROVIDER_PREPARE_FAILED);
        assertSame(failure.getCause(), prepareFailure);
        assertEquals(failure.getSuppressed().length, 1);
        assertSame(failure.getSuppressed()[0], closeFailure);
        assertEquals(provider.prepareCount, 1);
        assertEquals(provider.closeCount, 1);
    }

    @Test
    public void successfulHandleCloseIsIdempotent() throws Exception {
        TestProvider provider = new TestProvider("provider.one", new ArrayList<>());
        ActivationHandle handle = activator(
                descriptor(),
                ignored -> PolicyDecision.allow(),
                ignored -> provider).activate(descriptor(), hostContext());

        handle.close();
        handle.close();
        handle.close();

        assertEquals(provider.closeCount, 1);
    }

    @Test
    public void handleDoesNotRetryCloseAfterCleanupFailure() throws Exception {
        TestProvider provider = new TestProvider("provider.one", new ArrayList<>());
        provider.closeFailure = new PluginException("CLOSE_FAILED", "close failed");
        ActivationHandle handle = activator(
                descriptor(),
                ignored -> PolicyDecision.allow(),
                ignored -> provider).activate(descriptor(), hostContext());

        try {
            handle.close();
            fail("expected provider close failure");
        } catch (PluginException expected) {
            assertEquals(expected.code(), "CLOSE_FAILED");
        }
        handle.close();

        assertEquals(provider.closeCount, 1);
    }

    @Test
    public void nullDescriptorAndNullHostContextFailBeforeProviderConstruction() throws Exception {
        AtomicInteger factoryCalls = new AtomicInteger();
        PluginProviderActivator activator = activator(
                descriptor(),
                ignored -> PolicyDecision.allow(),
                ignored -> {
                    factoryCalls.incrementAndGet();
                    return new TestProvider("provider.one", new ArrayList<>());
                });

        assertEquals(activateFailure(activator, null, hostContext()).code(),
                FailureCode.NULL_DESCRIPTOR);
        assertEquals(activateFailure(activator, descriptor(), null).code(),
                FailureCode.NULL_HOST_CONTEXT);
        assertEquals(factoryCalls.get(), 0);
    }

    @Test
    public void structuralDiagnosticsAreStableAndActionable() throws Exception {
        PluginProviderDescriptor invalid = descriptor(List.of(
                component("duplicate", "first"),
                component("duplicate", "second")));
        PluginProviderActivator activator = activator(
                invalid,
                ignored -> PolicyDecision.allow(),
                ignored -> null);

        ActivationException first = activateFailure(activator, invalid, hostContext());
        ActivationException second = activateFailure(activator, invalid, hostContext());

        assertEquals(first.code(), FailureCode.INVALID_DESCRIPTOR);
        assertEquals(first.getMessage(), second.getMessage());
        assertFalse(first.getMessage().isBlank());
        assertNull(first.getCause());
    }

    private static void assertCompatibilityFailure(
            PluginProviderDescriptor descriptor,
            FailureCode expectedCode) throws Exception {
        AtomicInteger policyCalls = new AtomicInteger();
        AtomicInteger factoryCalls = new AtomicInteger();
        PluginProviderActivator activator = activator(
                descriptor,
                ignored -> {
                    policyCalls.incrementAndGet();
                    return PolicyDecision.allow();
                },
                ignored -> {
                    factoryCalls.incrementAndGet();
                    return new TestProvider("provider.one", new ArrayList<>());
                });

        ActivationException failure = activateFailure(activator, descriptor, hostContext());

        assertEquals(failure.code(), expectedCode);
        assertTrue(failure.getMessage().contains("incompatible"));
        assertEquals(policyCalls.get(), 0);
        assertEquals(factoryCalls.get(), 0);
    }

    private static void assertPolicyFailure(
            PluginProviderActivator.HostPolicy policy,
            FailureCode expectedCode) throws Exception {
        AtomicInteger factoryCalls = new AtomicInteger();
        PluginProviderActivator activator = activator(
                descriptor(),
                policy,
                ignored -> {
                    factoryCalls.incrementAndGet();
                    return new TestProvider("provider.one", new ArrayList<>());
                });

        ActivationException failure = activateFailure(
                activator, descriptor(), hostContext());

        assertEquals(failure.code(), expectedCode);
        assertEquals(factoryCalls.get(), 0);
    }

    private static PluginProviderActivator activator(
            PluginProviderDescriptor descriptor,
            PluginProviderActivator.HostPolicy policy,
            PluginProviderActivator.ProviderFactory factory) {
        return new PluginProviderActivator(
                DESCRIPTOR_RANGE, SPI_RANGE, CORE_VERSION, policy, factory);
    }

    private static ActivationException activateFailure(
            PluginProviderActivator activator,
            PluginProviderDescriptor descriptor,
            PluginHostContext context) throws Exception {
        try {
            activator.activate(descriptor, context);
            fail("expected activation failure");
            throw new AssertionError("unreachable");
        } catch (ActivationException expected) {
            return expected;
        }
    }

    private static PluginHostContext hostContext() {
        return new PluginHostContext(ignored -> { }, CancellationToken.NONE);
    }

    private static PluginProviderDescriptor descriptor() {
        return descriptor(List.of(component("component.one", "entry")));
    }

    private static PluginProviderDescriptor descriptor(
            String descriptorVersion,
            String spiVersion,
            String coreMinimum,
            String coreMaximum) {
        return new PluginProviderDescriptor(
                "provider.one",
                "1.0.0",
                descriptorVersion,
                spiVersion,
                new PluginProviderDescriptor.VersionRange(coreMinimum, coreMaximum),
                "provider.one",
                "sha256:provider-one",
                List.of(component("component.one", "entry")));
    }

    private static PluginProviderDescriptor descriptor(
            List<PluginProviderDescriptor.Component> components) {
        return new PluginProviderDescriptor(
                "provider.one",
                "1.0.0",
                "1.0.0",
                "1.0.0",
                new PluginProviderDescriptor.VersionRange("2.0.0", "3.0.0"),
                "provider.one",
                "sha256:provider-one",
                components);
    }

    private static PluginProviderDescriptor.Component component(
            String pluginId,
            String localName) {
        return new PluginProviderDescriptor.Component(
                pluginId,
                "factory." + pluginId,
                new PluginProviderDescriptor.XmlName("urn:activation-test", localName),
                List.of(),
                List.of("capability." + pluginId),
                List.of(),
                Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }

    private static final class TestProvider implements PluginProvider {
        private final String id;
        private final List<String> events;
        private int prepareCount;
        private int closeCount;
        private PluginException prepareFailure;
        private PluginException closeFailure;

        private TestProvider(String id, List<String> events) {
            this.id = id;
            this.events = events;
        }

        @Override
        public String providerId() {
            events.add("providerId");
            return id;
        }

        @Override
        public void prepare(PluginHostContext context) throws PluginException {
            events.add("prepare");
            prepareCount++;
            if (prepareFailure != null) {
                throw prepareFailure;
            }
        }

        @Override
        public PluginInstance create(String componentId, PluginHostContext context) {
            return null;
        }

        @Override
        public void close() throws PluginException {
            events.add("close");
            closeCount++;
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }
}
