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

package org.webharvest.runtime;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.Harvester;
import org.webharvest.definition.Config;
import org.webharvest.ioc.ContextFactory;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.ioc.ScopeAttributeHolder;
import org.webharvest.ioc.ScraperScope;
import org.webharvest.ioc.Scraping;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ScraperSessionImpl;

import com.google.common.eventbus.EventBus;
import com.google.inject.Inject;
import com.google.inject.Provider;

/**
 * Default implementation of {@link Harvester} interface aimed to perform data
 * extraction from remote websites. Its worth to note that web scraping may be
 * against the terms of use of some websites in rather unclear manner. Current
 * implementation serves purpose of a kind of facade for {@link WebScraper}
 * instance that is obtained during invocation of
 * {@link #execute(org.webharvest.Harvester.ContextInitCallback)} method. Class
 * constructors are Guice aware and the dependencies are ment to be
 * automatically created. Unfortunately since this instance is produced by a
 * factory, it is not itself a dependency to other container objects.
 *
 * @author Robert Bala
 * @since 2.1.0-SNAPSHOT
 * @version %I%, %G%
 * @see Harvester
 * @see WebScraper
 * @see Config
 */
// FIXME rbala Can not be final as we put an @Scraping annotation on this
public class ScrapingHarvester implements Harvester {

    private static final Logger LOGGER = LoggerFactory.getLogger(ScrapingHarvester.class);

    private final Provider<WebScraper> scraperProvider;
    private final Config config;
    private final ContextFactory contextFactory;
    private final Provider<EventBus> eventBusProvider;
    private final ScraperScope scraperScope;
    private final Provider<ExecutionScopeContext> executionScopeProvider;
    private final AtomicLong executionGeneration = new AtomicLong();
    private long activeExecutionGeneration;
    private Thread activeExecutionThread;
    private boolean executionBodyEntered;

    /**
     * Compatibility constructor for direct callers that manage scope activation
     * themselves. Runtime factory construction supplies the execution-scope provider.
     */
    @Inject
    public ScrapingHarvester(final Provider<WebScraper> scraperProvider,
            final ContextFactory contextFactory,
            final Provider<EventBus> eventBusProvider,
            final ScraperScope scraperScope,
            final Config config) {
        this(scraperProvider, contextFactory, eventBusProvider, scraperScope, config, null);
    }

    /**
     * Creates a harvester whose default-factory execution owns its scoped
     * subscriber registrations from before WebScraper resolution until teardown.
     */
    public ScrapingHarvester(final Provider<WebScraper> scraperProvider,
            final ContextFactory contextFactory,
            final Provider<EventBus> eventBusProvider,
            final ScraperScope scraperScope,
            final Config config,
            final Provider<ExecutionScopeContext> executionScopeProvider) {
        this.scraperProvider = scraperProvider;
        this.contextFactory = contextFactory;
        this.eventBusProvider = eventBusProvider;
        this.scraperScope = scraperScope;
        this.config = config;
        this.executionScopeProvider = executionScopeProvider;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized long beginExecutionGeneration() {
        if (activeExecutionGeneration != 0L) {
            throw new IllegalStateException("This Harvester already has an active execution");
        }
        activeExecutionGeneration = executionGeneration.incrementAndGet();
        activeExecutionThread = Thread.currentThread();
        executionBodyEntered = false;
        return activeExecutionGeneration;
    }

    @Override
    public long getExecutionGeneration() {
        return executionGeneration.get();
    }

    @Override
    public synchronized void endExecutionGeneration(final long generation) {
        if (generation <= 0L || activeExecutionGeneration != generation
                || activeExecutionThread != Thread.currentThread()) {
            throw new IllegalStateException("Execution generation does not own this Harvester thread");
        }
        activeExecutionGeneration = 0L;
        activeExecutionThread = null;
        executionBodyEntered = false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Scraping
    public DynamicScopeContext execute(final ContextInitCallback callback) {
        final long generation;
        final boolean ownsGeneration;
        synchronized (this) {
            if (activeExecutionGeneration == 0L) {
                generation = beginExecutionGeneration();
                ownsGeneration = true;
            } else {
                if (activeExecutionThread != Thread.currentThread() || executionBodyEntered) {
                    throw new IllegalStateException("This Harvester already has an active execution body");
                }
                generation = activeExecutionGeneration;
                ownsGeneration = false;
            }
            executionBodyEntered = true;
        }

        try {
            return executeWithinActiveGeneration(callback);
        } finally {
            // Guice-intercepted calls release the generation after interceptor
            // teardown. Direct factory-created Harvesters own it here instead.
            if (ownsGeneration) {
                endExecutionGeneration(generation);
            }
        }
    }

    private DynamicScopeContext executeWithinActiveGeneration(final ContextInitCallback callback) {
        ScopeAttributeHolder scopeHolder = new ScopeAttributeHolder();
        scraperScope.enter(scopeHolder);

        ExecutionScopeContext executionScope = null;
        Throwable executionFailure = null;
        try {
            // The context must be active before resolving WebScraper: Guice's
            // TypeListener registers its ScopedSubscribers during injection.
            if (executionScopeProvider != null) {
                executionScope = executionScopeProvider.get();
                executionScope.begin(this);
            }

            final WebScraper scraper = scraperProvider.get();
            final DynamicScopeContext context = contextFactory.create(config);

            EventBus eventBus = null;
            if (eventBusProvider != null) {
                try {
                    eventBus = eventBusProvider.get();
                } catch (Exception ex) {
                    LOGGER.warn("EventBus provider not available in current scope: {}", ex.getMessage());
                }
            }

            ScraperSession session = null;
            if (eventBus != null) {
                context.setEventBus(eventBus);

                String sessionId = UUID.randomUUID().toString();
                session = new ScraperSessionImpl(sessionId, "cli", config, eventBus);
                context.setSession(session);
                session.markRunning(context);
            }

            try {
                callback.onSuccess(context);
                scraper.execute(context);

                if (session != null) {
                    if (Thread.currentThread().isInterrupted()) {
                        session.markFailed(new InterruptedException("Scraper execution was interrupted"));
                    } else {
                        session.markCompleted();
                    }
                }
                return context;
            } catch (RuntimeException | Error failure) {
                if (session != null) {
                    session.markFailed(failure);
                }
                throw failure;
            }
        } catch (RuntimeException | Error failure) {
            executionFailure = failure;
            throw failure;
        } finally {
            Throwable cleanupFailure = null;
            if (executionScope != null) {
                try {
                    executionScope.close();
                } catch (Throwable failure) {
                    cleanupFailure = appendFailure(cleanupFailure, failure);
                }
            }

            try {
                scraperScope.exit();
            } catch (Throwable failure) {
                cleanupFailure = appendFailure(cleanupFailure, failure);
            }

            if (cleanupFailure != null) {
                if (executionFailure != null) {
                    if (executionFailure != cleanupFailure) {
                        executionFailure.addSuppressed(cleanupFailure);
                    }
                } else {
                    throwCleanupFailure(cleanupFailure);
                }
            }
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

    private static void throwCleanupFailure(final Throwable failure) {
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        if (failure instanceof RuntimeException) {
            throw (RuntimeException) failure;
        }
        throw new IllegalStateException("Harvester execution scope cleanup failed", failure);
    }
}
