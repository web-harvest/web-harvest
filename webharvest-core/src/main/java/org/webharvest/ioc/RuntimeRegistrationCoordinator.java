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

package org.webharvest.ioc;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;

import org.webharvest.ScrapingAware;
import org.webharvest.ioc.ScrapingInterceptor.ScrapingAwareHelper;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.composition.RuntimeEventSubscriptionRegistry;

import com.google.common.eventbus.EventBus;
import com.google.inject.Inject;
import com.google.inject.Singleton;

/**
 * Owns automatic Guice-discovered EventBus and ScrapingAware registrations
 * for one ScraperModule injector/runtime.
 *
 * <p>Guice TypeListener does not expose a reliable per-instance scope disposal
 * callback. Automatic registrations therefore have an explicit runtime
 * lifetime, matching the existing strong-reference behavior of EventBus and
 * ScrapingAwareHelper. The runtime service closes this coordinator only after
 * accepted executions and resource-abort work have quiesced.</p>
 *
 * <p>Registration and close share one monitor: a registration is either
 * committed before close and included in retirement, or rejected after close.
 * Identity-based tracking ensures retirement affects only the exact instances
 * registered by this runtime.</p>
 *
 * <p><strong>EventBus ownership contract:</strong> Guava
 * {@code EventBus.unregister(Object)} removes every subscription belonging to
 * the supplied object; it does not provide per-registration tokens. Therefore
 * an object automatically discovered by this runtime's
 * {@link EventBusTypeListener} must not also be manually registered on this
 * same EventBus. All subscriptions for that object are owned by this
 * coordinator and are retired together. Code that needs an independently
 * managed subscription must use a distinct adapter instance and own that
 * adapter's lifecycle explicitly.</p>
 */
@Singleton
public final class RuntimeRegistrationCoordinator implements AutoCloseable, RuntimeEventSubscriptionRegistry {

    private final EventBus eventBus;
    private final ScrapingAwareHelper scrapingAwareHelper;
    private final Map<Object, Boolean> subscribers = new IdentityHashMap<Object, Boolean>();
    private final Map<RuntimeEventSubscription, Boolean> subscriptions =
        new IdentityHashMap<RuntimeEventSubscription, Boolean>();
    private boolean closeInProgress;
    private final Map<ScrapingAware, ScrapingAwareHelper.ListenerRegistration> listeners =
        new IdentityHashMap<ScrapingAware, ScrapingAwareHelper.ListenerRegistration>();
    private boolean closeRequested;
    private CompletableFuture<Void> closeCompletion;

    /**
     * Creates the runtime registration owner for one Guice injector.
     *
     * @param eventBus host EventBus used for Guice-discovered subscribers
     * @param scrapingAwareHelper owner of ScrapingAware listener registrations
     * @throws IllegalArgumentException if either dependency is {@code null}
     */
    @Inject
    public RuntimeRegistrationCoordinator(final EventBus eventBus,
                                          final ScrapingAwareHelper scrapingAwareHelper) {
        if (eventBus == null || scrapingAwareHelper == null) {
            throw new IllegalArgumentException("Runtime registration dependencies are required");
        }
        this.eventBus = eventBus;
        this.scrapingAwareHelper = scrapingAwareHelper;
    }

    /**
     * Registers a subscriber for exactly one intercepted execution scope.
     * The scope owns unregistration; it must already be bound to a Harvester.
     *
     * @param subscriber subscriber instance to attach to the execution scope
     * @param executionScope active scope that owns the registration
     * @throws IllegalArgumentException if either argument is {@code null}
     * @throws IllegalStateException if runtime retirement has started
     */
    public synchronized void registerExecutionSubscriber(
            final Object subscriber, final ExecutionScopeContext executionScope) {
        requireOpen();
        if (subscriber == null || executionScope == null) {
            throw new IllegalArgumentException("Subscriber and execution scope are required");
        }
        executionScope.register(eventBus, subscriber);
    }

    /**
     * Registers one exact subscriber instance for this runtime's lifetime.
     *
     * @param subscriber subscriber instance to register
     * @throws IllegalArgumentException if the subscriber is {@code null}
     * @throws IllegalStateException if runtime retirement has started
     */
    public synchronized void registerSubscriber(final Object subscriber) {
        requireOpen();
        if (subscriber == null) {
            throw new IllegalArgumentException("Subscriber is required");
        }
        if (subscribers.containsKey(subscriber)) {
            return;
        }
        eventBus.register(subscriber);
        subscribers.put(subscriber, Boolean.TRUE);
    }

    /**
     * Registers one runtime-port subscription for retirement with this runtime.
     * If shutdown has already started, the supplied subscription is closed before
     * registration is rejected so the caller cannot leak an active bridge.
     *
     * @param subscription active subscription owned by this runtime
     * @throws IllegalArgumentException if the subscription is {@code null}
     * @throws IllegalStateException if runtime retirement has started
     */
    @Override
    public synchronized void registerSubscription(final RuntimeEventSubscription subscription) {
        if (subscription == null) {
            throw new IllegalArgumentException("Runtime event subscription is required");
        }
        if (closeRequested) {
            subscription.close();
            throw new IllegalStateException("Runtime registration owner is closing or closed");
        }
        subscriptions.put(subscription, Boolean.TRUE);
    }

    /**
     * Registers one exact ScrapingAware instance and retains its removal token.
     *
     * @param listener listener instance to register
     * @throws IllegalArgumentException if the listener is {@code null}
     * @throws IllegalStateException if runtime retirement has started
     */
    public synchronized void registerScrapingAware(final ScrapingAware listener) {
        requireOpen();
        if (listener == null) {
            throw new IllegalArgumentException("ScrapingAware listener is required");
        }
        if (listeners.containsKey(listener)) {
            return;
        }
        ScrapingAwareHelper.ListenerRegistration registration =
            scrapingAwareHelper.registerListener(listener);
        listeners.put(listener, registration);
    }

