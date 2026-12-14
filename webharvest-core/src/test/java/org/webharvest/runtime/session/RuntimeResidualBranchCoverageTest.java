package org.webharvest.runtime.session;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.service.SessionOptions;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

/**
 * Behavioral residual coverage for runtime value contracts and lifecycle edges.
 *
 * <p>These tests exercise input validation, option boundaries, child-admission
 * draining, execution-capture confinement and the SessionRegistry compatibility
 * default. They assert observable contracts rather than implementation details.</p>
 */
public class RuntimeResidualBranchCoverageTest {

    @Test
    public void immutableInputsCopyValidateAndCompareScalarSnapshots() {
        assertTrue(ImmutableExecutionInputs.of(null).isEmpty());
        assertTrue(ImmutableExecutionInputs.of(Collections.emptyMap()).isEmpty());
        assertTrue(ImmutableExecutionInputs.builder().build().isEmpty());

        Map<String, Object> source = new LinkedHashMap<>();
        source.put("null", null);
        source.put("string", "value");
        source.put("boolean", Boolean.TRUE);
        source.put("character", Character.valueOf('x'));
        source.put("byte", Byte.valueOf((byte) 1));
        source.put("short", Short.valueOf((short) 2));
        source.put("integer", Integer.valueOf(3));
        source.put("long", Long.valueOf(4L));
        source.put("float", Float.valueOf(5.0f));
        source.put("double", Double.valueOf(6.0d));
        source.put("bigInteger", BigInteger.valueOf(7L));
        source.put("bigDecimal", BigDecimal.valueOf(8L));

        ImmutableExecutionInputs snapshot = ImmutableExecutionInputs.of(source);
        source.put("later", "not copied");
        assertEquals(snapshot.asMap().size(), 12);
        assertFalse(snapshot.isEmpty());
        assertFalse(snapshot.asMap().containsKey("later"));
        expectThrows(UnsupportedOperationException.class,
                () -> snapshot.asMap().put("mutation", "rejected"));

        ImmutableExecutionInputs sameValues = ImmutableExecutionInputs.builder()
                .put("null", null)
                .put("string", "value")
                .put("boolean", Boolean.TRUE)
                .put("character", Character.valueOf('x'))
                .put("byte", Byte.valueOf((byte) 1))
                .put("short", Short.valueOf((short) 2))
                .put("integer", Integer.valueOf(3))
                .put("long", Long.valueOf(4L))
                .put("float", Float.valueOf(5.0f))
                .put("double", Double.valueOf(6.0d))
                .put("bigInteger", BigInteger.valueOf(7L))
                .put("bigDecimal", BigDecimal.valueOf(8L))
                .build();
        assertTrue(snapshot.equals(snapshot));
        assertTrue(snapshot.equals(sameValues));
        assertFalse(snapshot.equals("not an input snapshot"));
        assertFalse(snapshot.equals(ImmutableExecutionInputs.builder().put("different", 1).build()));

        expectThrows(IllegalArgumentException.class,
                () -> ImmutableExecutionInputs.builder().put(null, "value"));
        expectThrows(IllegalArgumentException.class,
                () -> ImmutableExecutionInputs.builder().put("  ", "value"));
        expectThrows(IllegalArgumentException.class,
                () -> ImmutableExecutionInputs.builder().put("collection", Collections.singletonList("x")));
    }

