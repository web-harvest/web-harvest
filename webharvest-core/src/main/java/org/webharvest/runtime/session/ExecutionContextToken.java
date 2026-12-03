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
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;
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
    private final ChildExecutionAdmission admission;
    private final ImmutableExecutionInputs inputs;
    private final Config config;
    private final EventBus eventBus;
    private final ScraperSession session;

    private ExecutionContextToken(ExecutionOwner owner,
                                  ExecutionDeadline deadline,
                                  ExecutionResourceAccess resourceAccess,
                                  ChildExecutionAdmission admission,
                                  ImmutableExecutionInputs inputs,
                                  Config config,
                                  EventBus eventBus,
                                  ScraperSession session) {
        this.owner = Objects.requireNonNull(owner, "Owner cannot be null");
        this.deadline = Objects.requireNonNull(deadline, "Deadline cannot be null");
        this.resourceAccess = resourceAccess;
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
    }

    /**
     * Captures an inert token from a published service-managed context using empty inputs.
     *
     * @param context published execution context
     * @return inert token; no lease is acquired
     */
    public static ExecutionContextToken capture(DynamicScopeContext context) {
        return capture(context, ImmutableExecutionInputs.empty());
    }

    /**
     * Captures an inert token from a published service-managed context.
     *
     * @param context published execution context
     * @param inputs explicit immutable scalar inputs for the child; never a live parent frame
     * @return inert token; no lease is acquired
     */
    public static ExecutionContextToken capture(DynamicScopeContext context, ImmutableExecutionInputs inputs) {
        Objects.requireNonNull(context, "Context cannot be null");
        ExecutionOwner owner = context.getExecutionOwner();
        ExecutionDeadline deadline = context.getExecutionDeadline();
        ChildExecutionAdmission admission = context.getChildExecutionAdmission();
        if (owner == null || deadline == null) {
            throw new IllegalStateException("Async capture requires an owner-bound execution context");
        }
        if (admission == null) {
            throw new ChildExecutionAdmissionException(
                ChildExecutionAdmissionException.Reason.MISSING_ADMISSION,
                owner,
                "Async capture requires a bound child-execution admission coordinator");
        }
        return new ExecutionContextToken(
            owner,
            deadline,
            context.getResourceAccess(),
            admission,
            inputs,
            context.getConfig(),
            context.getEventBus(),
            context.getSession());
    }

    /**
     * Builds an inert token from explicit host capabilities. Intended for plain-Java
     * hosts and deterministic tests that do not hold a published {@link ScraperContext}.
     */
    public static ExecutionContextToken of(ExecutionOwner owner,
                                           ExecutionDeadline deadline,
                                           ExecutionResourceAccess resourceAccess,
                                           ChildExecutionAdmission admission,
                                           ImmutableExecutionInputs inputs) {
        return new ExecutionContextToken(owner, deadline, resourceAccess, admission, inputs,
            null, null, null);
    }

    /** Returns the immutable owner captured by this token. */
    public ExecutionOwner getOwner() {
        return owner;
    }

    /** Returns the owner-bound deadline reused by the child; never extended. */
    public ExecutionDeadline getDeadline() {
        return deadline;
    }

    /** Returns the optional owner-bound resource facade captured with the token. */
    public ExecutionResourceAccess getResourceAccess() {
        return resourceAccess;
    }

    /** Returns the explicit immutable inputs captured for the child. */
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
        ChildExecutionScope scope = null;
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
            child.setChildExecutionAdmission(admission);
            // Child contexts reuse captured owner identity and may intentionally omit
            // Config/EventBus/session/resource when the host token did not carry them.
            child.freezeChildExecutionBindings();
            confinement = child.confineVariableAccessToCurrentThread();
            scope = new ChildExecutionScope(lease, child, confinement);
            scope.applyInputs(inputs);
            ChildExecutionScope.push(scope);
            installed = true;
            return scope;
        } finally {
            if (!installed) {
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
     */
    public Runnable wrap(Runnable runnable) {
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
     */
    public <V> Callable<V> wrap(Callable<V> callable) {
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
     */
    public void run(Consumer<ChildExecutionScope> action) {
        Objects.requireNonNull(action, "Action cannot be null");
        try (ChildExecutionScope scope = install()) {
            action.accept(scope);
        }
    }

    /**
     * Installs a child scope and returns the result of {@code action}. Preferred when
     * the caller needs the child context explicitly.
     */
    public <V> V call(Function<ChildExecutionScope, V> action) {
        Objects.requireNonNull(action, "Action cannot be null");
        try (ChildExecutionScope scope = install()) {
            return action.apply(scope);
        }
    }
}
