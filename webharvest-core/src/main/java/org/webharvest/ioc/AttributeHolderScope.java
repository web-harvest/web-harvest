/*
 Copyright (c) 2006-2012 the original author or authors.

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

package org.webharvest.ioc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Stack;

import com.google.inject.Key;
import com.google.inject.OutOfScopeException;
import com.google.inject.Provider;
import com.google.inject.Scope;

/**
 * A {@code Scope} that uses an {@link AttributeHolder} as the backing store for
 * its scoped objects. Nested scopes are separated from each other.
 *
 * <p>A captured snapshot copies the current holder stack, not the holders or
 * their attributes. Installing it on another thread therefore propagates the
 * Guice scope identity only; it does not make mutable objects stored in a
 * holder safe for concurrent use. In particular, this class does not propagate
 * {@code ScraperContext} variable frames.</p>
 *
 * Based on work by Matthias Treydte (waldheinz at gmail.com).
 *
 * @param <AHT> attribute-holder type used as the backing store for scoped objects
 * @author Robert Bala
 * @author Piotr Dyraga
 * @since 2.1.0-SNAPSHOT
 * @version %I%, %G%
 */
public class AttributeHolderScope<AHT extends AttributeHolder>
        implements Scope, Provider<AHT> {

    private final ThreadLocal<Stack<AHT>> holder = new ThreadLocal<Stack<AHT>>();
    private final ThreadLocal<Stack<ScopeInstallation>> installations =
            new ThreadLocal<Stack<ScopeInstallation>>();

    /**
     * Immutable, reusable description of the current nested scope path.
     *
     * <p>The snapshot owns an unmodifiable copy of the holder list, but retains
     * each holder instance by reference. It can therefore be installed more
     * than once, including on different threads, without copying the attributes
     * stored in those holders. The snapshot is bound to the scope instance that
     * created it.</p>
     */
    public final class ScopeSnapshot {
        private final AttributeHolderScope<AHT> owner = AttributeHolderScope.this;
        private final List<AHT> holders;

        private ScopeSnapshot(List<AHT> holders) {
            this.holders = Collections.unmodifiableList(new ArrayList<AHT>(holders));
        }

        /**
         * Returns the number of nested holders captured by this snapshot.
         *
         * @return the captured scope depth
         */
        public int size() {
            return holders.size();
        }
    }

    /**
     * Captures the current scope path for explicit installation around work
     * submitted to another thread. The snapshot does not capture thread locals
     * other than this scope and does not copy holder state.
     *
     * @return an immutable snapshot of the current nested holder path
     * @throws OutOfScopeException if the current thread is not in this scope
     */
    public final ScopeSnapshot capture() {
        assertInScope();
        return new ScopeSnapshot(holder.get());
    }

    /**
     * Installs a previously captured scope path on the current thread.
     * A new holder stack is created for the installation, while the holder
     * instances in that stack remain shared with the snapshot and its source
     * scope. Installation is nest-safe and must be closed in LIFO order on the
     * same thread. Any scope that was already active on the worker is restored.
     * This does not propagate other thread-local state, including
     * {@code ScraperContext} variable frames.
     *
     * @param snapshot non-empty snapshot captured by this scope instance
     * @return a handle that restores the worker's previous scope when closed
     * @throws IllegalArgumentException if the snapshot is null, empty, or belongs to another scope
     */
    public final ScopeInstallation install(ScopeSnapshot snapshot) {
        if (snapshot == null || snapshot.owner != this || snapshot.holders.isEmpty()) {
            throw new IllegalArgumentException("A non-empty scope snapshot is required");
        }
        Stack<AHT> previous = holder.get();
        Stack<AHT> installed = new Stack<AHT>();
        installed.addAll(snapshot.holders);
        holder.set(installed);
        ScopeInstallation installation =
                new ScopeInstallation(Thread.currentThread(), previous, installed);
        Stack<ScopeInstallation> active = installations.get();
        if (active == null) {
            active = new Stack<ScopeInstallation>();
            installations.set(active);
        }
        active.push(installation);
        return installation;
    }

    /**
     * A thread-bound installation handle that restores the previous worker scope.
     * Closing is idempotent and must occur on the installing thread in LIFO
     * order. A successful close restores the previous worker scope, or removes
     * the scope thread-local when no previous scope existed.
     */
    public final class ScopeInstallation implements AutoCloseable {
        private final Thread installingThread;
        private final Stack<AHT> previous;
        private final Stack<AHT> installed;
        private boolean closed;

        private ScopeInstallation(Thread installingThread, Stack<AHT> previous,
                Stack<AHT> installed) {
            this.installingThread = installingThread;
            this.previous = previous;
            this.installed = installed;
        }

        /**
         * Restores the scope that was active on this thread before installation.
         * A handle that has already closed has no further effect. If the installed
         * holder stack was replaced, the previous stack is still restored before
         * the replacement is reported as an error.
         *
         * @throws IllegalStateException if called from another thread, closed out
         *         of LIFO order, or if a different non-null stack replaced the installed stack
         */
        @Override
        public void close() {
            if (closed) {
                return;
            }
            if (Thread.currentThread() != installingThread) {
                throw new IllegalStateException("Scope installation must be closed by its installing thread");
            }
            Stack<ScopeInstallation> active = installations.get();
            if (active == null || active.isEmpty() || active.peek() != this) {
                throw new IllegalStateException("Scope installations must be closed in LIFO order");
            }
            Stack<AHT> current = holder.get();
            boolean replaced = current != installed && current != null;
            active.pop();
            if (active.isEmpty()) {
                installations.remove();
            }
            if (previous == null) {
                holder.remove();
            } else {
                holder.set(previous);
            }
            closed = true;
            if (replaced) {
                throw new IllegalStateException("The installed scope stack was replaced before close");
            }
        }
    }

    /**
     * Lets the current {@code Thread} enter this {@code Scope}.
     *
     * @param holder the {@link AttributeHolder} instance for the {@code Scope}
     * @throws IllegalArgumentException if {@code holder} is {@code null}
     */
    public void enter(final AHT holder) {
        if (holder == null) {
            throw new IllegalArgumentException();
        }

        Stack<AHT> current = this.holder.get();
        if (current == null) {
            current = new Stack<AHT>();
            this.holder.set(current);
        }
        current.add(holder);
    }

    /**
     * Lets the current {@code Thread} leave this {@code Scope}.
     *
     * @throws OutOfScopeException if the current thread is not in this scope
     */
    public void exit() throws OutOfScopeException {
        assertInScope();
        Stack<AHT> current = this.holder.get();
        current.pop();
        if (current.isEmpty()) {
            this.holder.remove();
        }
    }

    /**
     * {@inheritDoc}
     *
     * @return the current scope's holder
     * @throws OutOfScopeException if the current thread is not in this scope
     */
    @Override
    public AHT get() throws OutOfScopeException {
        assertInScope();
        return this.holder.get().peek();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final <T> Provider<T> scope(
            final Key<T> key, final Provider<T> outer) {

        return new Provider<T>() {

            @Override
            public T get() {
                assertInScope();

                final AttributeHolder ah = holder.get().peek();

                synchronized (ah.getAttributeLock()) {
                    T current = (T) ah.getAttribute(key);

                    if ((current == null) && !ah.hasAttribute(key)) {
                        current = outer.get();
                        ah.putAttribute(key, current);
                    }

                    return current;
                }
            }

            @Override
            public String toString() {
                return "Provider [scope=" + //NOI18N
                        AttributeHolderScope.this.getClass().getSimpleName() +
                        ", outer=" + outer.toString() + "]"; //NOI18N
            }

        };
    }

    private void assertInScope() throws OutOfScopeException {
        Stack<AHT> current = holder.get();
        if (current == null || current.isEmpty()) {
            throw new OutOfScopeException("not in "
                    + getClass().getSimpleName()); //NOI18N
        }
    }

}
