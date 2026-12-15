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
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ScraperSessionImpl;

import com.google.inject.Inject;
import com.google.inject.Provider;

/**
 * Default {@link Harvester} implementation that executes a {@link WebScraper}
 * inside a per-execution {@link ScraperScope}.
 *
 * <p>Each execution resolves a scraper from its provider, creates a
 * {@link DynamicScopeContext}, invokes the initialization callback, and then
 * runs the scraper. The scraper scope is exited in a {@code finally} block.
 * When an {@link ExecutionScopeContext} provider is configured, that context
 * is activated before resolving the scraper so scoped subscribers can register
 * during injection, and is closed before the scraper scope is exited.</p>
 *
 * <p>If a {@link RuntimeEventPort} is available, the dynamic context is
 * associated with a {@link ScraperSession}; the session is marked running,
 * completed, or failed according to the execution outcome. A harvester instance
 * admits only one active execution body at a time. Execution-generation methods
 * coordinate this lifetime with the {@link Scraping} interceptor.</p>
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
    private final Provider<RuntimeEventPort> eventPortProvider;
    private final ScraperScope scraperScope;
    private final Provider<ExecutionScopeContext> executionScopeProvider;
    private final AtomicLong executionGeneration = new AtomicLong();
    private long activeExecutionGeneration;
    private Thread activeExecutionThread;
    private boolean executionBodyEntered;

    /**
     * Creates a harvester without the optional execution-scope context provider.
     *
     * <p>This compatibility overload delegates to the full constructor with no
     * {@link ExecutionScopeContext} provider. The scraper scope is still entered
     * and exited by {@link #execute(Harvester.ContextInitCallback)}.</p>
     *
     * @param scraperProvider provider used to obtain the scraper for each execution
     * @param contextFactory factory used to create the execution context from {@code config}
     * @param eventPortProvider optional runtime event port provider; may be {@code null}
     *        to disable session/event-port association
     * @param scraperScope scope entered for each execution
     * @param config configuration used to create the execution context
     */
    @Inject
    public ScrapingHarvester(final Provider<WebScraper> scraperProvider,
            final ContextFactory contextFactory,
            final Provider<RuntimeEventPort> eventPortProvider,
            final ScraperScope scraperScope,
            final Config config) {
        this(scraperProvider, contextFactory, eventPortProvider, scraperScope, config, null);
    }

    /**
     * Creates a harvester with optional execution-scope subscriber ownership.
     *
     * <p>When {@code executionScopeProvider} is non-null, its context is begun
     * before {@code scraperProvider} is resolved and closed before the scraper
     * scope is exited.</p>
     *
     * @param scraperProvider provider used to obtain the scraper for each execution
     * @param contextFactory factory used to create the execution context from {@code config}
     * @param eventPortProvider optional runtime event port provider; may be {@code null}
     *        to disable session/event-port association
     * @param scraperScope scope entered for each execution
     * @param config configuration used to create the execution context
     * @param executionScopeProvider optional provider for the execution-scope subscriber owner; may be {@code null}
     */
    public ScrapingHarvester(final Provider<WebScraper> scraperProvider,
            final ContextFactory contextFactory,
            final Provider<RuntimeEventPort> eventPortProvider,
            final ScraperScope scraperScope,
            final Config config,
            final Provider<ExecutionScopeContext> executionScopeProvider) {
        this.scraperProvider = scraperProvider;
        this.contextFactory = contextFactory;
        this.eventPortProvider = eventPortProvider;
        this.scraperScope = scraperScope;
        this.config = config;
        this.executionScopeProvider = executionScopeProvider;
    }

    /**
     * Begins an exclusive execution generation for this harvester instance.
     *
     * <p>The generation is strictly increasing and remains the most recently
     * started generation after it is ended.</p>
     *
     * @return positive generation assigned to this execution
     * @throws IllegalStateException if another generation is already active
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

    /**
     * Returns the generation number of the most recently started execution.
     *
     * @return zero before the first execution, otherwise the latest positive generation
     */
    @Override
    public long getExecutionGeneration() {
        return executionGeneration.get();
    }

    /**
     * Ends the active generation after the execution body and its scope teardown complete.
     *
     * <p>Only the thread that began the active generation may end it.</p>
     *
     * @param generation positive generation previously returned by {@link #beginExecutionGeneration()}
     * @throws IllegalStateException if the value is non-positive, is not the active generation,
     *         or the calling thread does not own that generation
     */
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
     *
     * <p>Execution is guarded by a generation: a direct call starts and ends its
     * own generation, while an intercepted call uses the generation established
     * by the interceptor. Only the owning thread may enter the execution body,
     * and the body may be entered once per generation.</p>
     *
     * @throws IllegalStateException if another thread owns the active generation
     *         or the execution body has already been entered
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

            RuntimeEventPort eventPort = null;
            if (eventPortProvider != null) {
                try {
                    eventPort = eventPortProvider.get();
                } catch (Exception ex) {
                    LOGGER.warn("RuntimeEventPort provider not available in current scope: {}",
                        ex.getMessage());
                }
            }

            ScraperSession session = null;
            if (eventPort != null) {
                context.setEventPort(eventPort);

                String sessionId = UUID.randomUUID().toString();
                session = new ScraperSessionImpl(sessionId, "cli", config, eventPort);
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
