/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

import org.webharvest.definition.Config;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.execution.ExecutionWorkAccess;
import org.webharvest.runtime.resource.ExecutionResourceAccess;

import com.google.common.eventbus.EventBus;

/**
 * Immutable, inert request to enter a separately confined child execution.
 *
 * <p>Capture snapshots owner identity, the existing owner-bound deadline, narrow
 * host capabilities and optional caller-supplied immutable inputs. Capture does
 * not acquire a child-execution lease and does not keep a runtime or session
 * alive. Admission occurs only when {@link #install()}, {@link #wrap(Runnable)}
 * or an equivalent helper actually starts on a worker thread.</p>
 *
 * <p>The parent mutable {@link ScraperContext} never crosses the executor hop.
 * Child work receives a distinct confined context with no implicit variable
 * inheritance.</p>
 */
public final class ExecutionContextToken {

    private final ExecutionOwner owner;
    private final ExecutionDeadline deadline;
    private final ExecutionResourceAccess resourceAccess;
    private final ExecutionWorkAccess workAccess;
    private final ChildExecutionAdmission admission;
    private final ImmutableExecutionInputs inputs;
    private final Config config;
    private final EventBus eventBus;
    private final ScraperSession session;

    private ExecutionContextToken(final ExecutionOwner owner,
                                  final ExecutionDeadline deadline,
                                  final ExecutionResourceAccess resourceAccess,
                                  final ExecutionWorkAccess workAccess,
                                  final ChildExecutionAdmission admission,
                                  final ImmutableExecutionInputs inputs,
                                  final Config config,
                                  final EventBus eventBus,
                                  final ScraperSession session) {
        this.owner = Objects.requireNonNull(owner, "Owner cannot be null");
        this.deadline = Objects.requireNonNull(deadline, "Deadline cannot be null");
        this.resourceAccess = resourceAccess;
        this.workAccess = workAccess;
        this.admission = Objects.requireNonNull(admission, "Admission cannot be null");
        this.inputs = inputs == null ? ImmutableExecutionInputs.empty() : inputs;
        this.config = config;
        this.eventBus = eventBus;
        this.session = session;
        deadline.requireOwner(owner);
        if (!owner.equals(admission.getOwner())) {
            throw new IllegalArgumentException("Admission owner does not match token owner");
        }
        if (resourceAccess != null && !owner.equals(resourceAccess.getOwner())) {
            throw new IllegalArgumentException("Resource access owner does not match token owner");
        }
        if (workAccess != null && !owner.equals(workAccess.getOwner())) {
            throw new IllegalArgumentException("Work access owner does not match token owner");
        }
    }

    /**
     * Captures an inert token from the worker-local {@link ActiveExecutionCapture}
     * binding using empty inputs.
     *
     * @return inert token; no lease is acquired
     * @throws ChildExecutionAdmissionException when no active capture binding is installed
     */
    public static ExecutionContextToken capture() {
        return capture(ImmutableExecutionInputs.empty());
    }

    /**
     * Captures an inert token from the worker-local {@link ActiveExecutionCapture}
     * binding.
     *
     * @param inputs explicit immutable scalar inputs for the child; never a live parent frame
     * @return inert token; no lease is acquired
     * @throws ChildExecutionAdmissionException when no active capture binding is installed
     */
    public static ExecutionContextToken capture(final ImmutableExecutionInputs inputs) {
        ActiveExecutionCapture active = ActiveExecutionCapture.current();
        if (active == null) {
            throw new ChildExecutionAdmissionException(
                ChildExecutionAdmissionException.Reason.MISSING_ADMISSION,
                null,
                "Async capture requires an active execution capture binding on this worker");
        }
        return new ExecutionContextToken(
            active.getOwner(),
            active.getDeadline(),
            active.getResourceAccess(),
            active.getWorkAccess(),
            active.getAdmission(),
            inputs,
            active.getConfig(),
            active.getEventBus(),
            active.getSession());
    }

    /**
     * Builds an inert token from explicit host capabilities. Intended for plain-Java
     * hosts and deterministic tests that do not hold an active capture binding.
     *
     * @param owner immutable execution owner
     * @param deadline owner-bound monotonic deadline
     * @param resourceAccess optional owner-bound resource facade
     * @param admission per-owner child-execution admission coordinator
     * @param inputs explicit immutable scalar inputs, or {@code null} for empty
     * @return inert token; no lease is acquired
     */
    public static ExecutionContextToken of(final ExecutionOwner owner,
                                           final ExecutionDeadline deadline,
                                           final ExecutionResourceAccess resourceAccess,
                                           final ChildExecutionAdmission admission,
                                           final ImmutableExecutionInputs inputs) {
        return of(owner, deadline, resourceAccess, null, admission, inputs);
    }

    /**
     * Builds an inert token with an optional owner-bound work submission capability.
     *
     * @param owner immutable execution owner
     * @param deadline owner-bound monotonic deadline
     * @param resourceAccess optional owner-bound resource facade
     * @param workAccess optional owner-bound partitioned-work capability
     * @param admission per-owner child-execution admission coordinator
     * @param inputs explicit immutable scalar inputs, or {@code null} for empty
     * @return inert token; no lease is acquired
     */
    public static ExecutionContextToken of(final ExecutionOwner owner,
                                           final ExecutionDeadline deadline,
                                           final ExecutionResourceAccess resourceAccess,
                                           final ExecutionWorkAccess workAccess,
                                           final ChildExecutionAdmission admission,
                                           final ImmutableExecutionInputs inputs) {
        return new ExecutionContextToken(owner, deadline, resourceAccess, workAccess, admission, inputs,
            null, null, null);
    }

