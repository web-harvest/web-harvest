package org.webharvest.plugin.webbrowser;

import com.sun.net.httpserver.HttpServer;
import org.htmlunit.BrowserVersion;
import org.htmlunit.WebClient;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import com.google.common.eventbus.EventBus;
import org.webharvest.ioc.GuavaEventBusRuntimeEventPort;
import org.webharvest.definition.Config;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.definition.CorePluginsRegistrar;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.ioc.GuicePluginConstructionPort;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.service.WebHarvestService;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.resource.LedgerExecutionResourceContext;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.session.ScraperSessionImpl;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.ExternalEffectDispositionAware;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.*;

/**
 * End-to-end lifecycle tests for the HtmlUnit-backed WebBrowser plugin.
 * All requests target an in-process HTTP server; the suite does not use the public Internet.
 */
public class WebBrowserPluginLifecycleTest {

    private static final String NAMESPACE = "http://org.webharvest/schema/2.1/core";
    private static final String PAGE =
            "<!doctype html><html><head><title>before</title></head>"
                    + "<body><div id='result'>initial</div>"
                    + "<script>document.body.setAttribute('data-script', 'ran');</script>"
                    + "</body></html>";

    private static HttpServer server;
    private static String baseUrl;

    private CountDownLatch blockedBrowserRequestStarted;
    private CountDownLatch releaseBlockedBrowserRequest;
    private java.util.concurrent.atomic.AtomicInteger effectRequestCount;
    private ExecutorService serverExecutor;
    private DynamicScopeContext context;

