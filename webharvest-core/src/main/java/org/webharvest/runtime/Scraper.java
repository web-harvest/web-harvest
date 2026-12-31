/*  Copyright (c) 2006-2026 the original author or authors.
    All rights reserved.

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

    You can contact Vladimir Nikic by sending e-mail to
    nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
    subject line.
*/
package org.webharvest.runtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.events.ScraperExecutionStoppedEvent;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.exception.ScraperExecutionInterruptedException;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.PluginConstructionPort;
import org.webharvest.runtime.composition.PluginInstanceLease;
import org.webharvest.runtime.session.SessionPluginInvocationBudget;
import org.webharvest.runtime.composition.RuntimePluginFactory;

/**
 * Basic runtime class.
 *
 * <p>When composed with a {@link CoreRuntime} or {@link RuntimePluginFactory},
 * root and nested plugins share that factory and its pinned dispatch generation.
 * Constructors without a factory remain an explicit legacy compatibility path
 * that still uses the process-global registry for non-{@code config} roots.</p>
 *
 * <p>Session lifecycle and runtime notification publication are owned by the
 * surrounding session/context {@link org.webharvest.runtime.composition.RuntimeEventPort};
 * this class does not retain an event-bus dependency.</p>
 */
public class Scraper implements WebScraper {

    private static final Logger LOG = LoggerFactory.getLogger(Scraper.class);

    private final RootConfigurationExecutor rootExecutor;
    private final RuntimePluginFactory pluginFactory;

    /**
     * Default constructor for non-Guice usage on the legacy registry path.
     */
    public Scraper() {
        this(new RootConfigurationExecutor(), null);
    }

    /**
     * Creates a runtime-aware scraper that constructs root and nested plugins
     * through {@code runtime}'s factory.
     *
     * <p>The scraper does not own or close {@code runtime}; the caller retains
     * lifecycle ownership.</p>
     *
     * @param runtime open Core runtime supplying the shared plugin factory
     */
    public Scraper(CoreRuntime runtime) {
        this(requireOpenRuntime(runtime).getPluginFactory());
    }

    /**
     * Creates a runtime-aware scraper bound to an explicit shared factory.
     *
     * @param pluginFactory runtime-owned factory for root and nested construction
     */
    public Scraper(RuntimePluginFactory pluginFactory) {
        this(new RootConfigurationExecutor(requireFactory(pluginFactory)), pluginFactory);
    }

    /**
     * Guice-compatible constructor that keeps the legacy root/nested construction path.
     *
     * @param rootExecutor root {@code config} executor; may be {@code null}
     */
    public Scraper(RootConfigurationExecutor rootExecutor) {
        this(rootExecutor, null);
    }

    /**
     * Creates a scraper whose legacy nested-plugin path uses an explicit host construction port.
     *
     * @param pluginConstructionPort host-owned plugin construction adapter
     * @return scraper bound to the supplied construction port
     * @throws IllegalArgumentException when the construction port is {@code null}
     */
    public static Scraper withPluginConstructionPort(PluginConstructionPort pluginConstructionPort) {
        if (pluginConstructionPort == null) {
            throw new IllegalArgumentException("Plugin construction port is required");
        }
        return new Scraper(new RootConfigurationExecutor(null, pluginConstructionPort), null);
    }

    private Scraper(RootConfigurationExecutor rootExecutor,
                    RuntimePluginFactory pluginFactory) {
        this.rootExecutor = rootExecutor != null ? rootExecutor : new RootConfigurationExecutor();
        this.pluginFactory = pluginFactory;
    }

    /**
     * Returns the runtime-owned factory used by this scraper, when present.
     *
     * @return plugin factory, or {@code null} on the legacy compatibility path
     */
    public RuntimePluginFactory getPluginFactory() {
        return pluginFactory;
    }

