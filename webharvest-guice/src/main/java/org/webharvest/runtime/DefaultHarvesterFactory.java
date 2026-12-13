package org.webharvest.runtime;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import org.webharvest.Harvester;
import org.webharvest.definition.Config;
import org.webharvest.ioc.ContextFactory;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.ioc.HarvesterFactory;
import org.webharvest.ioc.ScraperScope;
import org.webharvest.runtime.composition.RuntimeEventPort;

/**
 * Replaces the Guice assisted-inject based {@link HarvesterFactory}
 * implementation with a simple, allocation-only factory. This avoids the
 * reflective access warnings triggered by the legacy assisted inject module on
 * newer JVMs.
 */
@Singleton
public final class DefaultHarvesterFactory implements HarvesterFactory {

    private final Provider<WebScraper> scraperProvider;
    private final ContextFactory contextFactory;
    private final Provider<RuntimeEventPort> eventPortProvider;
    private final ScraperScope scraperScope;
    private final Provider<ExecutionScopeContext> executionScopeProvider;

    /**
     * Creates a factory wired to the providers and scopes used by the runtime.
     *
     * @param scraperProvider provider of the WebScraper used by created Harvesters
     * @param contextFactory factory for each Harvester's scraper context
     * @param eventPortProvider provider of the runtime event port
     * @param scraperScope scope that owns the active Harvester lifecycle
     * @param executionScopeProvider provider of the execution-specific scope context
     */
    @Inject
    public DefaultHarvesterFactory(final Provider<WebScraper> scraperProvider,
                                   final ContextFactory contextFactory,
                                   final Provider<RuntimeEventPort> eventPortProvider,
                                   final ScraperScope scraperScope,
                                   final Provider<ExecutionScopeContext> executionScopeProvider) {
        this.scraperProvider = scraperProvider;
        this.contextFactory = contextFactory;
        this.eventPortProvider = eventPortProvider;
        this.scraperScope = scraperScope;
        this.executionScopeProvider = executionScopeProvider;
    }

    /**
     * Compatibility constructor for callers that assemble the factory directly.
     * Container-managed factories should use the injected constructor so each
     * Harvester receives its execution-scoped registration owner.
     *
     * @param scraperProvider provider of the WebScraper used by created Harvesters
     * @param contextFactory factory for each Harvester's scraper context
     * @param eventPortProvider provider of the runtime event port
     * @param scraperScope scope that owns the active Harvester lifecycle
     */
    public DefaultHarvesterFactory(final Provider<WebScraper> scraperProvider,
                                   final ContextFactory contextFactory,
                                   final Provider<RuntimeEventPort> eventPortProvider,
                                   final ScraperScope scraperScope) {
        this(scraperProvider, contextFactory, eventPortProvider, scraperScope, null);
    }

    /**
     * Creates a Harvester backed by the configured scraper, context and runtime scopes.
     *
     * @param config configuration to execute
     * @return a new Harvester configured for the supplied definition
     */
    @Override
    public Harvester create(final Config config) {
        return new ScrapingHarvester(
            scraperProvider, contextFactory, eventPortProvider, scraperScope,
            config, executionScopeProvider);
    }
}