    @BeforeClass
    public void startServer() throws IOException {
        CorePluginsRegistrar.registerCorePlugins();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverExecutor = Executors.newCachedThreadPool();
        server.setExecutor(serverExecutor);
        server.createContext("/page", exchange -> respond(exchange, 200, PAGE));
        server.createContext("/blocked", exchange -> {
            blockedBrowserRequestStarted.countDown();
            try {
                releaseBlockedBrowserRequest.await(5, TimeUnit.SECONDS);
                respond(exchange, 200, PAGE);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                exchange.close();
            } catch (IOException ignored) {
                exchange.close();
            }
        });
        server.createContext("/effect", exchange -> {
            effectRequestCount.incrementAndGet();
            blockedBrowserRequestStarted.countDown();
            try {
                releaseBlockedBrowserRequest.await(5, TimeUnit.SECONDS);
                respond(exchange, 200, "accepted");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                exchange.close();
            } catch (IOException ignored) {
                exchange.close();
            }
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/page");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/missing", exchange -> respond(exchange, 404, "missing"));
        server.createContext("/session-a", exchange -> respond(exchange, 200,
                "<html><head><title>session-a</title></head><body>A</body></html>"));
        server.createContext("/session-b", exchange -> respond(exchange, 200,
                "<html><head><title>session-b</title></head><body>B</body></html>"));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterClass(alwaysRun = true)
    public void stopServer() {
        WebBrowserPlugin.closeAllPages();
        releaseBlockedBrowserRequest.countDown();
        if (server != null) {
            server.stop(0);
        }
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
    }

    @BeforeMethod
    public void setUp() {
        WebBrowserPlugin.closeAllPages();
        blockedBrowserRequestStarted = new CountDownLatch(1);
        releaseBlockedBrowserRequest = new CountDownLatch(1);
        effectRequestCount = new java.util.concurrent.atomic.AtomicInteger();
        Injector injector = Guice.createInjector(new ScraperModule("target"));
        WebHarvestService webHarvestService = injector.getInstance(WebHarvestService.class);
        context = injector.getInstance(ScraperContext.class);
        context.setPluginFactory(webHarvestService.createScraper().getPluginFactory());
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        WebBrowserPlugin.closeAllPages();
    }

    @Test
    public void interruptionArbitrationRestoresAndPreservesThreadCancellation() {
        InterruptedException original = new InterruptedException("wrapped cancellation");
        RuntimeException wrapper = new RuntimeException("provider wrapper",
            new IllegalStateException("nested wrapper", original));

        try {
            assertSame(WebBrowserPlugin.interruptionFrom(wrapper, "fallback"), original);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        Thread.currentThread().interrupt();
        try {
            InterruptedException synthesized = WebBrowserPlugin.interruptionFrom(
                new IllegalStateException("provider observed interrupt"), "flag-only cancellation");
            assertNotNull(synthesized);
            assertEquals(synthesized.getMessage(), "flag-only cancellation");
            assertNotNull(synthesized.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        assertNull(WebBrowserPlugin.interruptionFrom(
            new IllegalStateException("ordinary failure"), "unused fallback"));
    }

    @Test
    public void wrappedInterruptionIsRecoveredFromNestedBrowserFailure() {
        InterruptedException interruption = new InterruptedException("cancelled");
        RuntimeException failure = new RuntimeException(
            "browser wrapper", new IllegalStateException("page access failed", interruption));

        assertSame(WebBrowserPlugin.findInterruptedException(failure), interruption);
    }

    @Test
    public void wrappedExecutionExitIsRecoveredFromNestedFailure() {
        ScraperExecutionExitException exit = new ScraperExecutionExitException("requested exit");
        RuntimeException failure = new RuntimeException("browser wrapper", exit);

        assertSame(WebBrowserPlugin.findExecutionExitException(failure), exit);
        assertNull(WebBrowserPlugin.findExecutionExitException(new IllegalStateException("ordinary failure")));
        WebBrowserPlugin.rethrowExecutionExitIfPresent(new IllegalStateException("ordinary failure"));
        try {
            WebBrowserPlugin.rethrowExecutionExitIfPresent(failure);
            org.testng.Assert.fail("Expected execution exit to propagate");
        } catch (ScraperExecutionExitException actual) {
            assertSame(actual, exit);
        }
    }

    @Test
    public void interruptedExecuteScriptBodyPropagatesThroughBrowserPlugin() throws Exception {
        execute("load", "interrupted-script", baseUrl + "/page", false, 0, null);

        Map<String, String> properties = new HashMap<>();
        properties.put("action", "execute-script");
        properties.put("page", "interrupted-script");
        properties.put("javascript-enabled", "false");
        properties.put("wait", "0");
        DefaultPluginConfiguration browser =
                new DefaultPluginConfiguration("web-browser", NAMESPACE, "web-browser", properties);
        DefaultPluginConfiguration sleep =
                new DefaultPluginConfiguration("sleep", NAMESPACE, "sleep");
        sleep.setProperty("milliseconds", "5000");
        browser.setChildren(Collections.<org.webharvest.plugin.PluginConfiguration>singletonList(sleep));

        WebBrowserPlugin plugin = new WebBrowserPlugin();
        plugin.initialize(browser);

        Thread.currentThread().interrupt();
        try {
            plugin.execute(context);
            fail("An interrupted nested execute-script body must not become a successful browser action");
        } catch (InterruptedException expected) {
            assertTrue(Thread.currentThread().isInterrupted(),
                    "WebBrowserPlugin must preserve the interrupt flag when its action body is interrupted");
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    public void cancellingExecuteScriptAfterLocalSideEffectRequestReportsUnknown() throws Exception {
        String runtimeId = "webbrowser-script-effect-runtime";
        String sessionId = "webbrowser-script-effect-session";
        ExecutionOwner owner = new ExecutionOwner(runtimeId, sessionId, 1);
        EventBus eventBus = new EventBus();
        ScraperSessionImpl session = new ScraperSessionImpl(
            sessionId, null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus), owner);
        LedgerExecutionResourceCoordinator resources = new LedgerExecutionResourceCoordinator(
            new ResourceLedger(runtimeId), owner);
        DynamicScopeContext managedContext = new ScraperContext();
        managedContext.setPluginFactory(context.getPluginFactory());
        managedContext.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        managedContext.setSession(session);
        managedContext.setExecutionOwner(owner);
        managedContext.setResourceAccess(resources.getAccess());
        session.markRunning(managedContext);

        ExecutorService worker = Executors.newSingleThreadExecutor();
        AtomicReference<Thread> workerThread = new AtomicReference<>();
        try {
            execute(managedContext, "load", "effect", baseUrl + "/page", true, 0, null);
            Future<Variable> execution = worker.submit(() -> {
                workerThread.set(Thread.currentThread());
                return execute(managedContext, "execute-script", "effect", null, true, 30_000,
                "var request = new XMLHttpRequest();"
                    + "request.open('POST', '" + baseUrl + "/effect', true);"
                    + "request.send('committed-side-effect');");
            });

            assertTrue(blockedBrowserRequestStarted.await(5, TimeUnit.SECONDS),
                "The local server must observe the script's side-effect request before cancellation");
            assertEquals(effectRequestCount.get(), 1,
                "The browser must dispatch exactly one side-effect request");

            resources.requestTermination();
            Thread activeWorker = workerThread.get();
            assertNotNull(activeWorker, "The browser execution worker must be observable for cancellation");
            activeWorker.interrupt();
            try {
                execution.get(5, TimeUnit.SECONDS);
                fail("A script waiting on an in-flight side effect must not report successful completion");
            } catch (ExecutionException expected) {
                assertTrue(hasUnknownEffectEvidence(expected.getCause()),
                    "Cancellation after dispatch must retain UNKNOWN external-effect evidence");
            } catch (java.util.concurrent.TimeoutException timeout) {
                fail("Browser script did not terminate after owner cancellation", timeout);
            }
            assertEquals(effectRequestCount.get(), 1,
                "Cancellation must not trigger an automatic retry of the side effect");
        } finally {
            releaseBlockedBrowserRequest.countDown();
            worker.shutdownNow();
            worker.awaitTermination(3, TimeUnit.SECONDS);
            if (!session.getStatus().isTerminal()) {
                resources.requestTermination();
                resources.markOwnerQuiescentAndDrain(Duration.ofSeconds(2));
                session.markFailed(new RuntimeException("Script effect test cleanup"));
            }
            WebBrowserPlugin.closeAllPages();
        }
    }

    private boolean hasUnknownEffectEvidence(Throwable failure) {
        if (failure == null) {
            return false;
        }
        if (failure instanceof ExternalEffectDispositionAware
                && ((ExternalEffectDispositionAware) failure).getExternalEffectDisposition()
                    == ExternalEffectDisposition.UNKNOWN) {
            return true;
        }
        for (Throwable suppressed : failure.getSuppressed()) {
            if (hasUnknownEffectEvidence(suppressed)) {
                return true;
            }
        }
        return failure.getCause() != failure && hasUnknownEffectEvidence(failure.getCause());
    }

    @Test
    public void browserTimeoutIsCappedAndExpiredDeadlineFailsBeforeSessionCreation() throws Exception {
        ExecutionOwner owner = new ExecutionOwner(
            "webbrowser-deadline-runtime", "webbrowser-deadline-session", 1);
        ExecutionDeadline bounded = ExecutionDeadline.after(owner, Duration.ofSeconds(2));
        int timeout = WebBrowserPlugin.timeoutMillis(bounded, 30_000);
        assertTrue(timeout > 0);
        assertTrue(timeout <= 2_000);
        DynamicScopeContext boundedContext = new ScraperContext();
        boundedContext.setExecutionOwner(owner);
        boundedContext.setExecutionDeadline(bounded);
        try (WebClient webClient = new WebClient(BrowserVersion.CHROME)) {
            WebBrowserPlugin.applyRemainingTimeout(webClient, boundedContext);
            assertTrue(webClient.getOptions().getTimeout() > 0);
            assertTrue(webClient.getOptions().getTimeout() <= 2_000);
            assertTrue(webClient.getJavaScriptTimeout() > 0);
            assertTrue(webClient.getJavaScriptTimeout() <= 2_000);
        }

        context.setExecutionOwner(owner);
        context.setExecutionDeadline(ExecutionDeadline.after(owner, Duration.ZERO));
        RuntimeException failure = expectRuntimeException(
            () -> execute(context, "load", "expired", baseUrl + "/page", false, 0, null));
        assertTrue(failure.getMessage().contains("Error in webbrowser plugin"));
        assertNotNull(failure.getCause());
        assertTrue(failure.getCause().getMessage().contains("deadline expired"));
    }

    @Test
    public void loadExecuteScriptGetContentAndCloseNamedPage() throws Exception {
        Variable loaded = execute("load", "main", baseUrl + "/page", true, 1, null);
        assertNotNull(loaded);
        assertTrue(loaded.toString().contains("before"));

        Variable scriptResult = execute(
                "execute-script", "main", null, true, 1,
                "document.getElementById('result').textContent = 'executed';"
                        + "document.title = 'after'; document.title");
        assertEquals(scriptResult.toString(), "after");

        Variable content = execute("get-content", "main", null, true, 0, null);
        assertTrue(content.toString().contains("executed"));
        assertTrue(content.toString().contains("<title>after</title>"));

        execute("close", "main", null, true, 0, null);
        expectRuntimeException(
                () -> execute("get-content", "main", null, true, 0, null));
    }

    @Test
    public void loadDefaultPageWithJavaScriptDisabledAndCloseAll() throws Exception {
        execute("load", null, baseUrl + "/page", false, 0, null);

        Variable content = execute("get-content", null, null, false, 0, null);
        assertTrue(content.toString().contains("<title>before</title>"));
        assertFalse(content.toString().contains("data-script=\"ran\""));

        WebBrowserPlugin.closeAllPages();
        expectRuntimeException(
                () -> execute("get-content", null, null, false, 0, null));
    }

    @Test
    public void loadFollowsRedirectAndReportsHttpFailure() throws Exception {
        Variable redirected = execute("load", "redirect", baseUrl + "/redirect", false, 0, null);
        assertTrue(redirected.toString().contains("<title>before</title>"));
        assertTrue(execute("get-content", "redirect", null, false, 0, null)
                .toString().contains("<title>before</title>"));

        RuntimeException failure = expectRuntimeException(
                () -> execute("load", "missing", baseUrl + "/missing", false, 0, null));
        assertTrue(failure.getMessage().contains("Error in webbrowser plugin"));
        assertNotNull(failure.getCause());
    }

    @Test
    public void executeScriptRequiresExistingPageAndNonEmptyBody() throws Exception {
        RuntimeException missingPage = expectRuntimeException(
                () -> execute("execute-script", "absent", null, true, 0, "1 + 1"));
        assertTrue(missingPage.getCause().getMessage().contains("not found"));

        execute("load", "script", baseUrl + "/page", true, 0, null);
        RuntimeException emptyBody = expectRuntimeException(
                () -> execute("execute-script", "script", null, true, 0, ""));
        assertTrue(emptyBody.getCause().getMessage().contains("JavaScript code is required"));
    }

    @Test
    public void executeScriptReturnsWhenPageReportsJavaScriptError() throws Exception {
        execute("load", "script-error", baseUrl + "/page", true, 0, null);
        Variable result = execute("execute-script", "script-error", null, true, 0,
                "throw new Error('script failure')");
        assertNotNull(result);
    }

    @Test
    public void replacingNamedAndDefaultPagesClosesPreviousClients() throws Exception {
        execute("load", "replace", baseUrl + "/page", false, 0, null);
        execute("load", "replace", baseUrl + "/page", true, 0, null);
        execute("close", "replace", null, true, 0, null);

        execute("load", null, baseUrl + "/page", false, 0, null);
        execute("load", null, baseUrl + "/page", true, 0, null);
        execute("close", null, null, true, 0, null);
    }

    @Test
    public void browserPagesAreIsolatedAndCleanedUpPerSession() throws Exception {
        EventBus eventBus = new EventBus();
        ScraperSessionImpl sessionA =
                new ScraperSessionImpl("webbrowser-session-a", null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus));
        ScraperSessionImpl sessionB =
                new ScraperSessionImpl("webbrowser-session-b", null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus));
        DynamicScopeContext contextA = new ScraperContext();
        DynamicScopeContext contextB = new ScraperContext();
        contextA.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        contextA.setSession(sessionA);
        contextB.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        contextB.setSession(sessionB);
        sessionA.markRunning(contextA);
        sessionB.markRunning(contextB);

        try {
            execute(contextA, "load", "main", baseUrl + "/session-a", false, 0, null);
            execute(contextB, "load", "main", baseUrl + "/session-b", false, 0, null);
            assertTrue(execute(contextA, "get-content", "main", null, false, 0, null)
                    .toString().contains("<title>session-a</title>"));
            assertTrue(execute(contextB, "get-content", "main", null, false, 0, null)
                    .toString().contains("<title>session-b</title>"));

            execute(contextA, "close", "main", null, false, 0, null);
            expectRuntimeException(
                    () -> execute(contextA, "get-content", "main", null, false, 0, null));
            assertTrue(execute(contextB, "get-content", "main", null, false, 0, null)
                    .toString().contains("<title>session-b</title>"));

            // Default pages must be isolated by the same session boundary.
            execute(contextA, "load", null, baseUrl + "/session-a", false, 0, null);
            execute(contextB, "load", null, baseUrl + "/session-b", false, 0, null);
            assertTrue(execute(contextA, "get-content", null, null, false, 0, null)
                    .toString().contains("<title>session-a</title>"));
            assertTrue(execute(contextB, "get-content", null, null, false, 0, null)
                    .toString().contains("<title>session-b</title>"));

            execute(contextA, "close", null, null, false, 0, null);
            expectRuntimeException(
                    () -> execute(contextA, "get-content", null, null, false, 0, null));
            assertTrue(execute(contextB, "get-content", null, null, false, 0, null)
                    .toString().contains("<title>session-b</title>"));

            // A terminal event closes every browser owned by A, but leaves B untouched.
            execute(contextA, "load", null, baseUrl + "/session-a", false, 0, null);
            sessionA.markCompleted();
            expectRuntimeException(
                    () -> execute(contextA, "get-content", "main", null, false, 0, null));
            expectRuntimeException(
                    () -> execute(contextA, "get-content", null, null, false, 0, null));
            assertTrue(execute(contextB, "get-content", "main", null, false, 0, null)
                    .toString().contains("<title>session-b</title>"));
            assertTrue(execute(contextB, "get-content", null, null, false, 0, null)
                    .toString().contains("<title>session-b</title>"));
        } finally {
            if (!sessionA.getStatus().isTerminal()) {
                sessionA.markFailed(new RuntimeException("Test cleanup"));
            }
            if (!sessionB.getStatus().isTerminal()) {
                sessionB.markFailed(new RuntimeException("Test cleanup"));
            }
        }
    }

    @Test
    public void managedBrowserStateIsRetiredByExecutionResourceLifecycle() throws Exception {
        String runtimeId = "webbrowser-managed-runtime";
        String sessionId = "webbrowser-managed-session";
        ExecutionOwner owner = new ExecutionOwner(runtimeId, sessionId, 1);
        EventBus eventBus = new EventBus();
        ScraperSessionImpl session = new ScraperSessionImpl(
            sessionId, null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus), owner);
        LedgerExecutionResourceCoordinator resources = new LedgerExecutionResourceCoordinator(
            new ResourceLedger(runtimeId), owner);
        DynamicScopeContext managedContext = new ScraperContext();
        managedContext.setPluginFactory(context.getPluginFactory());
        managedContext.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        managedContext.setSession(session);
        managedContext.setExecutionOwner(owner);
        managedContext.setResourceAccess(resources.getAccess());
        session.markRunning(managedContext);

        try {
            execute(managedContext, "load", "managed", baseUrl + "/session-a", false, 0, null);
            assertTrue(execute(managedContext, "get-content", "managed", null, false, 0, null)
                .toString().contains("<title>session-a</title>"));

            resources.requestTermination();
            java.util.List<LedgerExecutionResourceContext.DrainReport> reports =
                resources.markOwnerQuiescentAndDrain(Duration.ofSeconds(2));
            assertEquals(reports.size(), 1);
            assertEquals(reports.get(0).getState(), ExecutionResourceAccess.ResourceState.CLOSED);

            expectRuntimeException(
                () -> execute(managedContext, "get-content", "managed", null, false, 0, null));
        } finally {
            if (!session.getStatus().isTerminal()) {
                session.markFailed(new RuntimeException("Managed browser test cleanup"));
            }
            WebBrowserPlugin.closeAllPages();
        }
    }

    @Test
    public void explicitPageCloseWaitsForActiveNavigationLease() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        Future<Variable> load = worker.submit(
            () -> execute("load", "close-race", baseUrl + "/blocked", false, 0, null));
        try {
            assertTrue(blockedBrowserRequestStarted.await(3, TimeUnit.SECONDS),
                "Navigation must be using the page before close is requested");

            execute("close", "close-race", null, false, 0, null);
            assertFalse(load.isDone(),
                "Explicit close must not close a WebClient while navigation still owns its page lease");

            releaseBlockedBrowserRequest.countDown();
            Variable loaded = load.get(5, TimeUnit.SECONDS);
            assertTrue(loaded.toString().contains("<title>before</title>"),
                "The in-flight navigation must finish before the deferred close is applied");
            expectRuntimeException(
                () -> execute("get-content", "close-race", null, false, 0, null));
        } finally {
            releaseBlockedBrowserRequest.countDown();
            worker.shutdownNow();
            worker.awaitTermination(3, TimeUnit.SECONDS);
        }
    }

    @Test
    public void ownerTerminationClosesClientDuringBlockedNavigation() throws Exception {
        String runtimeId = "webbrowser-blocked-runtime";
        String sessionId = "webbrowser-blocked-session";
        ExecutionOwner owner = new ExecutionOwner(runtimeId, sessionId, 1);
        EventBus eventBus = new EventBus();
        ScraperSessionImpl session = new ScraperSessionImpl(
            sessionId, null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus), owner);
        LedgerExecutionResourceCoordinator resources = new LedgerExecutionResourceCoordinator(
            new ResourceLedger(runtimeId), owner);
        DynamicScopeContext managedContext = new ScraperContext();
        managedContext.setPluginFactory(context.getPluginFactory());
        managedContext.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        managedContext.setSession(session);
        managedContext.setExecutionOwner(owner);
        managedContext.setResourceAccess(resources.getAccess());
        session.markRunning(managedContext);

        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<Variable> load = worker.submit(
                () -> execute(managedContext, "load", "blocked", baseUrl + "/blocked", false, 0, null));
            assertTrue(blockedBrowserRequestStarted.await(3, TimeUnit.SECONDS),
                "Browser navigation must reach the blocked loopback endpoint");

            resources.requestTermination();

            // The abort callback must interrupt the active navigation without
            // relying on the remote endpoint to release its response.
            try {
                load.get(3, TimeUnit.SECONDS);
                fail("A browser operation must not succeed after its owner is terminated");
            } catch (ExecutionException expected) {
                assertTrue(expected.getCause() instanceof RuntimeException,
                    "Owner termination must surface as a failed browser operation");
            }

            releaseBlockedBrowserRequest.countDown();
            java.util.List<LedgerExecutionResourceContext.DrainReport> reports =
                resources.markOwnerQuiescentAndDrain(Duration.ofSeconds(2));
            assertEquals(reports.size(), 1);
            assertEquals(reports.get(0).getState(), ExecutionResourceAccess.ResourceState.CLOSED);
        } finally {
            releaseBlockedBrowserRequest.countDown();
            worker.shutdownNow();
            worker.awaitTermination(3, TimeUnit.SECONDS);
            if (!session.getStatus().isTerminal()) {
                session.markFailed(new RuntimeException("Blocked browser test cleanup"));
            }
            WebBrowserPlugin.closeAllPages();
        }
    }