    /**
     * Stops admission and starts retirement on a daemon thread. The returned
     * stage completes only after every registration has either been retired
     * or its failure has been published. A failed attempt leaves failed tokens
     * tracked and permits a later call to retry them.
     *
     * @return a completion stage that completes after registration retirement
     */
    public CompletionStage<Void> closeAsync() {
        synchronized (this) {
            closeRequested = true;
            if (closeCompletion != null) {
                return closeCompletion.minimalCompletionStage();
            }
            final CompletableFuture<Void> completion = new CompletableFuture<Void>();
            closeCompletion = completion;
            Thread retirement = new Thread(() -> {
                try {
                    retireRegistrations();
                    completion.complete(null);
                } catch (RuntimeException | Error failure) {
                    synchronized (RuntimeRegistrationCoordinator.this) {
                        if (closeCompletion == completion) {
                            closeCompletion = null;
                        }
                    }
                    completion.completeExceptionally(failure);
                }
            }, "webharvest-runtime-registration-retirement");
            retirement.setDaemon(true);
            retirement.start();
            return completion.minimalCompletionStage();
        }
    }

    /**
     * Synchronous compatibility API. Runtime shutdown uses {@link #closeAsync()}
     * and applies its own shared deadline rather than blocking this caller.
     *
     * @throws IllegalStateException if one or more registrations cannot be retired
     * @throws Error if a fatal registration-retirement failure occurs
     */
    @Override
    public void close() {
        synchronized (this) {
            // Preserve the non-blocking reentrant/concurrent close contract while
            // an unregister callback is executing on the retirement worker.
            if (closeInProgress) {
                return;
            }
        }
        try {
            closeAsync().toCompletableFuture().join();
        } catch (CompletionException completionFailure) {
            Throwable failure = completionFailure.getCause();
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            throw new IllegalStateException("Runtime registration retirement failed", failure);
        }
    }

    private void retireRegistrations() {
        List<Object> subscriberSnapshot;
        List<RuntimeEventSubscription> subscriptionSnapshot;
        List<Map.Entry<ScrapingAware, ScrapingAwareHelper.ListenerRegistration>> listenerSnapshot;
        synchronized (this) {
            closeInProgress = true;
            subscriberSnapshot = new ArrayList<Object>(subscribers.keySet());
            subscriptionSnapshot = new ArrayList<RuntimeEventSubscription>(subscriptions.keySet());
            listenerSnapshot = new ArrayList<Map.Entry<ScrapingAware, ScrapingAwareHelper.ListenerRegistration>>(
                listeners.entrySet());
        }

        Throwable firstFailure = null;
        try {
            for (Object subscriber : subscriberSnapshot) {
                try {
                    eventBus.unregister(subscriber);
                    synchronized (this) {
                        subscribers.remove(subscriber);
                    }
                } catch (RuntimeException | Error failure) {
                    firstFailure = appendFailure(firstFailure, failure);
                }
            }

            for (RuntimeEventSubscription subscription : subscriptionSnapshot) {
                try {
                    subscription.close();
                    synchronized (this) {
                        subscriptions.remove(subscription);
                    }
                } catch (RuntimeException | Error failure) {
                    firstFailure = appendFailure(firstFailure, failure);
                }
            }

            for (Map.Entry<ScrapingAware, ScrapingAwareHelper.ListenerRegistration> entry
                    : listenerSnapshot) {
                try {
                    entry.getValue().close();
                    synchronized (this) {
                        listeners.remove(entry.getKey());
                    }
                } catch (RuntimeException | Error failure) {
                    firstFailure = appendFailure(firstFailure, failure);
                }
            }
        } finally {
            synchronized (this) {
                closeInProgress = false;
                notifyAll();
            }
        }

        if (firstFailure instanceof Error) {
            throw (Error) firstFailure;
        }
        if (firstFailure != null) {
            throw new IllegalStateException(
                "One or more runtime registrations could not be retired", firstFailure);
        }
    }

    /**
     * Returns whether runtime shutdown has stopped new registration admission.
     *
     * @return {@code true} after shutdown has been requested
     */
    public synchronized boolean isCloseRequested() {
        return closeRequested;
    }

    /**
     * Returns the number of Guava subscribers still awaiting retirement.
     *
     * @return number of retained subscriber instances
     */
    public synchronized int getSubscriberRegistrationCount() {
        return subscribers.size();
    }

    /**
     * Returns the number of runtime-port subscriptions still awaiting retirement.
     *
     * @return number of retained subscription handles
     */
    public synchronized int getSubscriptionRegistrationCount() {
        return subscriptions.size();
    }

    /**
     * Returns the number of ScrapingAware listeners still awaiting retirement.
     *
     * @return number of retained listener registrations
     */
    public synchronized int getScrapingAwareRegistrationCount() {
        return listeners.size();
    }

    private void requireOpen() {
        if (closeRequested) {
            throw new IllegalStateException("Runtime registration owner is closing or closed");
        }
    }

    private static Throwable appendFailure(final Throwable first, final Throwable next) {
        if (first == null) {
            return next;
        }
        if (next instanceof Error && !(first instanceof Error)) {
            if (next != first) {
                next.addSuppressed(first);
            }
            return next;
        }
        if (first != next) {
            first.addSuppressed(next);
        }
        return first;
    }
}
