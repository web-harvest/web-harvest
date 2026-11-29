package org.webharvest.runtime;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.definition.Config;
import org.webharvest.events.ScraperExecutionContinuedEvent;
import org.webharvest.events.ScraperExecutionPausedEvent;
import org.webharvest.ioc.ContextFactory;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.ioc.HarvesterFactory;
import org.webharvest.ioc.ScraperModule;

import com.google.common.eventbus.EventBus;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Inject;
import com.google.inject.Injector;
import com.google.inject.Provider;
import com.google.inject.util.Modules;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;

/** Integration coverage for the factory-created Harvester execution scope. */
public class DefaultHarvesterFactoryExecutionScopeTest {

    @Test
    public void defaultFactoryActivatesOwnerBeforeInjectingScopedSubscribers() {
        TrackingEventBus eventBus = new TrackingEventBus();
        CapturedExecution captured = new CapturedExecution();

        Injector injector = Guice.createInjector(Modules.override(
                new ScraperModule(".")).with(new AbstractModule() {
            @Override
            protected void configure() {
                bind(EventBus.class).toInstance(eventBus);
                bind(TrackingEventBus.class).toInstance(eventBus);
                bind(CapturedExecution.class).toInstance(captured);
                bind(ContextFactory.class).toInstance(config -> new ScraperContext());
                bind(WebScraper.class).toProvider(StatusHolderResolvingProvider.class);
            }
        }));

        Harvester harvester = injector.getInstance(HarvesterFactory.class)
                .create(mock(Config.class));
        harvester.execute(context -> { });

        StatusHolder statusHolder = captured.statusHolder.get();
        Harvester owner = captured.owner.get();
        assertNotNull(statusHolder, "The real Guice-scoped StatusHolder must be injected");
        assertNotNull(owner, "The execution context must be bound to the factory Harvester");
        assertFalse(eventBus.isRegistered(statusHolder),
                "Execution-scoped subscribers must be unregistered before ScraperScope exits");

        eventBus.post(new ScraperExecutionPausedEvent(owner));
        assertEquals(statusHolder.getStatus(), ScraperState.RUNNING,
                "A retired status holder must ignore events after execution scope exit");
    }

    private static final class StatusHolderResolvingProvider implements Provider<WebScraper> {
        private final Provider<StatusHolder> statusHolderProvider;
        private final Provider<ExecutionScopeContext> executionScopeProvider;
        private final TrackingEventBus eventBus;
        private final CapturedExecution captured;

        @Inject
        private StatusHolderResolvingProvider(
                final Provider<StatusHolder> statusHolderProvider,
                final Provider<ExecutionScopeContext> executionScopeProvider,
                final TrackingEventBus eventBus,
                final CapturedExecution captured) {
            this.statusHolderProvider = statusHolderProvider;
            this.executionScopeProvider = executionScopeProvider;
            this.eventBus = eventBus;
            this.captured = captured;
        }

        @Override
        public WebScraper get() {
            StatusHolder statusHolder = statusHolderProvider.get();
            Harvester owner = executionScopeProvider.get().getHarvester();
            Harvester foreignOwner = mock(Harvester.class);
            captured.statusHolder.set(statusHolder);
            captured.owner.set(owner);

            return new WebScraper() {
                @Override
                public void execute(final DynamicScopeContext context) {
                    eventBus.post(new ScraperExecutionPausedEvent(owner));
                    assertEquals(statusHolder.getStatus(), ScraperState.PAUSED,
                            "The owner event must reach the active scoped status holder");

                    eventBus.post(new ScraperExecutionContinuedEvent(foreignOwner));
                    assertEquals(statusHolder.getStatus(), ScraperState.PAUSED,
                            "An event from another Harvester must be ignored");

                    eventBus.post(new ScraperExecutionContinuedEvent(owner));
                    assertEquals(statusHolder.getStatus(), ScraperState.RUNNING,
                            "The matching owner event must resume the scoped status holder");
                }

                @Override
                @Deprecated
                public void informListenersAboutError(final Exception failure) {
                    // Not used by this focused execution-scope regression.
                }
            };
        }
    }

    private static final class CapturedExecution {
        private final AtomicReference<StatusHolder> statusHolder =
                new AtomicReference<StatusHolder>();
        private final AtomicReference<Harvester> owner = new AtomicReference<Harvester>();
    }

    private static final class TrackingEventBus extends EventBus {
        private final Set<Object> subscribers =
                Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());

        @Override
        public synchronized void register(final Object subscriber) {
            super.register(subscriber);
            subscribers.add(subscriber);
        }

        @Override
        public synchronized void unregister(final Object subscriber) {
            super.unregister(subscriber);
            subscribers.remove(subscriber);
        }

        private synchronized boolean isRegistered(final Object subscriber) {
            return subscribers.contains(subscriber);
        }
    }
}