    /**
     * Executes the configuration bound to {@code context}.
     *
     * <p>When this scraper owns a runtime plugin factory, that factory is bound on
     * {@code context} before root or nested construction begins.</p>
     *
     * @param context execution context carrying the configuration tree
     * @throws ScraperExecutionInterruptedException when plugin execution is interrupted
     * @throws IllegalArgumentException when the runtime-aware factory rejects an unmapped root
     * @throws IllegalStateException when runtime-aware construction or initialization fails
     */
    public void execute(final DynamicScopeContext context) {
        // Note: Session lifecycle events (Started/Completed/Failed) are now published
        // by ScraperSessionImpl, not here. This keeps concerns separated:
        // - Scraper = low-level execution engine
        // - Session = high-level lifecycle management with events

        if (pluginFactory != null && context != null) {
            context.setPluginFactory(pluginFactory);
        }

        try {
            // v2.2.x ULTRA-LEAN: Use CorePluginRegistry + PluginConfiguration instead of ProcessorFactory + IElementDef
            final PluginConfigurationTree tree = context.getConfig().getConfigurationTree();
            if (tree != null) {
                final PluginConfiguration rootConfig = tree.getConfiguration();
                if (rootConfig != null) {
                    if ("config".equals(rootConfig.getElementName())) {
                        rootExecutor.execute(tree, context);
                    } else if (pluginFactory != null) {
                        if (context.getSession() != null) {
                            context.getSession().checkpointExecution();
                        }
                        if (!SessionPluginInvocationBudget.admitBeforeConstruction(context)) {
                            context.setLocalVar("configResult", EmptyVariable.INSTANCE);
                            return;
                        }
                        try (PluginInstanceLease lease =
                                pluginFactory.create(rootConfig.getElementName(), rootConfig)) {
                            lease.execute(context);
                        }
                    } else {
                        CorePluginRegistry registry = CorePluginRegistry.getInstance();
                        Class<? extends Plugin> pluginClass =
                                registry.resolveBuiltInClasspathPlugin(
                                        rootConfig.getNamespace(),
                                        rootConfig.getElementName());

                        if (pluginClass != null) {
                            if (context.getSession() != null) {
                                context.getSession().checkpointExecution();
                            }
                            if (!SessionPluginInvocationBudget.admitBeforeConstruction(context)) {
                                context.setLocalVar("configResult", EmptyVariable.INSTANCE);
                                return;
                            }
                            Plugin plugin = pluginClass.newInstance();
                            plugin.initialize(rootConfig);
                            plugin.execute(context);
                        } else {
                            LOG.warn("Plugin class not found for root element: {}", rootConfig.getElementName());
                        }
                    }
                }
            }
        } catch (ScraperExecutionExitException e) {
            context.setLocalVar("configResult", EmptyVariable.INSTANCE);
            LOG.info("Configuration exited: {}", e.getMessage());
        } catch (InterruptedException e) {
            informListenersAboutError(e);
            Thread.currentThread().interrupt();
            throw new ScraperExecutionInterruptedException(e);
        } catch (InstantiationException | IllegalAccessException e) {
            LOG.error("Failed to create root plugin instance", e);
            informListenersAboutError(e);
        } catch (org.webharvest.plugin.exceptions.PluginException e) {
            LOG.error("Failed to initialize root plugin", e);
            informListenersAboutError(e);
        }
    }

    /**
     * Legacy callback that logs when this Scraper's execution is stopped.
     *
     * <p>This method is intentionally not auto-registered with any runtime-wide
     * event port: Scraper instances are execution-scoped, so global registration
     * would deliver another Harvester's stop event to every active Scraper.
     * Session-owned subscribers require an explicit owner-bound registration.</p>
     *
     * @param event an instance of {@link ScraperExecutionStoppedEvent}
     * @deprecated use an owner-bound execution event registration
     */
    @Deprecated
    public void onExecutionStopped(final ScraperExecutionStoppedEvent event) {
        if (LOG.isInfoEnabled()) {
            LOG.info("Configuration stopped!");
        }
    }

    /**
     * Informs listeners about execution errors.
     *
     * @param e the exception
     * @deprecated Error events are now published by ScraperSessionImpl.markFailed()
     * as SessionFailedEvent. This method is kept for backward compatibility.
     */
    @Deprecated
    public void informListenersAboutError(Exception e) {
        // Note: SessionFailedEvent is now published by ScraperSessionImpl.markFailed()
        // This method is kept for backward compatibility but no longer publishes events
        LOG.error("Scraper execution error", e);
    }

    private static CoreRuntime requireOpenRuntime(CoreRuntime runtime) {
        if (runtime == null) {
            throw new IllegalArgumentException("CoreRuntime cannot be null");
        }
        if (!runtime.isOpen()) {
            throw new IllegalStateException("CoreRuntime is closed: " + runtime.getRuntimeId());
        }
        return runtime;
    }

    private static RuntimePluginFactory requireFactory(RuntimePluginFactory pluginFactory) {
        if (pluginFactory == null) {
            throw new IllegalArgumentException("RuntimePluginFactory cannot be null");
        }
        return pluginFactory;
    }

}
