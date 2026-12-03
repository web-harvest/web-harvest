/*
 Copyright (c) 2006-2026 the original author or authors.
 All rights reserved.
 */
package org.webharvest.runtime.session;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Objects;

import org.webharvest.runtime.ScraperContext;

/**
 * Installed child-execution scope on one worker thread.
 *
 * <p>The scope owns a distinct confined {@link ScraperContext}. It does not
 * inherit mutable parent variable frames. Closing the scope releases confinement
 * and the child-execution lease exactly once on the installing thread.</p>
 */
public final class ChildExecutionScope implements AutoCloseable {

    private static final ThreadLocal<Deque<ChildExecutionScope>> INSTALLED = new ThreadLocal<>();

    private final ChildExecutionLease lease;
    private final ScraperContext context;
    private final ScraperContext.ThreadConfinement confinement;
    private final ActiveExecutionCapture captureBinding;
    private final Thread ownerThread;
    private boolean closed;

    ChildExecutionScope(ChildExecutionLease lease,
                        ScraperContext context,
                        ScraperContext.ThreadConfinement confinement,
                        ActiveExecutionCapture captureBinding) {
        this.lease = Objects.requireNonNull(lease, "Lease cannot be null");
        this.context = Objects.requireNonNull(context, "Context cannot be null");
        this.confinement = Objects.requireNonNull(confinement, "Confinement cannot be null");
        this.captureBinding = Objects.requireNonNull(captureBinding, "Capture binding cannot be null");
        this.ownerThread = Thread.currentThread();
    }

    static ChildExecutionScope push(ChildExecutionScope scope) {
        Deque<ChildExecutionScope> stack = INSTALLED.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            INSTALLED.set(stack);
        }
        stack.push(scope);
        return scope;
    }

    /**
     * Returns the innermost child scope installed on the current worker, if any.
     *
     * @return installed scope, or {@code null} when none is active
     */
    public static ChildExecutionScope current() {
        Deque<ChildExecutionScope> stack = INSTALLED.get();
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.peek();
    }

    /**
     * Returns the admission lease held until physical exit.
     *
     * @return child execution lease released when this scope closes
     */
    public ChildExecutionLease getLease() {
        return lease;
    }

    /**
     * Returns the distinct confined child context. The parent mutable
     * {@code ScraperContext} is never exposed through this scope.
     *
     * @return confined child scraper context
     */
    public ScraperContext getContext() {
        return context;
    }

    /** Seeds the confined child context with the captured immutable inputs. */
    void applyInputs(ImmutableExecutionInputs inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Object> entry : inputs.asMap().entrySet()) {
            context.setLocalVar(entry.getKey(), entry.getValue());
        }
    }

    /**
     * Releases confinement and the child lease on the installing thread.
     * Idempotent.
     *
     * @throws IllegalStateException when closed off-thread or out of LIFO order
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        if (Thread.currentThread() != ownerThread) {
            throw new IllegalStateException("Child execution scope must close on its installing thread");
        }
        Deque<ChildExecutionScope> stack = INSTALLED.get();
        if (stack == null || stack.isEmpty() || stack.peek() != this) {
            throw new IllegalStateException("Child execution scopes must close in LIFO order");
        }
        stack.pop();
        if (stack.isEmpty()) {
            INSTALLED.remove();
        }
        try {
            captureBinding.close();
        } finally {
            try {
                confinement.close();
            } finally {
                closed = true;
                lease.close();
            }
        }
    }
}
