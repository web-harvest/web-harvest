/*
 Copyright (c) 2006-2026 the original author or authors.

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
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.runtime.composition.RuntimeEventListener;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventSubscription;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

/**
 * Optional Guava {@link EventBus} adapter for {@link RuntimeEventPort}.
 *
 * <p>Core context and composition contracts remain Guava-free. Hosts that already
 * own an {@link EventBus} supply it explicitly to this adapter. Publication
 * forwards to {@link EventBus#post(Object)}. Each {@link #subscribe(Class,
 * RuntimeEventListener)} call registers one Guava subscriber that filters by
 * assignable type and isolates listener failures so remaining listeners still
 * receive the same event. Bridge subscribers allow concurrent delivery so
 * independent publishers are not globally serialized by Guava's default
 * per-subscriber lock.</p>
 *
 * <p><strong>Ownership:</strong></p>
 * <ul>
 *   <li>{@link #borrow(EventBus)} — host-owned shared bus. {@link #close()}
 *       cancels only this adapter's subscriptions and rejects further port use.
 *       The underlying {@link EventBus} remains usable for host Guava
 *       registrations and posts.</li>
 *   <li>{@link #own(EventBus)} — adapter-exclusive view of a bus created for one
 *       runtime. {@link #close()} cancels adapter subscriptions and rejects further
 *       port use. Guava {@link EventBus} has no close operation; callers must not
 *       treat port close as destruction of an independently shared host bus.</li>
 * </ul>
 */
public final class GuavaEventBusRuntimeEventPort implements RuntimeEventPort {

    private static final Logger LOG = LoggerFactory.getLogger(GuavaEventBusRuntimeEventPort.class);

    private final EventBus eventBus;
    private final boolean owned;
    private final CopyOnWriteArrayList<GuavaSubscription> subscriptions =
        new CopyOnWriteArrayList<GuavaSubscription>();
    private volatile boolean open = true;

    private GuavaEventBusRuntimeEventPort(EventBus eventBus, boolean owned) {
        this.eventBus = Objects.requireNonNull(eventBus, "EventBus cannot be null");
        this.owned = owned;
    }

    /**
     * Wraps a host-owned {@link EventBus} without claiming exclusive ownership.
     *
     * @param eventBus non-null host EventBus
     * @return borrowed adapter
     */
    public static GuavaEventBusRuntimeEventPort borrow(EventBus eventBus) {
        return new GuavaEventBusRuntimeEventPort(eventBus, false);
    }

    /**
     * Wraps an {@link EventBus} as the exclusive event port for one runtime view.
     *
     * @param eventBus non-null EventBus
     * @return owned adapter
     */
    public static GuavaEventBusRuntimeEventPort own(EventBus eventBus) {
        return new GuavaEventBusRuntimeEventPort(eventBus, true);
    }

    /**
     * Returns whether this adapter claims exclusive ownership of its EventBus view.
     *
     * @return {@code true} when created with {@link #own(EventBus)}
     */
    public boolean isOwned() {
        return owned;
    }

    /**
     * Returns the underlying Guava EventBus. Intended for host integration that still
     * registers Guava {@code @Subscribe} listeners or posts host-only events on the
     * shared bus. Core session/context publication uses {@link #publish(Object)}.
     *
     * @return non-null EventBus
     * @throws IllegalStateException when this port has been closed
     */
    public EventBus getEventBus() {
        ensureOpen();
        return eventBus;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void publish(Object event) {
        Objects.requireNonNull(event, "Event cannot be null");
        ensureOpen();
        eventBus.post(event);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RuntimeEventSubscription subscribe(Class<?> eventType, RuntimeEventListener listener) {
        Objects.requireNonNull(eventType, "Event type cannot be null");
        Objects.requireNonNull(listener, "Listener cannot be null");
        ensureOpen();
        GuavaBridge bridge = new GuavaBridge(eventType, listener);
        eventBus.register(bridge);
        GuavaSubscription subscription = new GuavaSubscription(bridge);
        subscriptions.add(subscription);
        return subscription;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isOpen() {
        return open;
    }

    /**
     * Closes this port and cancels subscriptions created through {@link #subscribe}.
     *
     * <p>Never destroys the underlying Guava {@link EventBus}. A borrowed adapter
     * leaves host Guava subscribers and further host {@code post} calls intact.</p>
     */
    @Override
    public void close() {
        if (!open) {
            return;
        }
        open = false;
        List<GuavaSubscription> snapshot = new ArrayList<GuavaSubscription>(subscriptions);
        subscriptions.clear();
        Throwable failure = null;
        for (GuavaSubscription subscription : snapshot) {
            try {
                subscription.detach();
            } catch (RuntimeException | Error unregisterFailure) {
                failure = combineFailures(failure, unregisterFailure);
            }
        }
        if (failure instanceof RuntimeException) {
            throw (RuntimeException) failure;
        }
        if (failure instanceof Error) {
            throw (Error) failure;
        }
    }

    private void ensureOpen() {
        if (!open) {
            throw new IllegalStateException("Runtime event port is closed");
        }
    }

    private static Throwable combineFailures(Throwable primary, Throwable next) {
        if (primary == null) {
            return next;
        }
        if (primary != next) {
            primary.addSuppressed(next);
        }
        return primary;
    }

    private final class GuavaBridge {
        private final Class<?> eventType;
        private final RuntimeEventListener listener;

        private GuavaBridge(Class<?> eventType, RuntimeEventListener listener) {
            this.eventType = eventType;
            this.listener = listener;
        }

        @Subscribe
        @AllowConcurrentEvents
        public void onEvent(Object event) {
            if (event == null || !eventType.isAssignableFrom(event.getClass())) {
                return;
            }
            try {
                listener.onEvent(event);
            } catch (RuntimeException listenerFailure) {
                LOG.warn("Runtime event listener failed for {}: {}",
                    eventType.getName(), listenerFailure.toString());
            }
        }
    }

    private final class GuavaSubscription implements RuntimeEventSubscription {
        private final GuavaBridge bridge;
        private volatile boolean active = true;

        private GuavaSubscription(GuavaBridge bridge) {
            this.bridge = bridge;
        }

        @Override
        public void close() {
            if (!active) {
                return;
            }
            active = false;
            subscriptions.remove(this);
            eventBus.unregister(bridge);
        }

        private void detach() {
            if (!active) {
                return;
            }
            active = false;
            eventBus.unregister(bridge);
        }
    }
}