    @Test
    public void terminatingOneManagedBrowserSessionDoesNotCloseAnother() throws Exception {
        String runtimeId = "webbrowser-multi-session-runtime";
        EventBus eventBus = new EventBus();
        ResourceLedger ledger = new ResourceLedger(runtimeId);
        ExecutionOwner ownerA = new ExecutionOwner(runtimeId, "webbrowser-managed-a", 1);
        ExecutionOwner ownerB = new ExecutionOwner(runtimeId, "webbrowser-managed-b", 2);
        ScraperSessionImpl sessionA = new ScraperSessionImpl(
            ownerA.getSessionId(), null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus), ownerA);
        ScraperSessionImpl sessionB = new ScraperSessionImpl(
            ownerB.getSessionId(), null, mock(Config.class), GuavaEventBusRuntimeEventPort.borrow(eventBus), ownerB);
        LedgerExecutionResourceCoordinator resourcesA =
            new LedgerExecutionResourceCoordinator(ledger, ownerA);
        LedgerExecutionResourceCoordinator resourcesB =
            new LedgerExecutionResourceCoordinator(ledger, ownerB);
        DynamicScopeContext contextA = new ScraperContext();
        DynamicScopeContext contextB = new ScraperContext();
        contextA.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        contextA.setSession(sessionA);
        contextA.setExecutionOwner(ownerA);
        contextA.setResourceAccess(resourcesA.getAccess());
        contextB.setEventPort(GuavaEventBusRuntimeEventPort.borrow(eventBus));
        contextB.setSession(sessionB);
        contextB.setExecutionOwner(ownerB);
        contextB.setResourceAccess(resourcesB.getAccess());
        sessionA.markRunning(contextA);
        sessionB.markRunning(contextB);