    @Test
    public void sessionOptionsBuilderEnforcesOptionalBoundariesAndCopiesVariables() {
        SessionOptions defaults = SessionOptions.DEFAULT;
        assertFalse(defaults.hasTimeout());
        assertFalse(defaults.hasMaxElements());
        assertFalse(defaults.hasSessionId());

        SessionOptions.Builder builder = SessionOptions.builder();
        builder.timeout(null);
        builder.maxElements(0);
        builder.initialVariables(null);
        builder.sessionId(null);
        SessionOptions unlimited = builder.build();
        assertFalse(unlimited.hasTimeout());
        assertFalse(unlimited.hasMaxElements());
        assertFalse(unlimited.hasSessionId());

        expectThrows(IllegalArgumentException.class,
                () -> SessionOptions.builder().timeout(Duration.ZERO));
        expectThrows(IllegalArgumentException.class,
                () -> SessionOptions.builder().timeout(Duration.ofSeconds(-1)));
        expectThrows(IllegalArgumentException.class,
                () -> SessionOptions.builder().maxElements(-1));
        expectThrows(IllegalArgumentException.class,
                () -> SessionOptions.builder().sessionId("  "));

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("region", "north");
        SessionOptions configured = SessionOptions.builder()
                .timeout(Duration.ofSeconds(5))
                .trackTokens(false)
                .maxElements(10)
                .initialVariables(variables)
                .sessionId("session-1")
                .build();
        variables.put("later", "not copied");

        assertTrue(configured.hasTimeout());
        assertEquals(configured.getTimeout(), Duration.ofSeconds(5));
        assertFalse(configured.isTrackTokens());
        assertTrue(configured.hasMaxElements());
        assertEquals(configured.getMaxElements(), 10L);
        assertTrue(configured.hasSessionId());
        assertEquals(configured.getSessionId(), "session-1");
        assertEquals(configured.getInitialVariables().size(), 1);
        expectThrows(UnsupportedOperationException.class,
                () -> configured.getInitialVariables().put("mutation", "rejected"));
    }

    @Test
    public void childAdmissionRejectsStaleWorkAndDrainsOnlyAfterLastLease() throws Exception {
        ExecutionOwner owner = owner("session-admission", 1);
        ExecutionOwner stale = owner("session-admission", 2);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);

        assertTrue(admission.isAdmissionOpen());
        expectThrows(NullPointerException.class, () -> admission.tryAdmit(null));
        expectThrows(ChildExecutionAdmissionException.class, () -> admission.tryAdmit(stale));
        assertFalse(admission.awaitQuiescence(Duration.ZERO));

        ChildExecutionLease first = admission.tryAdmit(owner);
        ChildExecutionLease second = admission.tryAdmit(owner);
        assertEquals(admission.getActiveLeaseCount(), 2);
        admission.closeAdmission();
        assertFalse(admission.isAdmissionOpen());
        admission.closeAdmission();
        assertFalse(admission.awaitQuiescence(Duration.ZERO));

        first.close();
        first.close();
        assertEquals(admission.getActiveLeaseCount(), 1);
        assertFalse(admission.awaitQuiescence(Duration.ZERO));
        second.close();
        assertEquals(admission.getActiveLeaseCount(), 0);
        assertTrue(admission.awaitQuiescence(Duration.ZERO));
        expectThrows(ChildExecutionAdmissionException.class, () -> admission.tryAdmit(owner));
        expectThrows(NullPointerException.class, () -> admission.awaitQuiescence(null));
        expectThrows(IllegalArgumentException.class,
                () -> admission.awaitQuiescence(Duration.ofNanos(-1)));