    /**
     * Returns the immutable owner captured by this token.
     *
     * @return execution owner
     */
    public ExecutionOwner getOwner() {
        return owner;
    }

    /**
     * Returns the owner-bound deadline reused by the child; never extended.
     *
     * @return execution deadline
     */
    public ExecutionDeadline getDeadline() {
        return deadline;
    }

    /**
     * Returns the optional owner-bound resource facade captured with the token.
     *
     * @return resource access facade, or {@code null}
     */
    public ExecutionResourceAccess getResourceAccess() {
        return resourceAccess;
    }

    /**
     * Returns the optional owner-bound partitioned-work capability captured with the token.
     *
     * @return work access facade, or {@code null}
     */
    public ExecutionWorkAccess getWorkAccess() {
        return workAccess;
    }

    /**
     * Returns the explicit immutable inputs captured for the child.
     *
     * @return immutable input snapshot
     */
    public ImmutableExecutionInputs getInputs() {
        return inputs;
    }

    /**
     * Admits a child execution on the current thread and installs a distinct confined context.
     *
     * @return installed scope that must be closed after physical exit
     * @throws ChildExecutionAdmissionException when admission is closed, the owner is stale,
     *         or the deadline has already expired
     */
    public ChildExecutionScope install() {
        if (deadline.isExpired()) {
            throw new ChildExecutionAdmissionException(
                ChildExecutionAdmissionException.Reason.DEADLINE_EXPIRED,
                owner,
                "Child execution deadline expired before install for " + owner);
        }
        ChildExecutionLease lease = admission.tryAdmit(owner);
        ScraperContext.ThreadConfinement confinement = null;
        ActiveExecutionCapture nestedCapture = null;
        boolean installed = false;
        try {
            ScraperContext child = new ScraperContext();
            if (config != null) {
                child.setConfig(config);
            }
            if (eventBus != null) {
                child.setEventBus(eventBus);
            }
            if (session != null) {
                child.setSession(session);
            }
            child.setExecutionOwner(owner);
            child.setExecutionDeadline(deadline);
            if (resourceAccess != null) {
                child.setResourceAccess(resourceAccess);
            }
            if (workAccess != null) {
                child.setExecutionWorkAccess(workAccess);
            }
            if (config != null && eventBus != null && session != null && resourceAccess != null) {
                child.freezeExecutionBindings();
            }
            confinement = child.confineVariableAccessToCurrentThread();
            nestedCapture = ActiveExecutionCapture.install(
                owner, deadline, resourceAccess, workAccess, admission, config, eventBus, session);
            ChildExecutionScope scope = new ChildExecutionScope(
                lease, child, confinement, nestedCapture);
            scope.applyInputs(inputs);
            ChildExecutionScope.push(scope);
            installed = true;
            return scope;
        } finally {
            if (!installed) {
                if (nestedCapture != null) {
                    try {
                        nestedCapture.close();
                    } catch (RuntimeException | Error ignored) {
                        // Prefer the original install failure.
                    }
                }
                if (confinement != null) {
                    try {
                        confinement.close();
                    } catch (RuntimeException | Error ignored) {
                        // Prefer the original install failure.
                    }
                }
                lease.close();
            }
        }
    }

    /**
     * Wraps a runnable so admission/install occur only when the task actually starts.
     * Scope and lease are always released in {@code finally}.
     *
     * @param runnable work to run inside an installed child scope
     * @return wrapper that installs on start and releases on exit
     */
    public Runnable wrap(final Runnable runnable) {
        Objects.requireNonNull(runnable, "Runnable cannot be null");
        return () -> {
            try (ChildExecutionScope scope = install()) {
                runnable.run();
            }
        };
    }

    /**
     * Wraps a callable so admission/install occur only when the task actually starts.
     * Scope and lease are always released in {@code finally}.
     *
     * @param <V> result type
     * @param callable work to run inside an installed child scope
     * @return wrapper that installs on start and releases on exit
     */
    public <V> Callable<V> wrap(final Callable<V> callable) {
        Objects.requireNonNull(callable, "Callable cannot be null");
        return () -> {
            try (ChildExecutionScope scope = install()) {
                return callable.call();
            }
        };
    }

    /**
     * Installs a child scope and invokes {@code action} with it. Preferred over
     * {@link #wrap(Runnable)} when the caller needs the child context explicitly.
     *
     * @param action callback receiving the installed child scope
     */
    public void run(final Consumer<ChildExecutionScope> action) {
        Objects.requireNonNull(action, "Action cannot be null");
        try (ChildExecutionScope scope = install()) {
            action.accept(scope);
        }
    }

    /**
     * Installs a child scope and returns the result of {@code action}. Preferred when
     * the caller needs the child context explicitly.
     *
     * @param <V> result type
     * @param action callback receiving the installed child scope
     * @return callback result
     */
    public <V> V call(final Function<ChildExecutionScope, V> action) {
        Objects.requireNonNull(action, "Action cannot be null");
        try (ChildExecutionScope scope = install()) {
            return action.apply(scope);
        }
    }
}
