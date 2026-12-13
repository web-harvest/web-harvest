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

package org.webharvest.events;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.AlreadyBoundException;
import org.webharvest.Harvester;
import org.webharvest.Registry;
import org.webharvest.ScrapingAware;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.composition.RuntimeEventSubscriptionRegistry;

import javax.inject.Inject;
import javax.inject.Provider;

/**
 * Runtime-wide handler catalogue and HarvesterEvent router.
 *
 * <p>Handlers are retained once per runtime. The shared runtime
 * {@link RuntimeEventPort} delivers HarvesterEvents to this dispatcher, which
 * admits each dispatch only while the event's Harvester route is active.
 * Dispatches admitted before route closure may finish after unbinding; the route
 * remains reserved until those dispatch leases drain, so the same Harvester
 * cannot be rebound prematurely.</p>
 *
 * <p>Independent sessions may dispatch concurrently. Handlers must therefore
 * be safe for concurrent calls, as they were when registered on separate
 * session buses.</p>
 */
public final class DefaultHandlerHolder implements HandlerHolder, ScrapingAware {

    private static final Logger LOG = LoggerFactory.getLogger(DefaultHandlerHolder.class);

    private final CopyOnWriteArrayList<HandlerRegistration> handlers =
        new CopyOnWriteArrayList<HandlerRegistration>();
    private final Registry<Harvester, RuntimeEventPort> registry;
    private final Provider<RuntimeEventPort> provider;
    private final ConcurrentMap<Harvester, HarvesterRoute> routes =
        new ConcurrentHashMap<Harvester, HarvesterRoute>();

    /**
     * Creates the runtime-wide event dispatcher and subscribes to HarvesterEvents
     * on the runtime event port.
     *
     * @param registry registry used to bind each active Harvester to its runtime event port
     * @param provider provider of the runtime event port used for new Harvester routes
     * @param registrationCoordinator runtime owner that retires the subscription on shutdown
     */
    @Inject
    public DefaultHandlerHolder(final Registry<Harvester, RuntimeEventPort> registry,
                                 final Provider<RuntimeEventPort> provider,
                                 final RuntimeEventSubscriptionRegistry registrationCoordinator) {
        this.registry = registry;
        this.provider = provider;
        // The runtime owner closes this exact subscription after execution/resource
        // quiescence. The borrowed host EventBus remains owned by its host.
        final RuntimeEventSubscription subscription =
            provider.get().subscribe(HarvesterEvent.class, this::onHarvesterEvent);
        try {
            registrationCoordinator.registerSubscription(subscription);
        } catch (RuntimeException | Error registrationFailure) {
            try {
                subscription.close();
            } catch (RuntimeException | Error closeFailure) {
                if (closeFailure != registrationFailure) {
                    registrationFailure.addSuppressed(closeFailure);
                }
            }
            throw registrationFailure;
        }
    }

    /**
     * Registers a runtime-scoped handler and records its subscriber methods.
     *
     * @param handler handler whose public subscriber methods receive matching events
     * @throws IllegalArgumentException if the handler is null or a subscriber method does not declare exactly one parameter
     */
    @Override
    public void register(final EventHandler<?> handler) {
        if (handler == null) {
            throw new IllegalArgumentException("Handler is required");
        }
        handlers.add(new HandlerRegistration(handler, findSubscriberMethods(handler)));
    }