        ChildExecutionAdmission empty = new ChildExecutionAdmission(owner);
        empty.closeAdmission();
        assertTrue(empty.awaitQuiescence(Duration.ZERO));
        empty.closeAdmission();
    }

    @Test
    public void activeExecutionCaptureIsNestedThreadConfinedAndOwnerBound() throws Exception {
        ExecutionOwner owner = owner("capture", 1);
        ExecutionOwner other = owner("capture", 2);
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(owner);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);

        assertNull(ActiveExecutionCapture.current());
        expectThrows(NullPointerException.class,
                () -> ActiveExecutionCapture.install(null, deadline, null, admission, null, null, null));
        expectThrows(IllegalArgumentException.class,
                () -> ActiveExecutionCapture.install(owner, ExecutionDeadline.unbounded(other),
                        null, admission, null, null, null));
        expectThrows(IllegalArgumentException.class,
                () -> ActiveExecutionCapture.install(owner, deadline, null,
                        new ChildExecutionAdmission(other), null, null, null));
        expectThrows(IllegalArgumentException.class,
                () -> ActiveExecutionCapture.install(owner, deadline, foreignResourceAccess(other),
                        admission, null, null, null));

        ActiveExecutionCapture outer = ActiveExecutionCapture.install(
                owner, deadline, null, admission, null, null, null);
        assertSame(ActiveExecutionCapture.current(), outer);
        ActiveExecutionCapture inner = ActiveExecutionCapture.install(
                owner, deadline, null, admission, null, null, null);
        expectThrows(IllegalStateException.class, outer::close);
        inner.close();
        assertSame(ActiveExecutionCapture.current(), outer);

        AtomicReference<Throwable> offThreadFailure = new AtomicReference<>();
        Thread otherThread = new Thread(() -> {
            try {
                outer.close();
            } catch (Throwable failure) {
                offThreadFailure.set(failure);
            }
        });
        otherThread.start();
        otherThread.join();
        assertTrue(offThreadFailure.get() instanceof IllegalStateException);

        outer.close();
        outer.close();
        assertNull(ActiveExecutionCapture.current());
    }

    @Test
    public void executionContextTokenCapturesOnlyAnActiveOwnerAndInstallsChildWork() {
        ExecutionOwner owner = owner("token", 1);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        expectThrows(ChildExecutionAdmissionException.class, ExecutionContextToken::capture);
        expectThrows(IllegalArgumentException.class,
                () -> ExecutionContextToken.of(owner, ExecutionDeadline.unbounded(owner("token", 2)),
                        null, admission, null));
        expectThrows(IllegalArgumentException.class,
                () -> ExecutionContextToken.of(owner, ExecutionDeadline.unbounded(owner),
                        null, new ChildExecutionAdmission(owner("token", 2)), null));

        ExecutionContextToken expired = ExecutionContextToken.of(
                owner, ExecutionDeadline.after(owner, Duration.ZERO), null, admission, null);
        expectThrows(ChildExecutionAdmissionException.class, expired::install);

        ImmutableExecutionInputs inputs = ImmutableExecutionInputs.builder()
                .put("tenant", "north")
                .put("attempt", 2)
                .build();
        try (ActiveExecutionCapture capture = ActiveExecutionCapture.install(
                owner, ExecutionDeadline.unbounded(owner), null, admission, null, null, null)) {
            ExecutionContextToken captured = ExecutionContextToken.capture(inputs);
            assertEquals(captured.getOwner(), owner);
            assertSame(captured.getInputs(), inputs);
        }

        ExecutionContextToken token = ExecutionContextToken.of(
                owner, ExecutionDeadline.unbounded(owner), null, admission, inputs);
        token.run(scope -> assertNotNull(scope));
        assertEquals(token.call(scope -> "child-result"), "child-result");

        AtomicReference<Boolean> ran = new AtomicReference<>(Boolean.FALSE);
        token.wrap((Runnable) () -> ran.set(Boolean.TRUE)).run();
        assertTrue(ran.get());
    }

    @Test
    public void executionContextTokenInstallsEveryOptionalHostBindingCombination() {
        ExecutionOwner owner = owner("token-bindings", 1);
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(owner);
        ChildExecutionAdmission admission = new ChildExecutionAdmission(owner);
        Config config = (Config) Proxy.newProxyInstance(
                Config.class.getClassLoader(), new Class<?>[] { Config.class },
                (proxy, method, args) -> null);
        RuntimeEventPort eventPort = (RuntimeEventPort) Proxy.newProxyInstance(
                RuntimeEventPort.class.getClassLoader(), new Class<?>[] { RuntimeEventPort.class },
                (proxy, method, args) -> null);
        ScraperSession session = sessionProxy(owner.getSessionId());
        ExecutionResourceAccess resourceAccess = foreignResourceAccess(owner);
        RuntimePluginFactory pluginFactory = new RuntimePluginFactory(
                ImmutablePluginDispatchGeneration.empty(),
                pluginClass -> { throw new AssertionError("Child binding test must not construct plugins"); });

        assertChildBindings(owner, deadline, admission, null, null, null, null, pluginFactory);
        assertChildBindings(owner, deadline, admission, config, null, null, null, pluginFactory);
        assertChildBindings(owner, deadline, admission, config, eventPort, null, null, pluginFactory);
        assertChildBindings(owner, deadline, admission, config, eventPort, session, null, pluginFactory);
        assertChildBindings(owner, deadline, admission, config, eventPort, session,
                resourceAccess, pluginFactory);
    }

    private static void assertChildBindings(
            ExecutionOwner owner,
            ExecutionDeadline deadline,
            ChildExecutionAdmission admission,
            Config config,
            RuntimeEventPort eventPort,
            ScraperSession session,
            ExecutionResourceAccess resourceAccess,
            RuntimePluginFactory pluginFactory) {
        try (ActiveExecutionCapture ignored = ActiveExecutionCapture.install(
                    owner, deadline, resourceAccess, admission,
                    config, eventPort, session, pluginFactory);
             ChildExecutionScope scope = ExecutionContextToken.capture().install()) {
            assertSame(scope.getContext().getConfig(), config);
            assertSame(scope.getContext().getEventPort(), eventPort);
            assertSame(scope.getContext().getSession(), session);
            assertSame(scope.getContext().getResourceAccess(), resourceAccess);
            assertSame(scope.getContext().getPluginFactory(), pluginFactory);
            if (config != null && eventPort != null && session != null && resourceAccess != null) {
                expectThrows(IllegalStateException.class, () -> scope.getContext().setConfig(config));
            }
        }
    }

    @Test
    public void sessionRegistryDefaultUnregisterRequiresExactCurrentOwner() {
        ScraperSession expected = sessionProxy("same-id");
        ScraperSession different = sessionProxy("same-id");

        expectThrows(IllegalArgumentException.class,
                () -> registry(Optional.empty(), true).unregisterIfOwner(null));
        assertFalse(registry(Optional.empty(), true).unregisterIfOwner(expected));
        assertFalse(registry(Optional.of(different), true).unregisterIfOwner(expected));
        assertTrue(registry(Optional.of(expected), true).unregisterIfOwner(expected));
        assertFalse(registry(Optional.of(expected), false).unregisterIfOwner(expected));
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Throwable;
    }

    private static <T extends Throwable> T expectThrows(
            Class<T> expectedType, ThrowingAction action) {
        try {
            action.run();
        } catch (Throwable actual) {
            if (expectedType.isInstance(actual)) {
                return expectedType.cast(actual);
            }
            throw new AssertionError(
                    "Expected " + expectedType.getName() + " but caught " + actual.getClass().getName(),
                    actual);
        }
        throw new AssertionError("Expected " + expectedType.getName() + " to be thrown");
    }

    private static ExecutionOwner owner(String sessionId, long generation) {
        return new ExecutionOwner("runtime-residual-coverage", sessionId, generation);
    }

    private static ExecutionResourceAccess foreignResourceAccess(ExecutionOwner owner) {
        return new ExecutionResourceAccess() {
            @Override
            public ExecutionOwner getOwner() {
                return owner;
            }

            @Override
            public ResourceHandle registerSessionResource(
                    String resourceId, AbortAction abortAction, CloseAction closeAction) {
                return null;
            }

            @Override
            public OperationResource registerOperationResource(
                    String resourceId, AbortAction abortAction, CloseAction closeAction) {
                return null;
            }
        };
    }

    private static ScraperSession sessionProxy(String sessionId) {
        return (ScraperSession) Proxy.newProxyInstance(
                ScraperSession.class.getClassLoader(),
                new Class<?>[] { ScraperSession.class },
                (proxy, method, args) -> "getSessionId".equals(method.getName()) ? sessionId : null);
    }

    private static SessionRegistry registry(
            Optional<ScraperSession> current, boolean unregisterResult) {
        return new SessionRegistry() {
            @Override
            public void register(ScraperSession session) {
            }

            @Override
            public Optional<ScraperSession> getSession(String sessionId) {
                return current;
            }

            @Override
            public java.util.List<ScraperSession> getSessionsByClientId(String clientId) {
                return Collections.emptyList();
            }

            @Override
            public java.util.List<ScraperSession> getAllSessions() {
                return Collections.emptyList();
            }

            @Override
            public boolean unregister(String sessionId) {
                return unregisterResult;
            }

            @Override
            public int size() {
                return current.isPresent() ? 1 : 0;
            }

            @Override
            public boolean isEmpty() {
                return !current.isPresent();
            }

            @Override
            public void clear() {
            }
        };
    }
}