        try {
            execute(contextA, "load", "main", baseUrl + "/session-a", false, 0, null);
            execute(contextB, "load", "main", baseUrl + "/session-b", false, 0, null);

            resourcesA.requestTermination();
            java.util.List<LedgerExecutionResourceContext.DrainReport> reportsA =
                resourcesA.markOwnerQuiescentAndDrain(Duration.ofSeconds(2));
            assertEquals(reportsA.size(), 1);
            assertEquals(reportsA.get(0).getState(), ExecutionResourceAccess.ResourceState.CLOSED);

            expectRuntimeException(
                () -> execute(contextA, "get-content", "main", null, false, 0, null));
            assertTrue(execute(contextB, "get-content", "main", null, false, 0, null)
                .toString().contains("<title>session-b</title>"));
        } finally {
            if (!sessionA.getStatus().isTerminal()) {
                resourcesA.requestTermination();
                resourcesA.markOwnerQuiescentAndDrain(Duration.ofSeconds(2));
                sessionA.markFailed(new RuntimeException("Managed browser session A cleanup"));
            }
            if (!sessionB.getStatus().isTerminal()) {
                resourcesB.requestTermination();
                resourcesB.markOwnerQuiescentAndDrain(Duration.ofSeconds(2));
                sessionB.markFailed(new RuntimeException("Managed browser session B cleanup"));
            }
            WebBrowserPlugin.closeAllPages();
        }
    }

    private RuntimeException expectRuntimeException(ThrowingRunnable action) {
        try {
            action.run();
            fail("Expected RuntimeException");
        } catch (RuntimeException expected) {
            return expected;
        } catch (Exception other) {
            throw new AssertionError("Expected RuntimeException but got " + other, other);
        }
        throw new AssertionError("Expected RuntimeException");
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private Variable execute(
            String action,
            String page,
            String url,
            boolean javascriptEnabled,
            int wait,
            String script) throws Exception {
        return execute(context, action, page, url, javascriptEnabled, wait, script);
    }

    private Variable execute(
            DynamicScopeContext executionContext,
            String action,
            String page,
            String url,
            boolean javascriptEnabled,
            int wait,
            String script) throws Exception {
        Map<String, String> properties = new HashMap<>();
        properties.put("action", action);
        properties.put("javascript-enabled", Boolean.toString(javascriptEnabled));
        properties.put("wait", Integer.toString(wait));
        if (page != null) {
            properties.put("page", page);
        }
        if (url != null) {
            properties.put("url", url);
        }

        DefaultPluginConfiguration configuration =
                new DefaultPluginConfiguration("web-browser", NAMESPACE, "web-browser", properties);
        if (script != null) {
            DefaultPluginConfiguration text =
                    new DefaultPluginConfiguration("script-body", NAMESPACE, "constant");
            text.setProperty("_textContent", script);
            configuration.setChildren(Collections.singletonList(text));
        }

        WebBrowserPlugin plugin = new WebBrowserPlugin();
        plugin.initialize(configuration);
        return plugin.execute(executionContext);
    }

    private static void respond(
            com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