    /**
     * Opens and binds the runtime event route for a new Harvester execution.
     *
     * @param harvester Harvester whose events will be routed to this runtime
     * @throws IllegalArgumentException if harvester is null
     * @throws IllegalStateException if the Harvester already has an active or draining route,
     *                                binding conflicts, or the route closes during binding
     */
    @Override
    public void onBeforeScraping(final Harvester harvester) {
        if (harvester == null) {
            throw new IllegalArgumentException("Harvester is required");
        }
        final RuntimeEventPort eventPort = provider.get();
        final HarvesterRoute route = new HarvesterRoute(
            harvester, eventPort, harvester.getExecutionGeneration());
        if (routes.putIfAbsent(harvester, route) != null) {
            throw new IllegalStateException("Harvester already has an active or draining event route");
        }
        try {
            registry.bind(harvester, eventPort);
        } catch (AlreadyBoundException e) {
            // The route is not active until registry binding succeeds, so no
            // dispatch lease can exist on this failed startup generation.
            route.closeAdmission();
            route.markUnbound();
            routes.remove(harvester, route);
            throw new IllegalStateException("Harvester already has an active event route", e);
        }
        if (!route.activate()) {
            // Teardown won a concurrent onBefore/onAfter race while registry
            // binding was in progress. onAfterScraping owns unbinding/draining.
            throw new IllegalStateException("Harvester route was closed while it was being bound");
        }
        LOG.debug("Bound harvester [{}] to runtime event port [{}]", harvester, eventPort);
    }

    /**
     * Closes event admission, unbinds the Harvester and releases its route after
     * all previously admitted dispatches have drained.
     *
     * @param harvester Harvester whose runtime event route is being retired
     * @throws IllegalArgumentException if harvester is null
     * @throws IllegalStateException if the registry route is missing, unowned, or does not
     *                               match this holder's route
     */
    @Override
    public void onAfterScraping(final Harvester harvester) {
        if (harvester == null) {
            throw new IllegalArgumentException("Harvester is required");
        }
        final RuntimeEventPort eventPort = registry.lookup(harvester);
        if (eventPort == null) {
            throw new IllegalStateException("Could not find active EventBus route for harvester");
        }
        final HarvesterRoute route = routes.get(harvester);
        if (route == null) {
            throw new IllegalStateException("No owned event route exists for harvester");
        }
        if (route.eventPort != eventPort) {
            throw new IllegalStateException("Harvester route does not match its registered EventBus");
        }
        route.closeAdmission();
        registry.unbind(harvester);
        // Keep the closed generation reserved until registry unbind has
        // completed and all previously admitted dispatch leases have drained.
        if (route.markUnbound()) {
            routes.remove(harvester, route);
        }
        LOG.debug("Unbound harvester [{}] from runtime event port [{}]", harvester, eventPort);
    }

    /**
     * Receives runtime-wide port notifications and dispatches only to handlers
     * for an active Harvester. The port may invoke this method concurrently across
     * independent sessions; no global serialization is imposed.
     *
     * @param event event to route; null events, inactive routes and stale execution
     *              generations are ignored
     * @throws RuntimeException if a handler throws a runtime exception
     * @throws IllegalStateException if reflective dispatch fails or a handler throws
     *                               a checked exception
     * @throws Error if a handler throws an error
     */
    void onHarvesterEvent(final Object event) {
        if (!(event instanceof HarvesterEvent)) {
            return;
        }
        final HarvesterEvent harvesterEvent = (HarvesterEvent) event;
        if (harvesterEvent.getHarvester() == null) {
            return;
        }
        final HarvesterRoute route = routes.get(harvesterEvent.getHarvester());
        if (route == null) {
            return;
        }
        final long eventGeneration = harvesterEvent.getExecutionGeneration();
        if (eventGeneration < 0L ? route.executionGeneration != 0L
                : eventGeneration != route.executionGeneration) {
            return;
        }
        final RuntimeEventPort activePort = registry.lookup(harvesterEvent.getHarvester());
        if (activePort == null || activePort != route.eventPort) {
            return;
        }
        final DispatchLease lease = route.acquire();
        if (lease == null) {
            return;
        }

        try {
            Throwable firstFailure = null;
            for (HandlerRegistration registration : handlers) {
                for (Method method : registration.subscriberMethods) {
                    if (!method.getParameterTypes()[0].isAssignableFrom(harvesterEvent.getClass())) {
                        continue;
                    }
                    try {
                        method.invoke(registration.handler, harvesterEvent);
                    } catch (IllegalAccessException failure) {
                        firstFailure = appendFailure(firstFailure, failure);
                    } catch (InvocationTargetException failure) {
                        firstFailure = appendFailure(firstFailure, failure.getCause());
                    }
                }
            }
            if (firstFailure != null) {
                if (firstFailure instanceof RuntimeException) {
                    throw (RuntimeException) firstFailure;
                }
                if (firstFailure instanceof Error) {
                    throw (Error) firstFailure;
                }
                throw new IllegalStateException("Harvester event handler dispatch failed", firstFailure);
            }
        } finally {
            lease.close();
        }
    }

