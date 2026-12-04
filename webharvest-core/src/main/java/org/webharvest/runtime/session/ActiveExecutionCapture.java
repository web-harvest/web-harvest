/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

import org.webharvest.definition.Config;
import org.webharvest.runtime.execution.ExecutionWorkAccess;
import org.webharvest.runtime.resource.ExecutionResourceAccess;

import com.google.common.eventbus.EventBus;

/**
 * Worker-local binding of the host capabilities needed to capture an inert
 * {@link ExecutionContextToken}.
 *
 * <p>Service-managed session workers install this binding before plugin code
 * runs. Capture reads the binding instead of mutating {@code ScraperContext}
 * public API. The binding is a LIFO stack so nested child installs can push
 * their own capture environment without inheriting mutable parent frames.</p>
 */
public final class ActiveExecutionCapture implements AutoCloseable {

    private static final ThreadLocal<Deque<ActiveExecutionCapture>> CURRENT = new ThreadLocal<>();

    private final ExecutionOwner owner;
    private final ExecutionDeadline deadline;
    private final ExecutionResourceAccess resourceAccess;
    private final ExecutionWorkAccess workAccess;
    private final ChildExecutionAdmission admission;
    private final Config config;
    private final EventBus eventBus;
    private final ScraperSession session;
    private final Thread ownerThread;
    private boolean closed;

    private ActiveExecutionCapture(final ExecutionOwner owner,
                                   final ExecutionDeadline deadline,
                                   final ExecutionResourceAccess resourceAccess,
                                   final ExecutionWorkAccess workAccess,
                                   final ChildExecutionAdmission admission,
                                   final Config config,
                                   final EventBus eventBus,
                                   final ScraperSession session) {
        this.owner = Objects.requireNonNull(owner, "Owner cannot be null");
        this.deadline = Objects.requireNonNull(deadline, "Deadline cannot be null");
        this.resourceAccess = resourceAccess;
        this.workAccess = workAccess;
        this.admission = Objects.requireNonNull(admission, "Admission cannot be null");
        this.config = config;
        this.eventBus = eventBus;
        this.session = session;
        this.ownerThread = Thread.currentThread();
        deadline.requireOwner(owner);
        if (!owner.equals(admission.getOwner())) {
            throw new IllegalArgumentException("Admission owner does not match capture owner");
        }
        if (resourceAccess != null && !owner.equals(resourceAccess.getOwner())) {
            throw new IllegalArgumentException("Resource access owner does not match capture owner");
        }
        if (workAccess != null && !owner.equals(workAccess.getOwner())) {
            throw new IllegalArgumentException("Work access owner does not match capture owner");
        }
    }

    /**
     * Installs a capture binding on the current worker thread.
     *
     * @param owner immutable execution owner
     * @param deadline owner-bound monotonic deadline
     * @param resourceAccess optional owner-bound resource facade
     * @param admission per-owner child-execution admission coordinator
     * @param config optional configuration snapshot for child contexts
     * @param eventBus optional event bus for child contexts
     * @param session optional session for child contexts
     * @return installed binding that must be closed on the same thread
     */
    public static ActiveExecutionCapture install(final ExecutionOwner owner,
                                                 final ExecutionDeadline deadline,
                                                 final ExecutionResourceAccess resourceAccess,
                                                 final ChildExecutionAdmission admission,
                                                 final Config config,
                                                 final EventBus eventBus,
                                                 final ScraperSession session) {
        return install(owner, deadline, resourceAccess, null, admission, config, eventBus, session);
    }

    /**
     * Installs a capture binding with optional partitioned-work access.
     *
     * @param owner immutable execution owner
     * @param deadline owner-bound monotonic deadline
     * @param resourceAccess optional owner-bound resource facade
     * @param workAccess optional owner-bound partitioned-work capability
     * @param admission per-owner child-execution admission coordinator
     * @param config optional configuration snapshot for child contexts
     * @param eventBus optional event bus for child contexts
     * @param session optional session for child contexts
     * @return installed binding that must be closed on the same thread
     */
    public static ActiveExecutionCapture install(final ExecutionOwner owner,
                                                 final ExecutionDeadline deadline,
                                                 final ExecutionResourceAccess resourceAccess,
                                                 final ExecutionWorkAccess workAccess,
                                                 final ChildExecutionAdmission admission,
                                                 final Config config,
                                                 final EventBus eventBus,
                                                 final ScraperSession session) {
        ActiveExecutionCapture binding = new ActiveExecutionCapture(
            owner, deadline, resourceAccess, workAccess, admission, config, eventBus, session);
        Deque<ActiveExecutionCapture> stack = CURRENT.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            CURRENT.set(stack);
        }
        stack.push(binding);
        return binding;
    }

    /**
     * Returns the innermost capture binding on the current worker, if any.
     *
     * @return active binding, or {@code null} when none is installed
     */
    public static ActiveExecutionCapture current() {
        Deque<ActiveExecutionCapture> stack = CURRENT.get();
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.peek();
    }

    /**
     * Returns the immutable owner exposed to async capture.
     *
     * @return execution owner
     */
    public ExecutionOwner getOwner() {
        return owner;
    }

    /**
     * Returns the owner-bound deadline reused by child work.
     *
     * @return execution deadline
     */
    public ExecutionDeadline getDeadline() {
        return deadline;
    }

    /**
     * Returns the optional owner-bound resource facade.
     *
     * @return resource access facade, or {@code null}
     */
    public ExecutionResourceAccess getResourceAccess() {
        return resourceAccess;
    }

    /**
     * Returns the optional partitioned-work capability captured for child contexts.
     *
     * @return work access facade, or {@code null}
     */
    public ExecutionWorkAccess getWorkAccess() {
        return workAccess;
    }

    /**
     * Returns the child-execution admission coordinator.
     *
     * @return admission coordinator
     */
    public ChildExecutionAdmission getAdmission() {
        return admission;
    }

    /**
     * Returns the optional configuration captured for child contexts.
     *
     * @return configuration, or {@code null}
     */
    public Config getConfig() {
        return config;
    }

    /**
     * Returns the optional EventBus captured for child contexts.
     *
     * @return event bus, or {@code null}
     */
    public EventBus getEventBus() {
        return eventBus;
    }

    /**
     * Returns the optional session captured for child contexts.
     *
     * @return scraper session, or {@code null}
     */
    public ScraperSession getSession() {
        return session;
    }

    /**
     * Removes this binding from the current worker. Must close in LIFO order on
     * the installing thread.
     *
     * @throws IllegalStateException when closed off-thread or out of LIFO order
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        if (Thread.currentThread() != ownerThread) {
            throw new IllegalStateException("Active execution capture must close on its installing thread");
        }
        Deque<ActiveExecutionCapture> stack = CURRENT.get();
        if (stack == null || stack.isEmpty() || stack.peek() != this) {
            throw new IllegalStateException("Active execution captures must close in LIFO order");
        }
        stack.pop();
        if (stack.isEmpty()) {
            CURRENT.remove();
        }
        closed = true;
    }
}
