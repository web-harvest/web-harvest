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

package org.webharvest.runtime.composition;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default in-process {@link RuntimeEventPort} implementation.
 *
 * <p>Subscriptions are retained in registration order. Publish iterates a
 * snapshot of active subscriptions on the calling thread. Listener exceptions
 * are logged and suppressed so remaining listeners still receive the event.</p>
 */
public final class SynchronousRuntimeEventPort implements RuntimeEventPort {

    private static final Logger LOG = LoggerFactory.getLogger(SynchronousRuntimeEventPort.class);

    private final CopyOnWriteArrayList<SubscriptionEntry> subscriptions =
        new CopyOnWriteArrayList<SubscriptionEntry>();

    private volatile boolean open = true;

    /**
     * Creates an open event port with no subscriptions.
     */
    public SynchronousRuntimeEventPort() {
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void publish(Object event) {
        Objects.requireNonNull(event, "Event cannot be null");
        ensureOpen();
        Class<?> eventClass = event.getClass();
        for (SubscriptionEntry entry : subscriptions) {
            if (!entry.active || !entry.eventType.isAssignableFrom(eventClass)) {
                continue;
            }
            try {
                entry.listener.onEvent(event);
            } catch (RuntimeException listenerFailure) {
                LOG.warn("Runtime event listener failed for {}: {}",
                    eventClass.getName(), listenerFailure.toString());
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RuntimeEventSubscription subscribe(Class<?> eventType, RuntimeEventListener listener) {
        Objects.requireNonNull(eventType, "Event type cannot be null");
        Objects.requireNonNull(listener, "Listener cannot be null");
        ensureOpen();
        SubscriptionEntry entry = new SubscriptionEntry(eventType, listener);
        subscriptions.add(entry);
        return entry;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isOpen() {
        return open;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        if (!open) {
            return;
        }
        open = false;
        List<SubscriptionEntry> snapshot = new ArrayList<SubscriptionEntry>(subscriptions);
        subscriptions.clear();
        for (SubscriptionEntry entry : snapshot) {
            entry.active = false;
        }
    }

    private void ensureOpen() {
        if (!open) {
            throw new IllegalStateException("Runtime event port is closed");
        }
    }

    private final class SubscriptionEntry implements RuntimeEventSubscription {
        private final Class<?> eventType;
        private final RuntimeEventListener listener;
        private volatile boolean active = true;

        private SubscriptionEntry(Class<?> eventType, RuntimeEventListener listener) {
            this.eventType = eventType;
            this.listener = listener;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() {
            if (!active) {
                return;
            }
            active = false;
            subscriptions.remove(this);
        }
    }
}
