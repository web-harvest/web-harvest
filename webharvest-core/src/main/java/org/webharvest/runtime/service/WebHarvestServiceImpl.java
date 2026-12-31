/*
 Copyright (c) 2006-2025 the original author or authors.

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
 */

package org.webharvest.runtime.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.definition.Config;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.client.ClientContext;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ChildExecutionAdmission;
import org.webharvest.runtime.session.ActiveExecutionCapture;
import org.webharvest.runtime.session.ExecutionState;
import org.webharvest.runtime.session.ExecutionTrackedSession;
import org.webharvest.runtime.session.ResourceDrainTrackedSession;
import org.webharvest.runtime.session.TerminationDisposition;
import org.webharvest.runtime.resource.ExecutionResourceAccess.ResourceState;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.LedgerExecutionResourceContext;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.resource.RuntimeResourceManager;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.extension.artifact.ManagedExtensionServiceBootstrap;
import org.webharvest.runtime.extension.host.HostClasspathExtensionBootstrap;
import org.webharvest.runtime.extension.policy.ExtensionPermissionHooks;
import org.webharvest.runtime.registry.RegistryGenerationCapabilityIntrospection;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.session.ScraperSessionImpl;
import org.webharvest.runtime.session.SessionRegistry;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.SessionResourceDiagnostic;
import org.webharvest.semantic.GenerationBoundConfigLoader;
import org.webharvest.semantic.GenerationBoundXmlValidationToken;

import java.io.IOException;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Default implementation of {@link WebHarvestService}.
 *
 * <p>Every accepted session owns one retained task handle. Business session
 * completion is separate from observed worker exit. Cancellation interrupts
 * the retained worker where possible; it never treats Future cancellation
 * itself as proof of quiescence.</p>
 */
