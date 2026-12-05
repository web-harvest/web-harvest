/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

import org.webharvest.definition.Config;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimePluginFactory;
import org.webharvest.runtime.resource.ExecutionResourceAccess;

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
    private final ChildExecutionAdmission admission;
    private final Config config;
    private final RuntimeEventPort eventPort;
    private final ScraperSession session;
    private final RuntimePluginFactory pluginFactory;
    private final Thread ownerThread;
    private boolean closed;

    private ActiveExecutionCapture(ExecutionOwner owner,
                                   ExecutionDeadline deadline,
                                   ExecutionResourceAccess resourceAccess,
                                   ChildExecutionAdmission admission,
                                   Config config,
                                   RuntimeEventPort eventPort,
                                   ScraperSession session,
                                   RuntimePluginFactory pluginFactory) {
        this.owner = Objects.requireNonNull(owner, "Owner cannot be null");
        this.deadline = Objects.requireNonNull(deadline, "Deadline cannot be null");
        this.resourceAccess = resourceAccess;
        this.admission = Objects.requireNonNull(admission, "Admission cannot be null");
        this.config = config;
        this.eventPort = eventPort;
        this.session = session;
        this.pluginFactory = pluginFactory;
        this.ownerThread = Thread.currentThread();
        deadline.requireOwner(owner);
        if (!owner.equals(admission.getOwner())) {
            throw new IllegalArgumentException("Admission owner does not match capture owner");
        }
        if (resourceAccess != null && !owner.equals(resourceAccess.getOwner())) {
            throw new IllegalArgumentException("Resource access owner does not match capture owner");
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
     * @param eventPort optional event port for child contexts
     * @param session optional session for child contexts
     * @return installed binding that must be closed on the same thread
     */
    public static ActiveExecutionCapture install(ExecutionOwner owner,
                                                 ExecutionDeadline deadline,
                                                 ExecutionResourceAccess resourceAccess,
                                                 ChildExecutionAdmission admission,
                                                 Config config,
                                                 RuntimeEventPort eventPort,
                                                 ScraperSession session) {
        return install(owner, deadline, resourceAccess, admission, config, eventPort, session, null);
    }

    /**
     * Installs a capture binding that also propagates a runtime-owned plugin factory.
     *
     * @param owner immutable execution owner
     * @param deadline owner-bound monotonic deadline
     * @param resourceAccess optional owner-bound resource facade
     * @param admission per-owner child-execution admission coordinator
     * @param config optional configuration snapshot for child contexts
     * @param eventPort optional event port for child contexts
     * @param session optional session for child contexts
     * @param pluginFactory optional runtime-owned factory for child contexts
     * @return installed binding that must be closed on the same thread
     */
    public static ActiveExecutionCapture install(ExecutionOwner owner,
                                                 ExecutionDeadline deadline,
                                                 ExecutionResourceAccess resourceAccess,
                                                 ChildExecutionAdmission admission,
                                                 Config config,
                                                 RuntimeEventPort eventPort,
                                                 ScraperSession session,
                                                 RuntimePluginFactory pluginFactory) {
        ActiveExecutionCapture binding = new ActiveExecutionCapture(
            owner, deadline, resourceAccess, admission, config, eventPort, session, pluginFactory);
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
     * Returns the optional event port captured for child contexts.
     *
     * @return event port, or {@code null}
     */
    public RuntimeEventPort getEventPort() {
        return eventPort;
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
     * Returns the optional runtime-owned plugin factory captured for child contexts.
     *
     * @return plugin factory, or {@code null} on the legacy path
     */
    public RuntimePluginFactory getPluginFactory() {
        return pluginFactory;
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