    private boolean hasGuavaSubscribeAnnotation(final Method method) {
        for (Annotation annotation : method.getDeclaredAnnotations()) {
            if ("com.google.common.eventbus.Subscribe".equals(annotation.annotationType().getName())) {
                return true;
            }
        }
        return false;
    }

    private List<Method> findSubscriberMethods(final EventHandler<?> handler) {
        final List<Method> methods = new ArrayList<Method>();
        for (Method method : handler.getClass().getMethods()) {
            if (method.isBridge() || method.isSynthetic()
                || !hasGuavaSubscribeAnnotation(method)) {
                continue;
            }
            if (method.getParameterTypes().length != 1) {
                throw new IllegalArgumentException(
                    "Event handler subscriber methods must declare exactly one parameter: " + method);
            }
            method.setAccessible(true);
            methods.add(method);
        }
        return Collections.unmodifiableList(methods);
    }

    private Throwable appendFailure(final Throwable first, final Throwable next) {
        // Every call site supplies a Throwable from a catch clause; null is not
        // a possible dispatch failure and does not need a separate branch.
        if (next == first) {
            return first;
        }
        if (first == null) {
            return next;
        }
        first.addSuppressed(next);
        return first;
    }

    /**
     * One Harvester-to-runtime-port generation. Admission closes atomically;
     * already-admitted dispatches retain leases until their callbacks finish.
     */
    private final class HarvesterRoute {
        private final Harvester harvester;
        private final RuntimeEventPort eventPort;
        private final long executionGeneration;
        private RouteState state = RouteState.STARTING;
        private boolean unbound;
        private int activeDispatches;

        private HarvesterRoute(Harvester harvester, RuntimeEventPort eventPort, long executionGeneration) {
            this.harvester = harvester;
            this.eventPort = eventPort;
            this.executionGeneration = executionGeneration;
        }

        private synchronized boolean activate() {
            if (state != RouteState.STARTING) {
                return false;
            }
            state = RouteState.ACTIVE;
            return true;
        }

        private synchronized DispatchLease acquire() {
            if (state != RouteState.ACTIVE) {
                return null;
            }
            activeDispatches++;
            return new DispatchLease(this);
        }

        private synchronized void closeAdmission() {
            state = RouteState.CLOSED;
        }

        private synchronized boolean markUnbound() {
            unbound = true;
            return isReleasable();
        }

        private synchronized boolean release() {
            if (activeDispatches <= 0) {
                throw new IllegalStateException("Harvester dispatch lease released without admission");
            }
            activeDispatches--;
            return isReleasable();
        }

        private boolean isReleasable() {
            return state == RouteState.CLOSED && unbound && activeDispatches == 0;
        }

        private enum RouteState {
            STARTING,
            ACTIVE,
            CLOSED
        }
    }

    private final class DispatchLease implements AutoCloseable {
        private final HarvesterRoute route;
        private final AtomicBoolean released = new AtomicBoolean();

        private DispatchLease(HarvesterRoute route) {
            this.route = route;
        }

        @Override
        public void close() {
            if (released.compareAndSet(false, true) && route.release()) {
                routes.remove(route.harvester, route);
            }
        }
    }

    private static final class HandlerRegistration {
        private final EventHandler<?> handler;
        private final List<Method> subscriberMethods;

        private HandlerRegistration(final EventHandler<?> handler,
                                    final List<Method> subscriberMethods) {
            this.handler = handler;
            this.subscriberMethods = subscriberMethods;
        }
    }
}