public class WebHarvestServiceImpl implements WebHarvestService, RuntimeResourceRetirementTracked,
        RuntimeTerminationTracked {

    private static final Logger LOG = LoggerFactory.getLogger(WebHarvestServiceImpl.class);
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 60;
    private static final long CANCELLATION_GRACE_SECONDS = 5;
    private static final Duration RESOURCE_DRAIN_BUDGET = Duration.ofSeconds(5);
    private static final int RESOURCE_ABORT_WORKERS = 2;
    private static final int RESOURCE_ABORT_QUEUE_CAPACITY = 128;

    private final ExecutorService executorService;
    private final SessionRegistry sessionRegistry;
    private final RuntimeEventPort eventPort;
    private final RuntimeRegistrationLifecycle registrationLifecycle;
    private final RuntimeResourceManager runtimeResourceManager;
    private final CoreRuntime coreRuntime;
    private final RuntimePluginRegistryGeneration.Publication registryPublication;
    private final AtomicBoolean coreRuntimeCloseStarted = new AtomicBoolean();
    private final ScheduledThreadPoolExecutor timeoutScheduler;
    private final ConcurrentMap<String, SessionTask> executionTasks = new ConcurrentHashMap<>();
    private final String runtimeId = UUID.randomUUID().toString();
    private final ThreadPoolExecutor resourceAbortExecutor = createResourceAbortExecutor();
    private final ResourceLedger resourceLedger = new ResourceLedger(runtimeId, resourceAbortExecutor);
    private final AtomicLong executionGeneration = new AtomicLong();
    private final AtomicBoolean deferredFinalizationStarted = new AtomicBoolean();
    private final Object admissionLock = new Object();
    private int pendingSubmissions;
    private boolean executorShutdownInitiated;
    private final CountDownLatch executorShutdownCompleted = new CountDownLatch(1);
    private volatile boolean shutdown;
    private volatile String runtimeRegistrationFailureType;

    /** Creates a service using the default plain-Java Core runtime composition. */
    public WebHarvestServiceImpl() {
        this(Executors.newCachedThreadPool(new SessionThreadFactory()));
    }

    /**
     * Creates a service with a caller-supplied session executor.
     *
     * @param executorService executor used for session workers
     */
    public WebHarvestServiceImpl(ExecutorService executorService) {
        this(executorService, new SessionRegistryImpl(), null,
            RuntimeRegistrationLifecycle.none(), new RuntimeResourceManager(), null, null);
    }

    /**
     * Creates a plain-Java service whose CoreRuntime uses the supplied working directory
     * for built-in relative file operations.
     *
     * @param executorService executor used for session workers
     * @param workingDirectory working directory passed to CoreRuntime
     */
    public WebHarvestServiceImpl(ExecutorService executorService, String workingDirectory) {
        this(executorService, new SessionRegistryImpl(), null,
            RuntimeRegistrationLifecycle.none(), new RuntimeResourceManager(), null, workingDirectory);
    }

    /**
     * Creates the service through framework-neutral host ports.
     *
     * @param eventPort host event delivery port
     * @param registrationLifecycle host registration retirement and diagnostics
     * @param runtimeResourceManager runtime-scoped provider resource manager
     * @param pluginConstructionPort host plugin construction port
     */
    public WebHarvestServiceImpl(RuntimeEventPort eventPort,
                                 RuntimeRegistrationLifecycle registrationLifecycle,
                                 RuntimeResourceManager runtimeResourceManager,
                                 PluginConstructionPort pluginConstructionPort) {
        this(Executors.newCachedThreadPool(new SessionThreadFactory()), new SessionRegistryImpl(),
            eventPort, registrationLifecycle, runtimeResourceManager, pluginConstructionPort);
    }

    /**
     * Creates a service with an optional host event port and default collaborators.
     *
     * @param executorService executor used for session workers
     * @param sessionRegistry registry owned by this service runtime
     * @param eventPort optional host event port; null selects the CoreRuntime plain-Java default
     */
    public WebHarvestServiceImpl(ExecutorService executorService,
                                 SessionRegistry sessionRegistry,
                                 RuntimeEventPort eventPort) {
        this(executorService, sessionRegistry, eventPort,
            RuntimeRegistrationLifecycle.none(), new RuntimeResourceManager(), null);
    }

    /**
     * Creates a service with explicit neutral event and registration lifecycle ports.
     *
     * @param executorService executor used for session workers
     * @param sessionRegistry registry owned by this service runtime
     * @param eventPort optional host event port; null selects the CoreRuntime plain-Java default
     * @param registrationLifecycle host registration retirement and diagnostics
     */
    public WebHarvestServiceImpl(ExecutorService executorService,
                                 SessionRegistry sessionRegistry,
                                 RuntimeEventPort eventPort,
                                 RuntimeRegistrationLifecycle registrationLifecycle) {
        this(executorService, sessionRegistry, eventPort, registrationLifecycle,
            new RuntimeResourceManager(), null);
    }

    /**
     * Creates a service with explicit neutral runtime collaborators.
     *
     * @param executorService executor used for session workers
     * @param sessionRegistry registry owned by this service runtime
     * @param eventPort optional host event port; null selects the CoreRuntime plain-Java default
     * @param registrationLifecycle host registration retirement and diagnostics
     * @param runtimeResourceManager manager for runtime-scoped provider resources
     */
    public WebHarvestServiceImpl(ExecutorService executorService,
                                 SessionRegistry sessionRegistry,
                                 RuntimeEventPort eventPort,
                                 RuntimeRegistrationLifecycle registrationLifecycle,
                                 RuntimeResourceManager runtimeResourceManager) {
        this(executorService, sessionRegistry, eventPort, registrationLifecycle,
            runtimeResourceManager, null);
    }

    /**
     * Creates a service with explicit neutral runtime collaborators and optional host construction.
     * The service owns one CoreRuntime; supplied event/resource collaborators are borrowed by it.
     * When eventPort is null, CoreRuntime creates and owns its synchronous plain-Java event port.
     *
     * @param executorService executor used for session workers
     * @param sessionRegistry registry owned by this service runtime
     * @param eventPort optional host event port
     * @param registrationLifecycle host registration retirement and diagnostics
     * @param runtimeResourceManager manager for runtime-scoped provider resources
     * @param pluginConstructionPort optional host plugin construction port
     * @throws IllegalArgumentException if a required constructor collaborator is null
     */
    public WebHarvestServiceImpl(ExecutorService executorService,
                                 SessionRegistry sessionRegistry,
                                 RuntimeEventPort eventPort,
                                 RuntimeRegistrationLifecycle registrationLifecycle,
                                 RuntimeResourceManager runtimeResourceManager,
                                 PluginConstructionPort pluginConstructionPort) {
        this(executorService, sessionRegistry, eventPort, registrationLifecycle,
            runtimeResourceManager, pluginConstructionPort, null);
    }

    /**
     * Creates a service with explicit neutral runtime collaborators and an optional
     * CoreRuntime working directory.
     *
     * @param executorService executor used for session workers
     * @param sessionRegistry registry owned by this service runtime
     * @param eventPort optional host event port
     * @param registrationLifecycle host registration retirement and diagnostics
     * @param runtimeResourceManager manager for runtime-scoped provider resources
     * @param pluginConstructionPort optional host construction port
     * @param workingDirectory optional working directory for CoreRuntime built-ins
     * @throws IllegalArgumentException if a required constructor collaborator is null
     */
    public WebHarvestServiceImpl(ExecutorService executorService,
                                 SessionRegistry sessionRegistry,
                                 RuntimeEventPort eventPort,
                                 RuntimeRegistrationLifecycle registrationLifecycle,
                                 RuntimeResourceManager runtimeResourceManager,
                                 PluginConstructionPort pluginConstructionPort,
                                 String workingDirectory) {
        if (executorService == null) {
            throw new IllegalArgumentException("ExecutorService cannot be null");
        }
        if (sessionRegistry == null) {
            throw new IllegalArgumentException("SessionRegistry cannot be null");
        }
        if (registrationLifecycle == null) {
            throw new IllegalArgumentException("RuntimeRegistrationLifecycle cannot be null");
        }
        if (runtimeResourceManager == null) {
            throw new IllegalArgumentException("RuntimeResourceManager cannot be null");
        }

        this.executorService = executorService;
        this.sessionRegistry = sessionRegistry;
        this.registrationLifecycle = registrationLifecycle;
        this.runtimeResourceManager = runtimeResourceManager;
        this.registryPublication = RuntimePluginRegistryGeneration.Publication.forRuntime(runtimeId);
        this.registryPublication.setGenerationRetirementNotifier(
            resourceLedger::beginGenerationRetirement);

        HostClasspathExtensionBootstrap.bootstrapHostClasspathModules(registryPublication);
        bootstrapManagedExtensions();

        RuntimePluginRegistryGeneration publishedRegistry = registryPublication.captureCurrent();
        CoreRuntime.Builder runtimeBuilder = CoreRuntime.builder()
            .runtimeId(runtimeId)
            .registryGeneration(publishedRegistry)
            .resourceManager(runtimeResourceManager);
        if (eventPort != null) {
            runtimeBuilder.eventPort(eventPort);
        }
        if (pluginConstructionPort != null) {
            runtimeBuilder.constructionPort(pluginConstructionPort);
        }
        if (workingDirectory != null) {
            runtimeBuilder.workingDirectory(workingDirectory);
        }
        this.coreRuntime = runtimeBuilder.build();
        this.eventPort = coreRuntime.getEventPort();
        this.timeoutScheduler = createTimeoutScheduler();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ScraperSession executeAsync(Config config, ClientContext client, SessionOptions options) {
        return admitAndExecuteAsync(
                config,
                client,
                options,
                task -> registryPublication.whilePublishedForAdmission(task::pinRegistryGeneration));
    }

    private void bootstrapManagedExtensions() {
        try {
            new ManagedExtensionServiceBootstrap().bootstrapIfEnabled(
                    registryPublication, ExtensionPermissionHooks.NO_OP);
        } catch (IOException bootstrapFailure) {
            LOG.warn(
                    "Managed extension bootstrap failed; continuing with built-in registry only: {}",
                    bootstrapFailure.toString());
        }
    }

    /**
     * Package-private internal entry for generation-bound validation and admission.
     *
     * @return accessor bound to this service instance
     */
    GenerationBoundServiceAccess generationBoundAccess() {
        return new GenerationBoundServiceAccess(this);
    }

    /**
     * Runs on the admission thread immediately before {@code publishLock} is taken for
     * generation-bound validation admission. Tests only; cleared after each case.
     */
    @FunctionalInterface
    interface GenerationBoundAdmissionBeforePublishLockHook {
        /**
         * Blocks or coordinates the admission thread before publication lock acquisition.
         *
         * @throws Exception when coordination fails
         */
        void run() throws Exception;
    }

    private volatile GenerationBoundAdmissionBeforePublishLockHook
            generationBoundAdmissionBeforePublishLockHook;

    /**
     * Validates {@code xml} against the currently published registry generation.
     *
     * @param xml configuration XML
     * @return validation token for admission via {@link #executeWithGenerationBoundValidation}
     */
    @Override
    public GenerationBoundXmlValidationToken validateGenerationBoundXml(String xml) {
        Objects.requireNonNull(xml, "xml");
        return GenerationBoundXmlValidationToken.create(
                xml, org.webharvest.semantic.SourceOrigin.unknown(),
                registryPublication.captureCurrent());
    }

    /**
     * Builds {@link Config} from {@code xml} and admits execution when {@code token} matches
     * the active dispatch lifetime under {@code publishLock}.
     *
     * @param validationToken token from {@link #validateGenerationBoundXml(String)}
     * @param xml exact XML used to build configuration and verify token binding
     * @param client optional client association
     * @param options session options
     * @return admitted session
     * @throws IllegalArgumentException when the token, XML input or validation outcome is invalid
     * @throws IllegalStateException when admission rejects a stale token or a test hook fails
     */
    @Override
    public ScraperSession executeWithGenerationBoundValidation(
            GenerationBoundXmlValidationToken validationToken,
            String xml,
            ClientContext client,
            SessionOptions options) {
        GenerationBoundXmlValidationToken token =
                Objects.requireNonNull(validationToken, "validationToken");
        Objects.requireNonNull(xml, "xml");
        if (!token.matchesXmlInput(xml)) {
            throw new IllegalArgumentException(
                    "XML input does not match validation token document");
        }
        if (!token.getValidationResult().isSuccessful()) {
            throw new IllegalArgumentException(
                    "Validation token carries failed structural validation");
        }
        GenerationBoundAdmissionBeforePublishLockHook hook =
                generationBoundAdmissionBeforePublishLockHook;
        if (hook != null) {
            try {
                hook.run();
            } catch (Exception failure) {
                throw new IllegalStateException("Generation-bound admission test hook failed", failure);
            }
        }
        Config config = GenerationBoundConfigLoader.load(xml, token.getValidatedGeneration());
        return admitAndExecuteAsync(
                config,
                client,
                options,
                task -> registryPublication.whilePublishedForAdmission(active -> {
                    GenerationBoundValidationAdmission.requireAdmissible(
                            token, xml, active, runtimeId);
                    task.pinRegistryGeneration(active);
                }));
    }

    private ScraperSession admitAndExecuteAsync(
            Config config,
            ClientContext client,
            SessionOptions options,
            Consumer<SessionTask> pinUnderPublication) {
        if (config == null) {
            throw new IllegalArgumentException("Config cannot be null");
        }
        Objects.requireNonNull(pinUnderPublication, "pinUnderPublication");

        SessionOptions opts = options != null ? options : SessionOptions.DEFAULT;
        String clientId = client != null ? client.getClientId() : null;
        String sessionId = opts.hasSessionId() ? opts.getSessionId() : UUID.randomUUID().toString();
        ExecutionOwner owner = new ExecutionOwner(runtimeId, sessionId, executionGeneration.incrementAndGet());

        // Construct without publishing. A creation event is observable only after
        // successful admission and registration, and subscriber code stays outside
        // the admission lock.
        ServiceManagedScraperSession session = new ServiceManagedScraperSession(
            sessionId, clientId, config, eventPort, owner);
        if (opts.getExecutionControl() != null) {
            // Bind while PENDING and before admission, lifecycle publication or dispatch.
            session.setExecutionControl(opts.getExecutionControl());
        }
        LedgerExecutionResourceCoordinator resourceCoordinator =
            new LedgerExecutionResourceCoordinator(resourceLedger, owner);
        ChildExecutionAdmission childExecutionAdmission = new ChildExecutionAdmission(owner);
        SessionTask task = new SessionTask(session, opts, resourceCoordinator, childExecutionAdmission);
        resourceCoordinator.setDiagnosticListener(task::recordResourceDiagnostics);
        session.attachCancellationHandler(task::requestCancellation);
        session.attachSuccessCommittedProbe(task::isCompletionCommitted);

        RuntimeException admissionFailure = null;
        boolean registered = false;
        boolean duplicateSessionId = false;
        synchronized (admissionLock) {
            if (shutdown) {
                admissionFailure = new IllegalStateException("Service is shut down");
            } else if (sessionRegistry.getSession(sessionId).isPresent()
                    || executionTasks.containsKey(sessionId)) {
                duplicateSessionId = true;
                admissionFailure = new IllegalStateException(
                    "Session ID is already registered: " + sessionId);
            } else {
                try {
                    pinUnderPublication.accept(task);
                    session.markExecutionQueued();
                    sessionRegistry.register(session);
                    registered = true;
                    executionTasks.put(sessionId, task);
                    pendingSubmissions++;
                } catch (RuntimeException failure) {
                    admissionFailure = failure;
                    // A concurrent external registry registration can race the preflight
                    // lookup. Treat that collision exactly like a service-local duplicate:
                    // reject before publishing any lifecycle event or dispatching work.
                    duplicateSessionId = sessionRegistry.getSession(sessionId).isPresent()
                        || executionTasks.containsKey(sessionId);
                }
            }
        }

        if (duplicateSessionId) {
            throw admissionFailure;
        }

        if (admissionFailure != null) {
            boolean finishBeforeStart = task.rejectBeforeStart();
            if (finishBeforeStart) {
                task.finishBeforeStart();
            }
            session.markFailed(admissionFailure);
            throw admissionFailure;
        }

        try {
            // Admission and registry ownership are now established. Publish exactly
            // once before dispatch; a subscriber may cancel the accepted session.
            session.publishCreatedEvent();

            // Reserve under admissionLock, but call arbitrary executor code outside it.
            // The wrapper resolves the reservation even for direct/CallerRuns executors.
            FutureTask<Void> workerFuture = new FutureTask<>(() -> {
                task.run();
                return null;
            });
            SessionTaskFuture submittedTask = new SessionTaskFuture(workerFuture, task);
            task.attachFuture(submittedTask);
            if (session.getStatus().isTerminal() || task.isCancellationRequested()) {
                boolean finishBeforeStart = task.rejectBeforeStart();
                if (finishBeforeStart) {
                    task.finishBeforeStart();
                }
                task.resolveSubmission();
                return session;
            }
            executorService.execute(submittedTask);
            task.resolveSubmission();
            LOG.info("Accepted session {} for client {}", sessionId, clientId);
            return session;
        } catch (RuntimeException submissionFailure) {
            boolean finishBeforeStart = task.rejectBeforeStart();
            if (registered) {
                sessionRegistry.unregisterIfOwner(session);
            }
            task.resolveSubmission();
            if (finishBeforeStart) {
                task.finishBeforeStart();
            }
            if (!session.getStatus().isTerminal()) {
                session.markFailed(submissionFailure);
            }
            throw new IllegalStateException("Session submission was rejected", submissionFailure);
        } finally {
            task.resolveSubmission();
        }
    }

    /**
     * Package-private seam for deterministic tests of interruption in the
     * detached resource-drain coordinator. Production services leave it empty.
     */
    void beforeResourceDrain() {
        // No-op in production.
    }

    /**
     * Returns the registry publication boundary for deterministic generation-pinning tests.
     *
     * @return service publication handle
     */
    RuntimePluginRegistryGeneration.Publication registryPublicationForTest() {
        return registryPublication;
    }

    /**
     * Installs a one-shot coordination hook for generation-bound admission race tests.
     *
     * @param hook hook or {@code null} to clear
     */
    void setGenerationBoundAdmissionBeforePublishLockHookForTest(
            GenerationBoundAdmissionBeforePublishLockHook hook) {
        generationBoundAdmissionBeforePublishLockHook = hook;
    }

    /**
     * Clears generation-bound admission test hooks.
     */
    void clearGenerationBoundAdmissionTestHooksForTest() {
        generationBoundAdmissionBeforePublishLockHook = null;
    }

    /**
     * Returns the descriptor generation id pinned at admission for {@code sessionId}.
     *
     * @param sessionId accepted session id
     * @return pinned snapshot generation id
     */
    String pinnedRegistryGenerationIdForTest(String sessionId) {
        SessionTask task = executionTasks.get(sessionId);
        if (task == null) {
            throw new IllegalArgumentException("Unknown session: " + sessionId);
        }
        return task.getRegistryGeneration().getSnapshot().generationId();
    }

    /**
     * Returns active {@link ResourceLedger} generation pins for {@code generationId}.
     * Deterministic service pinning tests only.
     *
     * @param generationId dispatch registry generation id
     * @return active pin count
     */
    int activeRegistryGenerationPinCountForTest(
            org.webharvest.runtime.registry.RegistryGenerationId generationId) {
        return resourceLedger.getActiveGenerationPinCount(generationId);
    }

    /**
     * Returns the dispatch {@link org.webharvest.runtime.registry.RegistryGenerationId}
     * pinned at admission for {@code sessionId}.
     *
     * @param sessionId accepted session id
     * @return pinned dispatch generation id
     */
    org.webharvest.runtime.registry.RegistryGenerationId pinnedDispatchRegistryGenerationIdForTest(
            String sessionId) {
        SessionTask task = executionTasks.get(sessionId);
        if (task == null) {
            throw new IllegalArgumentException("Unknown session: " + sessionId);
        }
        return task.getRegistryGeneration().getDispatchGeneration().getGenerationId();
    }

    /** Deterministic tests only. */
    String runtimeIdForTest() {
        return runtimeId;
    }

    /**
     * Exposes ledger pin admission for deterministic generation-retirement tests only.
     *
     * @param owner execution owner
     * @param generationId dispatch registry generation id
     * @return generation pin
     */
    ResourceLedger.GenerationPin pinRegistryGenerationForTest(
            ExecutionOwner owner,
            org.webharvest.runtime.registry.RegistryGenerationId generationId) {
        return resourceLedger.pinGeneration(owner, generationId);
    }

    /**
     * Package-private seam between task-local success commitment and session
     * terminal publication. Deterministic cancel-versus-success tests pause here.
     */
    void afterSuccessCommittedBeforeSessionPublish() {
        // No-op in production.
    }

    /**
     * Package-private seam after a timeout reservation is recorded and before
     * resource abort / worker interrupt. Deterministic timeout-versus-cancel
     * tests pause here.
     */
    void afterTimeoutReservedBeforeTerminalPublish() {
        // No-op in production.
    }

    /**
     * Test seam that invokes the session timeout path without waiting for the
     * scheduler. Returns {@code true} when the task accepted the timeout
     * reservation ({@code timedOut} became true).
     *
     * @param sessionId session whose timeout path should run
     * @return {@code true} when timeout was reserved; {@code false} when the
     *         task was absent, already exited, not started, or success-committed
     */
    boolean invokeTimeoutForTest(String sessionId) {
        SessionTask task = executionTasks.get(sessionId);
        if (task == null) {
            return false;
        }
        task.requestTimeout();
        return task.isTimedOut();
    }

    private void executeSession(SessionTask task) {
        ScraperSessionImpl session = task.session;
        ScheduledFuture<?> timeoutFuture = null;
        ScraperContext context = null;
        ScraperContext.ThreadConfinement contextConfinement = null;
        try {
            if (task.isCancellationRequested()) {
                return;
            }

            ExecutionOwner owner = session.getExecutionOwner();
            ExecutionDeadline deadline = task.options.hasTimeout()
                ? ExecutionDeadline.after(owner, task.options.getTimeout())
                : ExecutionDeadline.unbounded(owner);

            context = new ScraperContext();
            context.setConfig(session.getConfig());
            context.setEventPort(eventPort);
            context.setSession(session);
            context.setExecutionOwner(owner);
            context.setExecutionDeadline(deadline);
            context.setResourceAccess(task.resourceCoordinator.getAccess());
            context.setPluginInvocationBudget(
                SessionPluginInvocationBudget.fromSessionOptions(task.options, session.getMetrics()));
            context.freezeExecutionBindings();
            // Mutable variable frames are single-thread confined. Plugins that need
            // parallel work must capture an ExecutionContextToken and install a distinct
            // child context; the parent mutable frames never cross executor hops.
            contextConfinement = context.confineVariableAccessToCurrentThread();
            // Initial variables must be installed by the owning worker before the
            // session is published as RUNNING or any plugin can execute.
            if (!task.options.getInitialVariables().isEmpty()) {
                context.setLocalVar(task.options.getInitialVariables());
            }

            if (deadline.isBounded()) {
                timeoutFuture = timeoutScheduler.schedule(
                    task::requestTimeout,
                    deadline.remainingNanos(),
                    TimeUnit.NANOSECONDS
                );
            }

            session.markRunning(context);
            if (task.isCancellationRequested() || task.isTimedOut() || deadline.isExpired()
                || Thread.currentThread().isInterrupted()) {
                if (deadline.isExpired() && !task.isTimedOut()) {
                    task.requestTimeout();
                }
                throw new InterruptedException("Session cancellation or deadline reached before scraper entry");
            }

            RuntimePluginFactory sessionFactory =
                task.getRegistryGeneration().createPluginFactory(coreRuntime);
            context.setPluginFactory(sessionFactory);
            try (ActiveExecutionCapture captureBinding = ActiveExecutionCapture.install(
                    owner,
                    deadline,
                    task.resourceCoordinator.getAccess(),
                    task.childExecutionAdmission,
                    session.getConfig(),
                    eventPort,
                    session,
                    sessionFactory)) {
                Scraper scraper = new Scraper(sessionFactory);
                scraper.execute(context);
            }
            // The execution engine has stopped using mutable context state. Release
            // before publishing terminal status so observers can inspect final values.
            contextConfinement.close();
            contextConfinement = null;

            if (task.isTimedOut()) {
                throw new TimeoutException("Session execution exceeded timeout: " + task.options.getTimeout());
            }

            if (!task.completeSuccessfully(deadline)) {
                if (task.isTimedOut()) {
                    throw new TimeoutException("Session execution exceeded timeout: " + task.options.getTimeout());
                }
                return;
            }
            LOG.info("Session {} completed successfully in {}",
                session.getSessionId(), session.getMetrics().getDuration());
        } catch (InterruptedException interrupted) {
            if (contextConfinement != null) {
                contextConfinement.close();
                contextConfinement = null;
            }
            if (task.isTimedOut()) {
                session.markFailed(new TimeoutException(
                    "Session execution exceeded timeout: " + task.options.getTimeout()));
            } else {
                session.markFailed(interrupted);
            }
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            if (contextConfinement != null) {
                contextConfinement.close();
                contextConfinement = null;
            }
            if (task.isTimedOut() && !(failure instanceof TimeoutException)) {
                session.markFailed(new TimeoutException(
                    "Session execution exceeded timeout: " + task.options.getTimeout()));
            } else {
                session.markFailed(failure);
            }
            LOG.error("Session {} failed", session.getSessionId(), failure);
        } finally {
            SessionPluginInvocationBudget.clearThreadLocalAdmissionState();
            if (timeoutFuture != null) {
                timeoutFuture.cancel(false);
            }
            if (contextConfinement != null) {
                // No worker code accesses the context after executeSession returns.
                // Release only now so terminal-state observers cannot race mutable
                // variable-frame operations still in flight.
                contextConfinement.close();
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<ScraperSession> getSession(String sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("Session ID cannot be null");
        }
        return sessionRegistry.getSession(sessionId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ScraperSession> listSessions(String clientId) {
        if (clientId == null) {
            throw new IllegalArgumentException("Client ID cannot be null");
        }
        return sessionRegistry.getSessionsByClientId(clientId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ScraperSession> listAllSessions() {
        return sessionRegistry.getAllSessions();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean cancelSession(String sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("Session ID cannot be null");
        }
        Optional<ScraperSession> session = sessionRegistry.getSession(sessionId);
        return session.map(ScraperSession::cancel).orElse(false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void shutdown() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SHUTDOWN_TIMEOUT_SECONDS);
        List<SessionTask> tasks;
        synchronized (admissionLock) {
            shutdown = true;
            tasks = new ArrayList<>(executionTasks.values());
        }
        shutdownExecutorWhenReady();

        if (hasCurrentTaskThread(tasks)) {
            LOG.info("Shutdown initiated from a session task; finalization is deferred until task cleanup completes");
            return;
        }

        if (!awaitPendingSubmissions(deadline)) {
            logIncompleteShutdown("submission dispatch", tasks);
            throw new IllegalStateException("WebHarvestService shutdown deadline expired with "
                + getPendingSubmissionCount() + " accepted submission(s) not yet dispatched");
        }
        shutdownExecutorWhenReady();
        long shutdownSignalBudget = remainingNanos(deadline);
        if (shutdownSignalBudget == 0
            || !executorShutdownCompleted.await(shutdownSignalBudget, TimeUnit.NANOSECONDS)) {
            logIncompleteShutdown("executor shutdown signal", tasks);
            throw new IllegalStateException("WebHarvestService shutdown signal was not completed "
                + "within " + SHUTDOWN_TIMEOUT_SECONDS + " seconds");
        }

        boolean executorTerminated = executorService.awaitTermination(
            remainingNanos(deadline), TimeUnit.NANOSECONDS);
        boolean taskRunsCompleted = executorTerminated && awaitTaskRunsComplete(tasks, deadline);
        if (!executorTerminated || !taskRunsCompleted) {
            markTasksUnresponsive(tasks, false);
            logIncompleteShutdown("worker exit or resource drain", tasks);
            throw new IllegalStateException("WebHarvestService did not terminate all accepted worker and "
                + "resource-drain paths within " + SHUTDOWN_TIMEOUT_SECONDS + " seconds");
        }

        if (!shutdownResourceAbortExecutor(deadline)) {
            logIncompleteShutdown("resource abort callbacks or runtime resource retirement", tasks);
            throw new IllegalStateException("WebHarvestService resource abort callbacks or runtime resource "
                + "retirement did not complete within " + SHUTDOWN_TIMEOUT_SECONDS + " seconds");
        }
        finalizeTimeoutSchedulerIfQuiescent();
        if (resourceLedger.hasExecutionResourcesAwaitingRetirement()) {
            LOG.warn("WebHarvestService stopped accepting work; runtime resource retirement remains deferred "
                + "because execution-scoped resources are still retained");
        } else {
            LOG.info("WebHarvestService shut down after all accepted tasks and resource-drain paths completed");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void shutdownNow() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        List<SessionTask> tasks;
        synchronized (admissionLock) {
            shutdown = true;
            executorShutdownInitiated = true;
            tasks = new ArrayList<>(executionTasks.values());
        }

        // Request resource abort and worker interruption before publishing cancellation
        // events. EventBus subscribers are synchronous; they must not prevent the
        // executor's forced-shutdown signal from being issued.
        for (SessionTask task : tasks) {
            task.requestKill();
        }

        List<Runnable> neverStarted;
        try {
            neverStarted = executorService.shutdownNow();
        } finally {
            executorShutdownCompleted.countDown();
        }
        for (Runnable pending : neverStarted) {
            for (SessionTask task : tasks) {
                task.markRemovedBeforeStart(pending);
            }
        }
        for (SessionTask task : tasks) {
            if (!task.isCompletionCommitted()) {
                task.session.cancel();
            }
        }

        if (hasCurrentTaskThread(tasks)) {
            LOG.info("shutdownNow initiated from a session task; finalization is deferred "
                + "until task cleanup completes");
            return;
        }

        boolean interrupted = false;
        boolean submissionsSettled = false;
        boolean executorTerminated = false;
        boolean taskRunsCompleted = false;
        boolean abortDispatcherTerminated = false;
        try {
            submissionsSettled = awaitPendingSubmissions(deadline);
            if (submissionsSettled) {
                executorTerminated = executorService.awaitTermination(
                    remainingNanos(deadline), TimeUnit.NANOSECONDS);
                if (executorTerminated) {
                    taskRunsCompleted = awaitTaskRunsComplete(tasks, deadline);
                    if (taskRunsCompleted) {
                        abortDispatcherTerminated = shutdownResourceAbortExecutor(deadline);
                    }
                }
            }
        } catch (InterruptedException interruption) {
            interrupted = true;
        }

        if (!submissionsSettled || !executorTerminated || !taskRunsCompleted) {
            markTasksUnresponsive(tasks, true);
            logIncompleteShutdown(!submissionsSettled ? "submission dispatch"
                : !executorTerminated ? "executor termination" : "worker exit or resource drain", tasks);
        } else if (!abortDispatcherTerminated) {
            logIncompleteShutdown("resource abort callbacks or runtime resource retirement", tasks);
        } else {
            finalizeTimeoutSchedulerIfQuiescent();
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
            LOG.warn("shutdownNow was interrupted; shutdown remains in progress");
        }
    }

    private boolean awaitPendingSubmissions(long deadline) throws InterruptedException {
        synchronized (admissionLock) {
            while (pendingSubmissions > 0) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    return false;
                }
                long millis = TimeUnit.NANOSECONDS.toMillis(remaining);
                int nanos = (int) (remaining - TimeUnit.MILLISECONDS.toNanos(millis));
                admissionLock.wait(millis, nanos);
            }
            return true;
        }
    }

    private int getPendingSubmissionCount() {
        synchronized (admissionLock) {
            return pendingSubmissions;
        }
    }

    private static long remainingNanos(long deadline) {
        return Math.max(0L, deadline - System.nanoTime());
    }

    private boolean awaitTaskRunsComplete(List<SessionTask> tasks, long deadline)
            throws InterruptedException {
        for (SessionTask task : tasks) {
            long remaining = remainingNanos(deadline);
            if (remaining == 0 || !task.awaitTaskCompletion(remaining, TimeUnit.NANOSECONDS)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasCurrentTaskThread(List<SessionTask> tasks) {
        for (SessionTask task : tasks) {
            if (task.isCurrentTaskThread()) {
                return true;
            }
        }
        return false;
    }

    private void markTasksUnresponsive(List<SessionTask> tasks, boolean killRequested) {
        for (SessionTask task : tasks) {
            if (!task.hasWorkerStarted() || task.hasWorkerExited()) {
                continue;
            }
            if (killRequested) {
                task.session.markKillRequested();
            }
            task.session.markExecutionUnresponsive(killRequested);
        }
    }

    private void logIncompleteShutdown(String stage, List<SessionTask> tasks) {
        LOG.warn("WebHarvestService shutdown incomplete at stage {}; pending submissions: {}",
            stage, getPendingSubmissionCount());
        for (SessionTask task : tasks) {
            if (!task.isTaskCompleted()) {
                LOG.warn("Session {} remains in service cleanup (worker exited: {}, execution state: {})",
                    task.session.getSessionId(), task.hasWorkerExited(), task.session.getExecutionState());
            }
        }
    }

    private void shutdownExecutorWhenReady() {
        boolean initiateShutdown = false;
        synchronized (admissionLock) {
            if (shutdown && pendingSubmissions == 0 && !executorShutdownInitiated) {
                executorShutdownInitiated = true;
                initiateShutdown = true;
            }
        }
        if (initiateShutdown) {
            try {
                executorService.shutdown();
            } catch (RuntimeException failure) {
                LOG.error("Supplied executor failed while initiating graceful shutdown", failure);
            } finally {
                executorShutdownCompleted.countDown();
            }
        }
    }

    private boolean shutdownResourceAbortExecutor(long deadline) throws InterruptedException {
        resourceAbortExecutor.shutdown();
        boolean terminated = resourceAbortExecutor.awaitTermination(
            remainingNanos(deadline), TimeUnit.NANOSECONDS);
        if (!terminated) {
            scheduleDeferredRuntimeFinalizationIfQuiescent();
            return false;
        }
        // A session drain may publish a truthful DRAINING/QUARANTINED snapshot
        // when its local budget expires. Do not block shutdown on an unresolved
        // lease or failed provider close: keep runtime dependencies alive and let
        // the daemon finalizer retire them only after the ledger becomes empty.
        CompletableFuture<Boolean> executionRetirement =
            resourceLedger.closeExecutionAdmission().toCompletableFuture();
        if (!executionRetirement.isDone()
            || !Boolean.TRUE.equals(executionRetirement.getNow(Boolean.FALSE))) {
            scheduleDeferredRuntimeFinalizationIfQuiescent();
            return true;
        }
        return retireRuntimeComponents(deadline);
    }

    /**
     * Attempts every runtime retirement action and preserves all failures.
     * A fatal Error remains primary even when a later resource close also fails.
     */
    private boolean retireRuntimeComponents(long deadline) throws InterruptedException {
        Throwable failure = null;
        boolean resourcesCompleted = true;
        CompletableFuture<Void> registrationRetirement =
            registrationLifecycle.closeAsync().toCompletableFuture();
        try {
            long registrationWaitNanos = remainingNanos(deadline);
            if (registrationWaitNanos == 0) {
                throw new TimeoutException("Runtime registration retirement exceeded the shutdown deadline");
            }
            registrationRetirement.get(registrationWaitNanos, TimeUnit.NANOSECONDS);
            runtimeRegistrationFailureType = null;
        } catch (TimeoutException registrationTimeout) {
            LOG.warn("Runtime registration retirement exceeded the shutdown wait budget; "
                + "runtime resources remain retained until registrations are retired");
            registrationRetirement.whenComplete((ignored, registrationFailure) -> {
                if (registrationFailure != null) {
                    runtimeRegistrationFailureType = registrationFailure.getClass().getName();
                }
                startDeferredRuntimeRetirement();
            });
            return false;
        } catch (InterruptedException interruption) {
            registrationRetirement.whenComplete((ignored, registrationFailure) -> {
                if (registrationFailure != null) {
                    runtimeRegistrationFailureType = registrationFailure.getClass().getName();
                }
                startDeferredRuntimeRetirement();
            });
            throw interruption;
        } catch (ExecutionException registrationExecutionFailure) {
            Throwable registrationFailure = registrationExecutionFailure.getCause();
            runtimeRegistrationFailureType = registrationFailure.getClass().getName();
            failure = appendRetirementFailure(failure, registrationFailure);
            LOG.error("Runtime registration retirement failed; dependent runtime resources remain retained",
                registrationFailure);
            rethrowRetirementFailure(failure);
            return false;
        } catch (RuntimeException | Error registrationFailure) {
            runtimeRegistrationFailureType = registrationFailure.getClass().getName();
            failure = appendRetirementFailure(failure, registrationFailure);
            LOG.error("Runtime registration retirement could not be confirmed; "
                + "dependent runtime resources remain retained", registrationFailure);
            rethrowRetirementFailure(failure);
            return false;
        }
        try {
            RuntimeResourceManager.CloseResult result = runtimeResourceManager.close(
                Duration.ofNanos(remainingNanos(deadline)));
            if (!result.isComplete()) {
                LOG.warn("Runtime resource retirement exceeded the shutdown wait budget; "
                    + "close actions remain in progress");
                resourcesCompleted = false;
            }
            if (result.getFailure() != null) {
                failure = appendRetirementFailure(failure, result.getFailure());
            }
        } catch (RuntimeException | Error resourceFailure) {
            failure = appendRetirementFailure(failure, resourceFailure);
        }
        if (coreRuntime != null && coreRuntimeCloseStarted.compareAndSet(false, true)) {
            try {
                // All accepted sessions and their execution-resource leases have
                // retired before this method is reached. CoreRuntime borrows the
                // service EventPort and ResourceManager, so closing it cannot
                // double-close either service-owned collaborator.
                coreRuntime.close();
            } catch (RuntimeException | Error coreRuntimeFailure) {
                failure = appendRetirementFailure(failure, coreRuntimeFailure);
            }
        }
        try {
            finalizeTimeoutSchedulerIfQuiescent();
        } catch (RuntimeException | Error schedulerFailure) {
            failure = appendRetirementFailure(failure, schedulerFailure);
        }
        rethrowRetirementFailure(failure);
        return resourcesCompleted;
    }

    private static Throwable appendRetirementFailure(final Throwable current,
                                                      final Throwable next) {
        if (current == null) {
            return next;
        }
        if (next instanceof Error && !(current instanceof Error)) {
            if (next != current) {
                next.addSuppressed(current);
            }
            return next;
        }
        if (current != next) {
            current.addSuppressed(next);
        }
        return current;
    }

    private static void rethrowRetirementFailure(final Throwable failure) {
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        if (failure instanceof RuntimeException) {
            throw (RuntimeException) failure;
        }
        if (failure != null) {
            throw new IllegalStateException("One or more runtime retirement actions failed", failure);
        }
    }

    private void finalizeTimeoutSchedulerIfQuiescent() {
        synchronized (admissionLock) {
            if (shutdown && pendingSubmissions == 0 && executionTasks.isEmpty()) {
                resourceAbortExecutor.shutdown();
                timeoutScheduler.shutdownNow();
            }
        }
    }

    private static void awaitTerminationUninterruptibly(ExecutorService executor) {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    if (executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS)) {
                        return;
                    }
                } catch (InterruptedException interruption) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Completes runtime retirement when shutdown was initiated by one of its own
     * session workers. Such a worker cannot wait for its own executor to terminate;
     * the finalizer therefore runs on a separate daemon thread after the last task
     * has completed its cleanup and submission admission has settled.
     */
    private void scheduleDeferredRuntimeFinalizationIfQuiescent() {
        boolean startFinalizer = false;
        synchronized (admissionLock) {
            if (shutdown && pendingSubmissions == 0 && executionTasks.isEmpty()
                && executorShutdownCompleted.getCount() == 0
                && deferredFinalizationStarted.compareAndSet(false, true)) {
                startFinalizer = true;
            }
        }
        if (!startFinalizer) {
            return;
        }

        Thread finalizer = new Thread(() -> {
            try {
                // This background thread does not extend the caller's bounded shutdown wait.
                // It must, however, keep waiting: a slow abort callback may outlive the
                // public shutdown deadline, and registrations must remain until it exits.
                awaitTerminationUninterruptibly(executorService);
                resourceAbortExecutor.shutdown();
                awaitTerminationUninterruptibly(resourceAbortExecutor);
                resourceLedger.closeExecutionAdmission().whenComplete((executionResourcesRetired, failure) -> {
                    if (failure != null) {
                        LOG.error("Deferred runtime finalization could not observe execution-resource retirement; "
                            + "runtime-scoped dependencies remain retained", failure);
                    } else if (!Boolean.TRUE.equals(executionResourcesRetired)) {
                        LOG.error("Deferred runtime finalization stopped because an execution-scoped provider close "
                            + "failed; runtime-scoped dependencies remain retained");
                    } else {
                        startDeferredRuntimeRetirement();
                    }
                });
            } catch (RuntimeException | Error failure) {
                LOG.error("Deferred runtime finalization failed; runtime retirement outcome is incomplete", failure);
                if (failure instanceof Error) {
                    throw (Error) failure;
                }
            }
        }, "webharvest-runtime-finalizer-" + runtimeId);
        finalizer.setDaemon(true);
        finalizer.start();
    }

    private void startDeferredRuntimeRetirement() {
        Thread retirement = new Thread(() -> {
            try {
                boolean retired = retireRuntimeComponents(
                    System.nanoTime() + TimeUnit.SECONDS.toNanos(SHUTDOWN_TIMEOUT_SECONDS));
                if (retired) {
                    LOG.info("Deferred WebHarvestService runtime finalization completed after worker-initiated shutdown");
                } else {
                    LOG.error("Deferred runtime finalization exceeded its bounded resource-retirement wait; "
                        + "provider close actions remain in progress");
                }
            } catch (InterruptedException interruption) {
                Thread.currentThread().interrupt();
                LOG.error("Deferred runtime retirement was interrupted; runtime dependencies remain retained",
                    interruption);
            } catch (RuntimeException | Error failure) {
                LOG.error("Deferred runtime retirement failed; runtime dependencies remain retained", failure);
                if (failure instanceof Error) {
                    throw (Error) failure;
                }
            }
        }, "webharvest-runtime-retirement-" + runtimeId);
        retirement.setDaemon(true);
        retirement.start();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RuntimeResourceManager.CloseResult getRuntimeResourceRetirementResult() {
        return runtimeResourceManager.getCloseResult();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RuntimeTerminationReport getTerminationReport() {
        List<RuntimeTerminationReport.SessionSnapshot> sessionSnapshots = new ArrayList<>();
        for (ScraperSession session : sessionRegistry.getAllSessions()) {
            ExecutionTrackedSession execution = session instanceof ExecutionTrackedSession
                ? (ExecutionTrackedSession) session : null;
            ResourceDrainTrackedSession drain = session instanceof ResourceDrainTrackedSession
                ? (ResourceDrainTrackedSession) session : null;
            ExecutionState executionState = execution == null ? null : execution.getExecutionState();
            TerminationDisposition disposition =
                execution == null ? null : execution.getTerminationDisposition();
            sessionSnapshots.add(new RuntimeTerminationReport.SessionSnapshot(
                session.getSessionId(), session.getStatus().name(), execution != null,
                execution == null ? null : execution.getExecutionOwner(),
                executionState == null ? null : executionState.name(),
                disposition == null ? null : disposition.name(),
                executionState == ExecutionState.EXITED,
                drain != null, drain != null && drain.isResourceDrainComplete(),
                execution == null ? java.util.Collections.emptyList() : execution.getResourceDiagnostics()));
        }

        int pending;
        synchronized (admissionLock) {
            pending = pendingSubmissions;
        }
        java.util.concurrent.CompletableFuture<Boolean> retirement =
            resourceLedger.getExecutionResourcesRetirementResult().toCompletableFuture();
        boolean retirementDone = retirement.isDone();
        boolean retirementFailed = false;
        boolean executionResourcesRetired = false;
        if (retirementDone) {
            Boolean outcome = retirement.getNow(Boolean.FALSE);
            executionResourcesRetired = Boolean.TRUE.equals(outcome);
            retirementFailed = !executionResourcesRetired;
        }

        RuntimeResourceManager.CloseResult runtimeClose = runtimeResourceManager.getCloseResult();
        int activeTasks = executionTasks.size();
        boolean executorTerminated = executorService.isTerminated();
        boolean timeoutSchedulerTerminated = timeoutScheduler.isTerminated();
        boolean resourceAbortExecutorTerminated = resourceAbortExecutor.isTerminated();
        int subscriberRegistrations = registrationLifecycle.getSubscriberRegistrationCount();
        int scrapingAwareRegistrations = registrationLifecycle.getScrapingAwareRegistrationCount();
        boolean registrationsCloseRequested = registrationLifecycle.isCloseRequested();
        boolean complete = shutdown && pending == 0 && activeTasks == 0 && executorTerminated
            && timeoutSchedulerTerminated && resourceAbortExecutorTerminated
            && resourceLedger.isExecutionAdmissionClosed() && retirementDone
            && registrationsCloseRequested && subscriberRegistrations == 0
            && scrapingAwareRegistrations == 0 && runtimeClose.isComplete();
        boolean successful = complete && executionResourcesRetired && !retirementFailed
            && runtimeRegistrationFailureType == null && runtimeClose.getFailures().isEmpty();

        return new RuntimeTerminationReport(runtimeId, shutdown, pending, activeTasks, executorTerminated,
            timeoutSchedulerTerminated, resourceAbortExecutorTerminated, sessionSnapshots.size(),
            resourceLedger.isExecutionAdmissionClosed(),
            resourceLedger.getExecutionScopedRegistrationCount(), !retirementDone,
            executionResourcesRetired, retirementFailed, registrationsCloseRequested,
            subscriberRegistrations, scrapingAwareRegistrations, runtimeRegistrationFailureType,
            runtimeClose.isComplete(), runtimeClose.getFailures(), sessionSnapshots, complete, successful);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isShutdown() {
        return shutdown;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Scraper createScraper() {
        RuntimePluginFactory factory =
                registryPublication.captureCurrent().createPluginFactory(coreRuntime);
        return new Scraper(factory);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RegistryGenerationCapabilityIntrospection introspectPublishedRegistryGeneration() {
        return RegistryGenerationCapabilityIntrospection.fromGeneration(
                registryPublication.captureCurrent());
    }

    private ThreadPoolExecutor createResourceAbortExecutor() {
        AtomicInteger sequence = new AtomicInteger();
        return new ThreadPoolExecutor(RESOURCE_ABORT_WORKERS, RESOURCE_ABORT_WORKERS,
            0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(RESOURCE_ABORT_QUEUE_CAPACITY), runnable -> {
                Thread thread = new Thread(runnable,
                    "webharvest-resource-abort-" + sequence.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());
    }

    private static ScheduledThreadPoolExecutor createTimeoutScheduler() {
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1, new TimeoutThreadFactory());
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        scheduler.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        return scheduler;
    }

    /**
     * Public task Future completes only after both the session worker invocation
     * and its owner-resource drain have completed. The executor runs the delegate;
     * callers observe the full task lifecycle through this wrapper.
     */
    private final class SessionTaskFuture implements Runnable, Future<Void> {
        private final FutureTask<Void> workerFuture;
        private final SessionTask task;

        private SessionTaskFuture(FutureTask<Void> workerFuture, SessionTask task) {
            this.workerFuture = workerFuture;
            this.task = task;
        }

        @Override
        public void run() {
            try {
                workerFuture.run();
            } finally {
                task.markWorkerInvocationExited();
            }
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            return workerFuture.cancel(mayInterruptIfRunning);
        }

        @Override
        public boolean isCancelled() {
            return workerFuture.isCancelled();
        }

        @Override
        public boolean isDone() {
            return task.isTaskCompleted();
        }

        @Override
        public Void get() throws InterruptedException, ExecutionException {
            task.taskCompletion.await();
            return resolveResult();
        }

        @Override
        public Void get(long timeout, TimeUnit unit)
                throws InterruptedException, ExecutionException, TimeoutException {
            if (!task.taskCompletion.await(timeout, unit)) {
                throw new TimeoutException("Session task cleanup did not complete before timeout");
            }
            return resolveResult();
        }

        private Void resolveResult() throws InterruptedException, ExecutionException {
            try {
                workerFuture.get();
            } catch (ExecutionException workerFailure) {
                Throwable drainFailure = task.drainFailure;
                if (drainFailure != null && drainFailure != workerFailure.getCause()) {
                    workerFailure.getCause().addSuppressed(drainFailure);
                }
                throw workerFailure;
            }
            if (task.drainFailure != null) {
                throw new ExecutionException(task.drainFailure);
            }
            return null;
        }
    }

    private final class SessionTask implements Runnable {
        private final ServiceManagedScraperSession session;
        private final SessionOptions options;
        private final LedgerExecutionResourceCoordinator resourceCoordinator;
        private final ChildExecutionAdmission childExecutionAdmission;
        private volatile RuntimePluginRegistryGeneration registryGeneration;
        private ResourceLedger.GenerationPin registryGenerationLedgerPin;
        private final AtomicBoolean submissionResolved = new AtomicBoolean();
        private final CountDownLatch taskCompletion = new CountDownLatch(1);
        private final CountDownLatch workerInvocationExited = new CountDownLatch(1);
        private volatile Throwable drainFailure;
        private Future<?> future;
        private ScheduledFuture<?> escalationFuture;
        private Thread worker;
        private Thread cleanupThread;
        private boolean started;
        private boolean cancellationRequested;
        private boolean timedOut;
        /**
         * Written under the task monitor; read by the session cancel probe without
         * acquiring the task monitor so cancel never nests session→task locks.
         */
        private volatile boolean completionCommitted;
        private boolean exited;

        private SessionTask(ServiceManagedScraperSession session, SessionOptions options,
                            LedgerExecutionResourceCoordinator resourceCoordinator,
                            ChildExecutionAdmission childExecutionAdmission) {
            this.session = session;
            this.options = options;
            this.resourceCoordinator = resourceCoordinator;
            this.childExecutionAdmission = childExecutionAdmission;
        }

        private void pinRegistryGeneration(RuntimePluginRegistryGeneration registryGeneration) {
            if (registryGeneration == null) {
                throw new IllegalArgumentException("Registry generation cannot be null");
            }
            if (this.registryGeneration != null) {
                throw new IllegalStateException("Registry generation already pinned for session");
            }
            this.registryGenerationLedgerPin = resourceLedger.pinGeneration(
                session.getExecutionOwner(),
                registryGeneration.getDispatchGeneration().getGenerationId());
            this.registryGeneration = registryGeneration;
        }

        private void releaseRegistryGenerationLedgerPin() {
            ResourceLedger.GenerationPin pin = registryGenerationLedgerPin;
            registryGenerationLedgerPin = null;
            if (pin != null) {
                pin.close();
            }
        }

        private RuntimePluginRegistryGeneration getRegistryGeneration() {
            RuntimePluginRegistryGeneration pinned = registryGeneration;
            if (pinned == null) {
                throw new IllegalStateException(
                    "Registry generation was not captured at session admission");
            }
            return pinned;
        }

        @Override
        public void run() {
            boolean skipExecution;
            synchronized (this) {
                worker = Thread.currentThread();
                if (cancellationRequested || exited) {
                    exited = true;
                    cancelEscalation();
                    skipExecution = true;
                } else {
                    started = true;
                    if (!session.markExecutionStarted()) {
                        exited = true;
                        cancelEscalation();
                        skipExecution = true;
                    } else {
                        skipExecution = false;
                    }
                }
            }

            if (skipExecution) {
                try {
                    session.markExecutionExited();
                } finally {
                    scheduleResourceDrainAfterWorkerInvocation();
                }
                return;
            }

            try {
                executeSession(this);
            } finally {
                synchronized (this) {
                    exited = true;
                    cancelEscalation();
                }
                try {
                    // Publish execution-body exit before handing cleanup to a separate
                    // coordinator. The coordinator waits until this Runnable returns.
                    session.markExecutionExited();
                } finally {
                    scheduleResourceDrainAfterWorkerInvocation();
                }
            }
        }

        private void markWorkerInvocationExited() {
            workerInvocationExited.countDown();
        }

        /**
         * Resource drain must not run on the session worker. The separate cleanup
         * coordinator waits until SessionTask.run() has returned through the
         * executor's submitted wrapper before it begins owner quiescence.
         */
        private void scheduleResourceDrainAfterWorkerInvocation() {
            Thread cleanup = new Thread(() -> {
                boolean interrupted = false;
                while (true) {
                    try {
                        workerInvocationExited.await();
                        break;
                    } catch (InterruptedException interruption) {
                        interrupted = true;
                    }
                }
                try {
                    beforeResourceDrain();
                    drainResources(RESOURCE_DRAIN_BUDGET);
                } catch (RuntimeException | Error failure) {
                    drainFailure = failure;
                } finally {
                    releaseRegistryGenerationLedgerPin();
                    if (interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    completeTaskRun();
                }
            }, "webharvest-session-cleanup-" + session.getSessionId());
            cleanup.setDaemon(true);
            synchronized (this) {
                cleanupThread = cleanup;
            }
            cleanup.start();
        }

        private boolean attachFuture(Future<?> submittedFuture) {
            boolean finishBeforeStart = false;
            boolean cancelRunningFuture = false;
            synchronized (this) {
                future = submittedFuture;
                if (cancellationRequested && !exited) {
                    if (!started) {
                        finishBeforeStart = removeQueuedFutureLocked() && claimBeforeStartExitLocked();
                    } else {
                        cancelRunningFuture = true;
                    }
                }
            }
            if (cancelRunningFuture) {
                submittedFuture.cancel(true);
            }
            return finishBeforeStart;
        }

        private void resolveSubmission() {
            if (submissionResolved.compareAndSet(false, true)) {
                synchronized (admissionLock) {
                    if (pendingSubmissions <= 0) {
                        throw new IllegalStateException("Submission reservation underflow for session "
                            + session.getSessionId());
                    }
                    pendingSubmissions--;
                    admissionLock.notifyAll();
                }
                shutdownExecutorWhenReady();
                finalizeTimeoutSchedulerIfQuiescent();
                scheduleDeferredRuntimeFinalizationIfQuiescent();
            }
        }

        private synchronized boolean isCurrentTaskThread() {
            Thread current = Thread.currentThread();
            return taskCompletion.getCount() > 0
                && ((worker == current && !exited) || cleanupThread == current);
        }

        private synchronized boolean hasWorkerStarted() {
            return started;
        }

        private boolean isCompletionCommitted() {
            return completionCommitted;
        }

        private synchronized boolean hasWorkerExited() {
            return exited;
        }

        private boolean isTaskCompleted() {
            return taskCompletion.getCount() == 0;
        }

        private boolean awaitTaskCompletion(long timeout, TimeUnit unit) throws InterruptedException {
            return taskCompletion.await(timeout, unit);
        }

        private void completeTaskRun() {
            session.markResourceDrainCompleted();
            synchronized (this) {
                worker = null;
                cleanupThread = null;
            }
            // Publish completion only after the task is absent from termination-report accounting.
            executionTasks.remove(session.getSessionId(), this);
            taskCompletion.countDown();
            finalizeTimeoutSchedulerIfQuiescent();
            scheduleDeferredRuntimeFinalizationIfQuiescent();
        }

        private void requestCancellation() {
            boolean startedExecution;
            boolean finishBeforeStart = false;
            synchronized (this) {
                // Ordinary cancel must not interrupt or abort after the worker has
                // already committed successful completion for session publication.
                if (exited || cancellationRequested || completionCommitted) {
                    return;
                }
                cancellationRequested = true;
                session.markGracefulTerminationRequested();
                if (!started && removeQueuedFutureLocked()) {
                    finishBeforeStart = claimBeforeStartExitLocked();
                    startedExecution = false;
                } else {
                    startedExecution = started;
                }
            }

            if (finishBeforeStart) {
                finishBeforeStart();
                return;
            }

            // Abort I/O before interrupting the worker so it cannot exit before
            // resource termination has been requested.
            requestResourceTermination();
            if (startedExecution) {
                synchronized (this) {
                    if (!exited) {
                        session.markExecutionInterruptRequested();
                        if (worker != null) {
                            worker.interrupt();
                        }
                        if (future != null) {
                            future.cancel(true);
                        }
                        scheduleUnresponsiveEscalation();
                    }
                }
            }
        }

        private boolean removeQueuedFutureLocked() {
            if (future instanceof Runnable && executorService instanceof ThreadPoolExecutor) {
                boolean removed = ((ThreadPoolExecutor) executorService).remove((Runnable) future);
                if (removed) {
                    future.cancel(false);
                    return true;
                }
            }
            return false;
        }

        private boolean claimBeforeStartExitLocked() {
            if (started || exited) {
                return false;
            }
            exited = true;
            cancelEscalation();
            return true;
        }

        private void markRemovedBeforeStart(Runnable pending) {
            boolean finishBeforeStart = false;
            synchronized (this) {
                if (future == pending && !started && !exited) {
                    future.cancel(false);
                    finishBeforeStart = claimBeforeStartExitLocked();
                }
            }
            if (finishBeforeStart) {
                finishBeforeStart();
            }
        }

        private void requestKill() {
            boolean startedExecution;
            boolean finishBeforeStart = false;
            synchronized (this) {
                if (exited || completionCommitted) {
                    return;
                }
                cancellationRequested = true;
                session.markKillRequested();
                if (!started && removeQueuedFutureLocked()) {
                    finishBeforeStart = claimBeforeStartExitLocked();
                    startedExecution = false;
                } else {
                    startedExecution = started;
                }
            }

            if (finishBeforeStart) {
                finishBeforeStart();
                return;
            }

            requestResourceTermination();
            if (startedExecution) {
                synchronized (this) {
                    if (!exited) {
                        session.markExecutionInterruptRequested();
                        if (worker != null) {
                            worker.interrupt();
                        }
                        if (future != null) {
                            future.cancel(true);
                        }
                        scheduleUnresponsiveEscalation();
                    }
                }
            }
        }

        private void requestTimeout() {
            synchronized (this) {
                // Timeout must not override a worker that has already reserved
                // successful completion for session publication.
                if (exited || !started || completionCommitted) {
                    return;
                }
                timedOut = true;
                session.markGracefulTerminationRequested();
            }

            afterTimeoutReservedBeforeTerminalPublish();

            // Re-check after the test seam: success may have committed, or the
            // session may already be terminal (e.g. ordinary cancel won).
            synchronized (this) {
                if (exited || completionCommitted || session.getStatus().isTerminal()) {
                    return;
                }
            }

            requestResourceTermination();
            synchronized (this) {
                if (!exited && started && !completionCommitted
                        && !session.getStatus().isTerminal()) {
                    session.markExecutionInterruptRequested();
                    if (worker != null) {
                        worker.interrupt();
                    }
                    scheduleUnresponsiveEscalation();
                }
            }
        }

        private void requestResourceTermination() {
            // Close child-execution admission before resource abort so delayed
            // executor tokens cannot start new child work after termination begins.
            childExecutionAdmission.closeAdmission();
            try {
                resourceCoordinator.requestTermination();
            } catch (RuntimeException | Error failure) {
                // The ledger retains abort failures per resource; cancellation must still proceed.
                LOG.warn("Resource abort request failed for session {}", session.getSessionId(), failure);
            }
        }

        private synchronized boolean isCancellationRequested() {
            return cancellationRequested;
        }

        private synchronized boolean isTimedOut() {
            return timedOut;
        }

        /**
         * Commits successful business completion while holding the same gate
         * used by the timeout callback. A deadline cannot interrupt a worker
         * after success has been committed.
         *
         * <p>The task-local {@code completionCommitted} reservation is published
         * before the session terminal transition. Ordinary {@code cancel()}
         * observes that reservation under the session monitor and yields when
         * success has already been reserved, so session status, terminal events
         * and the worker outcome stay aligned.</p>
         */
        private boolean completeSuccessfully(ExecutionDeadline deadline) {
            synchronized (this) {
                if (deadline.isExpired()) {
                    timedOut = true;
                }
                if (timedOut || cancellationRequested || exited || session.getStatus().isTerminal()) {
                    return false;
                }
                // Commit against the timeout/cancel gate before publishing SessionCompletedEvent.
                completionCommitted = true;
            }

            afterSuccessCommittedBeforeSessionPublish();

            try {
                // EventBus subscribers must not run while the SessionTask monitor is held.
                session.markCompleted();
                return true;
            } catch (IllegalStateException concurrentTermination) {
                if (session.getStatus().isTerminal()) {
                    return false;
                }
                throw concurrentTermination;
            }
        }

        private synchronized void scheduleUnresponsiveEscalation() {
            if (escalationFuture == null && !exited) {
                try {
                    escalationFuture = timeoutScheduler.schedule(() -> {
                        synchronized (SessionTask.this) {
                            if (!exited) {
                                session.markKillRequested();
                                session.markExecutionUnresponsive();
                                session.markKillUnresponsive();
                                if (worker != null) {
                                    worker.interrupt();
                                }
                            }
                        }
                    }, CANCELLATION_GRACE_SECONDS, TimeUnit.SECONDS);
                } catch (RejectedExecutionException ignored) {
                    // Service shutdown will perform the explicit unresponsive check.
                }
            }
        }

        private synchronized void cancelEscalation() {
            if (escalationFuture != null) {
                escalationFuture.cancel(false);
                escalationFuture = null;
            }
        }

        private boolean rejectBeforeStart() {
            boolean finishBeforeStart = false;
            Thread workerToInterrupt = null;
            synchronized (this) {
                cancellationRequested = true;
                if (!started && !exited) {
                    // A custom executor may throw after it has already started the
                    // FutureTask. Claim pre-start exit only when cancellation wins.
                    boolean cancelledBeforeStart = future == null || future.cancel(false);
                    if (cancelledBeforeStart) {
                        finishBeforeStart = claimBeforeStartExitLocked();
                    }
                } else if (!exited) {
                    workerToInterrupt = worker;
                }
            }
            if (workerToInterrupt != null) {
                workerToInterrupt.interrupt();
            }
            return finishBeforeStart;
        }

        private void finishBeforeStart() {
            synchronized (this) {
                cleanupThread = Thread.currentThread();
            }
            try {
                // The executor has confirmed that this task will never be entered.
                session.markExecutionExited();
                drainResources(Duration.ZERO);
            } finally {
                releaseRegistryGenerationLedgerPin();
                completeTaskRun();
            }
        }

        private void drainResources(Duration budget) {
            childExecutionAdmission.closeAdmission();
            try {
                if (!childExecutionAdmission.awaitQuiescence(budget)) {
                    LOG.warn("Child executions remain active for session {} (owner {}, active leases: {})",
                        session.getSessionId(), session.getExecutionOwner(),
                        childExecutionAdmission.getActiveLeaseCount());
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                LOG.warn("Interrupted while waiting for child executions of session {} (owner {})",
                    session.getSessionId(), session.getExecutionOwner(), interrupted);
            }
            try {
                List<LedgerExecutionResourceContext.DrainReport> reports =
                    resourceCoordinator.markOwnerQuiescentAndDrain(budget);
                List<SessionResourceDiagnostic> diagnostics = new ArrayList<>();
                for (LedgerExecutionResourceContext.DrainReport report
                        : reports) {
                    diagnostics.add(toDiagnostic(report));
                    if (report.getState() != ResourceState.CLOSED) {
                        LOG.warn("Resource {} for session {} remains {} (active leases: {}, abort: {})",
                            report.getResourceId(), session.getSessionId(),
                            report.getState(), report.getActiveLeases(), report.getAbortState());
                    }
                    // Abort failure remains operationally relevant even when the
                    // resource's subsequent close succeeds and reaches CLOSED.
                    if (report.getAbortFailure() != null) {
                        LOG.warn("Resource abort failed for {}", report.getResourceId(), report.getAbortFailure());
                    }
                    if (report.getCloseFailure() != null) {
                        LOG.warn("Resource close failed for {}", report.getResourceId(), report.getCloseFailure());
                    }
                }
                recordResourceDiagnostics(reports);
            } catch (LedgerExecutionResourceContext.DrainInterruptedException interrupted) {
                List<SessionResourceDiagnostic> diagnostics = new ArrayList<>();
                for (LedgerExecutionResourceContext.DrainReport report : interrupted.getReports()) {
                    diagnostics.add(toDiagnostic(report));
                }
                diagnostics.add(new SessionResourceDiagnostic("<owner-drain>", "DRAIN_INTERRUPTED", -1,
                    "UNKNOWN", null, null, interrupted.getClass().getName()));
                session.recordResourceDiagnostics(diagnostics);
                Thread.currentThread().interrupt();
                LOG.warn("Interrupted while draining resources for session {} (owner {})",
                    session.getSessionId(), session.getExecutionOwner(), interrupted);
            } catch (RuntimeException | Error drainFailure) {
                session.recordResourceDiagnostics(java.util.Collections.singletonList(
                    new SessionResourceDiagnostic("<owner-drain>", "DRAIN_FAILED", -1,
                        "UNKNOWN", null, null, drainFailure.getClass().getName())));
                // Keep the failure visible with its owner identity and through the
                // service-owned Future, not only in an unread executor Future.
                LOG.error("Fatal resource drain failure for session {} (owner {})",
                    session.getSessionId(), session.getExecutionOwner(), drainFailure);
                throw drainFailure;
            }
        }

        private void recordResourceDiagnostics(
                List<LedgerExecutionResourceContext.DrainReport> reports) {
            List<SessionResourceDiagnostic> diagnostics = new ArrayList<>();
            for (LedgerExecutionResourceContext.DrainReport report : reports) {
                diagnostics.add(toDiagnostic(report));
            }
            session.recordResourceDiagnostics(diagnostics);
        }

        private SessionResourceDiagnostic toDiagnostic(LedgerExecutionResourceContext.DrainReport report) {
            List<SessionResourceDiagnostic.OutstandingLeaseDiagnostic> outstandingLeases = new ArrayList<>();
            for (ResourceLedger.OutstandingLease lease : report.getOutstandingLeases()) {
                outstandingLeases.add(new SessionResourceDiagnostic.OutstandingLeaseDiagnostic(
                    lease.getLeaseId(), lease.getOwner()));
            }
            return new SessionResourceDiagnostic(
                report.getResourceId(),
                report.getState().name(),
                report.getActiveLeases(),
                report.getAbortState() == null ? "UNKNOWN" : report.getAbortState().name(),
                failureType(report.getAbortFailure()),
                failureType(report.getCloseFailure()),
                null,
                outstandingLeases);
        }

        private String failureType(Throwable failure) {
            return failure == null ? null : failure.getClass().getName();
        }
    }

    private static class SessionThreadFactory implements ThreadFactory {
        private final AtomicInteger threadNumber = new AtomicInteger(1);

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable);
            thread.setName("webharvest-session-" + threadNumber.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        }
    }

    private static class TimeoutThreadFactory implements ThreadFactory {
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "webharvest-session-timeouts");
            thread.setDaemon(true);
            return thread;
        }
    }
}
