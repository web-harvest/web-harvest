/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUPTION OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.webbrowser;

import org.htmlunit.BrowserVersion;
import org.htmlunit.NicelyResynchronizingAjaxController;
import org.htmlunit.WebClient;
import org.htmlunit.html.HtmlPage;

import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.ExternalEffectDispositionAware;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.composition.RuntimeEventSubscription;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.events.SessionCancelledEvent;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.runtime.session.events.SessionFailedEvent;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebBrowser plugin for browser automation with JavaScript and AJAX support.
 * 
 * <h2>Bug #33 Fix (v2.2.1): JavaScript and AJAX Support</h2>
 * <p>
 * <strong>History:</strong> This feature existed in old architecture (r655, 2015)
 * using PhantomJS, but was lost during refactoring to new plugin system. 
 * This implementation restores the functionality using HtmlUnit.
 * </p>
 * 
 * <h2>Features:</h2>
 * <ul>
 * <li><strong>load</strong>: Load URL with full JavaScript execution and AJAX handling</li>
 * <li><strong>execute-script</strong>: Execute custom JavaScript on loaded page</li>
 * <li><strong>get-content</strong>: Get page HTML after JavaScript/AJAX execution</li>
 * <li><strong>close</strong>: Close browser instance</li>
 * </ul>
 * 
 * <h2>Attributes:</h2>
 * <ul>
 * <li><code>action</code>: Action to perform (load|execute-script|get-content|close)</li>
 * <li><code>url</code>: URL to load (required for 'load' action)</li>
 * <li><code>page</code>: Named page reference (optional, default page if not specified)</li>
 * <li><code>wait</code>: Wait time in ms for AJAX/JavaScript (default: 1000ms)</li>
 * <li><code>javascript-enabled</code>: Enable/disable JavaScript (default: true)</li>
 * </ul>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Render JavaScript-heavy page</h3>
 * <pre>
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Regular HTTP can't see JavaScript content --&gt;
 * &lt;def var="staticHtml"&gt;
 *     &lt;http url="https://spa-app.example.com"/&gt;
 * &lt;/def&gt;
 * &lt;!-- Result: Just loading spinner HTML, no actual data --&gt;
 * 
 * &lt;!-- WebBrowser executes JavaScript --&gt;
 * &lt;def var="renderedHtml"&gt;
 *     &lt;web-browser action="load" url="https://spa-app.example.com" wait="3000"/&gt;
 *     &lt;web-browser action="get-content"/&gt;
 * &lt;/def&gt;
 * &lt;!-- Result: Fully rendered page with AJAX data --&gt;
 * 
 * &lt;def var="products"&gt;
 *     &lt;xpath expression="//div[@class='product']"&gt;
 *         &lt;html-to-xml&gt;${renderedHtml}&lt;/html-to-xml&gt;
 *     &lt;/xpath&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * </pre>
 * 
 * <h3>Example 2: Single Page Application (SPA) scraping</h3>
 * <pre>
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Load SPA page --&gt;
 * &lt;web-browser action="load" url="https://spa.example.com/products" page="main" wait="4000"/&gt;
 * 
 * &lt;!-- Get rendered content --&gt;
 * &lt;def var="spaContent"&gt;
 *     &lt;web-browser action="get-content" page="main"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Extract data with XPath --&gt;
 * &lt;loop item="product"&gt;
 *     &lt;xpath expression="//div[@class='product-card']"&gt;
 *         &lt;html-to-xml&gt;${spaContent}&lt;/html-to-xml&gt;
 *     &lt;/xpath&gt;
 *     
 *     &lt;def var="title"&gt;
 *         &lt;xpath expression=".//h3/text()"&gt;${product}&lt;/xpath&gt;
 *     &lt;/def&gt;
 * &lt;/loop&gt;
 * 
 * &lt;!-- Close browser --&gt;
 * &lt;web-browser action="close" page="main"/&gt;
 * &lt;/config&gt;
 * </pre>
 * 
 * <h3>Example 3: Execute JavaScript on page</h3>
 * <pre>
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Load page --&gt;
 * &lt;web-browser action="load" url="http://example.com" page="main" wait="2000"/&gt;
 * 
 * &lt;!-- Click "Load More" button via JavaScript --&gt;
 * &lt;web-browser action="execute-script" page="main"&gt;
 *   document.querySelector('#load-more-button').click();
 * &lt;/web-browser&gt;
 * 
 * &lt;!-- Wait for AJAX --&gt;
 * &lt;sleep milliseconds="2000"/&gt;
 * 
 * &lt;!-- Get updated content --&gt;
 * &lt;def var="moreContent"&gt;
 *     &lt;web-browser action="get-content" page="main"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;web-browser action="close" page="main"/&gt;
 * &lt;/config&gt;
 * </pre>
 * 
 * <h2>When to Use</h2>
 * <ul>
 *   <li><strong>Use web-browser:</strong> JavaScript-rendered content, SPAs, AJAX, infinite scroll</li>
 *   <li><strong>Use http:</strong> Static HTML, APIs, better performance</li>
 * </ul>
 * 
 * <h2>Important Notes</h2>
 * <ul>
 *   <li><strong>Performance:</strong> Slower than {@code <http>} due to JavaScript execution</li>
 *   <li><strong>Memory:</strong> Browser engine requires more memory</li>
 *   <li><strong>Wait time:</strong> Adjust wait parameter if content not loaded</li>
 *   <li><strong>Named pages:</strong> Reuse browser instance with page attribute</li>
 * </ul>
 * 
 * <h2>Related Processors</h2>
 * <ul>
 *   <li>{@code <http>} - HTTP requests (faster, no JavaScript)</li>
 *   <li>{@code <html-to-xml>} - Parse rendered HTML</li>
 *   <li>{@code <xpath>} - Extract data from rendered page</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @since 2.1.0
 * @version 2.2.1
 */
@CorePlugin(elementName = "web-browser")
public class WebBrowserPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebBrowserPlugin.class);

    private static final String ACTION_ATT_NAME = "action";
    private static final String URL_ATT_NAME = "url";
    private static final String PAGE_ATT_NAME = "page";
    private static final String WAIT_ATT_NAME = "wait";
    private static final String JAVASCRIPT_ENABLED_ATT_NAME = "javascript-enabled";

    // Browser state belongs to one scraper session, never to the JVM globally.
    private static final Map<String, BrowserSessionState> SESSION_PAGES = new ConcurrentHashMap<>();

    // Compatibility for callers that construct a context without a ScraperSession.
    // Weak keys avoid retaining those contexts after their execution is discarded.
    private static final Map<DynamicScopeContext, BrowserSessionState> CONTEXT_PAGES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static BrowserSessionState getBrowserSessionState(DynamicScopeContext context) {
        if (context == null) {
            throw new IllegalArgumentException("Execution context cannot be null");
        }

        ScraperSession session = context.getSession();
        ExecutionResourceAccess resourceAccess = context.getResourceAccess();
        String sessionId = session != null ? session.getSessionId()
            : resourceAccess != null ? resourceAccess.getOwner().getSessionId() : null;
        if (resourceAccess != null && session != null
                && !sessionId.equals(resourceAccess.getOwner().getSessionId())) {
            throw new IllegalStateException("Browser session does not match its execution resource owner");
        }
        if (sessionId == null || sessionId.trim().isEmpty()) {
            synchronized (CONTEXT_PAGES) {
                return CONTEXT_PAGES.computeIfAbsent(
                    context, ignored -> new BrowserSessionState(null, null, null, null));
            }
        }

        String stateKey = resourceAccess != null ? resourceAccess.getOwner().toString() : sessionId;
        BrowserSessionState state = SESSION_PAGES.computeIfAbsent(
            stateKey, ignored -> new BrowserSessionState(
                stateKey, sessionId, context.getEventPort(), resourceAccess));
        if (resourceAccess != null && !resourceAccess.getOwner().equals(state.getOwner())) {
            throw new IllegalStateException("Browser state belongs to another execution owner");
        }
        // Covers terminal/termination races with computeIfAbsent before the
        // mapping is published. A closed state must never be reused.
        if (state.isClosed() || session != null && session.getStatus().isTerminal()) {
            state.close();
            SESSION_PAGES.remove(stateKey, state);
            throw new IllegalStateException("Browser session is no longer active");
        }
        return state;
    }

    private static final class BrowserSessionState {
        private final String stateKey;
        private final String sessionId;
        private final RuntimeEventPort eventPort;
        private final List<RuntimeEventSubscription> sessionSubscriptions = new ArrayList<>();
        private final ExecutionOwner owner;
        private final ExecutionResourceAccess.ResourceHandle resourceHandle;
        private final Map<String, BrowserPage> namedPages = new HashMap<>();
        private BrowserPage defaultPage;
        private boolean aborted;
        private boolean closed;

        private BrowserSessionState(String stateKey, String sessionId, RuntimeEventPort eventPort,
                                     ExecutionResourceAccess resourceAccess) {
            this.stateKey = stateKey;
            this.sessionId = sessionId;
            this.owner = resourceAccess != null ? resourceAccess.getOwner() : null;
            if (resourceAccess != null) {
                this.eventPort = null;
                this.resourceHandle = resourceAccess.registerSessionResource(
                    "web-browser-session-" + owner.toString(), this::abort, this::close);
            } else {
                this.eventPort = eventPort;
                this.resourceHandle = null;
                if (eventPort != null && sessionId != null) {
                    sessionSubscriptions.add(eventPort.subscribe(
                        SessionCompletedEvent.class,
                        event -> onSessionCompleted((SessionCompletedEvent) event)));
                    sessionSubscriptions.add(eventPort.subscribe(
                        SessionFailedEvent.class,
                        event -> onSessionFailed((SessionFailedEvent) event)));
                    sessionSubscriptions.add(eventPort.subscribe(
                        SessionCancelledEvent.class,
                        event -> onSessionCancelled((SessionCancelledEvent) event)));
                }
            }
        }

        private ExecutionOwner getOwner() {
            return owner;
        }

        private synchronized boolean isClosed() {
            return aborted || closed;
        }

        private synchronized ExecutionResourceAccess.Lease acquire() {
            if (aborted || closed) {
                throw new IllegalStateException("Browser session is no longer active");
            }
            return resourceHandle != null ? resourceHandle.acquire() : () -> { };
        }

        /**
         * Publishes a replacement page and acquires its first use atomically.
         * The replaced client is closed immediately only when it has no active
         * page operations; otherwise its final page lease performs the close.
         */
        private PageLease putAndAcquire(String pageName, WebClient client) {
            BrowserPage current = new BrowserPage(client);
            WebClient closeNow = null;
            boolean rejected;
            synchronized (this) {
                rejected = aborted || closed;
                if (rejected) {
                    closeNow = client;
                } else {
                    BrowserPage previous = pageName != null && !pageName.isEmpty()
                        ? namedPages.put(pageName, current) : defaultPage;
                    if (pageName == null || pageName.isEmpty()) {
                        defaultPage = current;
                    }
                    current.activeUses++;
                    if (previous != null) {
                        closeNow = requestPageCloseLocked(previous);
                    }
                }
            }
            try {
                closeClient(closeNow);
            } catch (RuntimeException closeFailure) {
                if (!rejected) {
                    releasePage(current);
                }
                throw closeFailure;
            }
            if (rejected) {
                throw new IllegalStateException("Browser session is no longer active");
            }
            return new PageLease(this, current);
        }

        private synchronized PageLease acquirePage(String pageName) {
            if (aborted || closed) {
                return null;
            }
            BrowserPage page = pageName != null && !pageName.isEmpty()
                ? namedPages.get(pageName) : defaultPage;
            if (page == null || page.closeRequested || page.closed) {
                return null;
            }
            page.activeUses++;
            return new PageLease(this, page);
        }

        /**
         * Removes a page from future lookup immediately, but defers WebClient.close()
         * until all operations that already acquired this exact page have returned.
         */
        private boolean removePage(String pageName, BrowserPage expectedPage) {
            WebClient closeNow = null;
            synchronized (this) {
                BrowserPage page = pageName != null && !pageName.isEmpty()
                    ? namedPages.get(pageName) : defaultPage;
                if (page == null || expectedPage != null && page != expectedPage) {
                    return false;
                }
                if (pageName != null && !pageName.isEmpty()) {
                    namedPages.remove(pageName, page);
                } else {
                    defaultPage = null;
                }
                closeNow = requestPageCloseLocked(page);
            }
            closeClient(closeNow);
            return true;
        }

        private WebClient requestPageCloseLocked(BrowserPage page) {
            page.closeRequested = true;
            if (page.activeUses == 0 && !page.closed) {
                page.closed = true;
                return page.client;
            }
            return null;
        }

        private void releasePage(BrowserPage page) {
            WebClient closeNow = null;
            synchronized (this) {
                if (page.activeUses <= 0) {
                    throw new IllegalStateException("Browser page lease underflow");
                }
                page.activeUses--;
                if (page.activeUses == 0 && page.closeRequested && !page.closed) {
                    page.closed = true;
                    closeNow = page.client;
                }
            }
            closeClient(closeNow);
        }

        private void abort() {
            List<WebClient> toClose;
            synchronized (this) {
                if (aborted || closed) {
                    return;
                }
                aborted = true;
                toClose = detachAllPagesLocked(true);
            }
            closeClients(toClose);
        }

        private void close() {
            RuntimeException failure = null;
            List<WebClient> toClose;
            synchronized (this) {
                if (closed) {
                    return;
                }
                closed = true;
                aborted = true;
                // Normal retirement happens after all resource leases drain. For
                // legacy event-port users, active page leases still defer final close.
                toClose = detachAllPagesLocked(false);
            }
            try {
                closeClients(toClose);
            } catch (RuntimeException closeFailure) {
                failure = closeFailure;
            }
            for (RuntimeEventSubscription subscription : sessionSubscriptions) {
                try {
                    subscription.close();
                } catch (RuntimeException unregisterFailure) {
                    if (failure == null) {
                        failure = unregisterFailure;
                    } else {
                        failure.addSuppressed(unregisterFailure);
                    }
                }
            }
            sessionSubscriptions.clear();
            if (stateKey != null) {
                SESSION_PAGES.remove(stateKey, this);
            }
            if (failure != null) {
                throw failure;
            }
        }

        private List<WebClient> detachAllPagesLocked(boolean force) {
            List<WebClient> toClose = new java.util.ArrayList<>();
            if (defaultPage != null) {
                WebClient client = force ? forceClosePageLocked(defaultPage)
                    : requestPageCloseLocked(defaultPage);
                if (client != null) {
                    toClose.add(client);
                }
                defaultPage = null;
            }
            for (BrowserPage page : namedPages.values()) {
                WebClient client = force ? forceClosePageLocked(page) : requestPageCloseLocked(page);
                if (client != null) {
                    toClose.add(client);
                }
            }
            namedPages.clear();
            return toClose;
        }

        private WebClient forceClosePageLocked(BrowserPage page) {
            page.closeRequested = true;
            if (page.closed) {
                return null;
            }
            page.closed = true;
            return page.client;
        }

        private void closeClients(List<WebClient> clients) {
            RuntimeException failure = null;
            for (WebClient client : clients) {
                try {
                    client.close();
                } catch (RuntimeException closeFailure) {
                    if (failure == null) {
                        failure = closeFailure;
                    } else {
                        failure.addSuppressed(closeFailure);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }

        private void closeClient(WebClient client) {
            if (client != null) {
                client.close();
            }
        }

        public void onSessionCompleted(SessionCompletedEvent event) {
            if (sessionId != null && sessionId.equals(event.getSessionId())) {
                close();
            }
        }

        public void onSessionFailed(SessionFailedEvent event) {
            if (sessionId != null && sessionId.equals(event.getSessionId())) {
                close();
            }
        }

        public void onSessionCancelled(SessionCancelledEvent event) {
            if (sessionId != null && sessionId.equals(event.getSessionId())) {
                abort();
                close();
            }
        }
    }

    private static final class BrowserPage {
        private final WebClient client;
        private int activeUses;
        private boolean closeRequested;
        private boolean closed;

        private BrowserPage(WebClient client) {
            this.client = client;
        }
    }

    private static final class PageLease implements AutoCloseable {
        private final BrowserSessionState state;
        private final BrowserPage page;
        private boolean released;

        private PageLease(BrowserSessionState state, BrowserPage page) {
            this.state = state;
            this.page = page;
        }

        private WebClient getClient() {
            return page.client;
        }

        @Override
        public void close() {
            synchronized (this) {
                if (released) {
                    return;
                }
                released = true;
            }
            state.releasePage(page);
        }
    }

    private static final PluginMetadata METADATA = new PluginMetadata() {
        @Override
        public String getId() {
            return "web-browser";
        }

        @Override
        public String getName() {
            return "Web Browser Plugin";
        }

        @Override
        public String getDescription() {
            return "Plugin for web browser automation with JavaScript and AJAX support (HtmlUnit)";
        }

        @Override
        public String getVersion() {
            return "2.2.1";
        }

        @Override
        public String getClassName() {
            return WebBrowserPlugin.class.getName();
        }

        @Override
        public boolean isCorePlugin() {
            return true;
        }

        @Override
        public String getElementName() {
            return "web-browser";
        }

        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }

        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        @Override
        public String[] getTags() {
            return new String[]{"browser", "javascript", "ajax", "automation"};
        }

        @Override
        public String getCategory() {
            return "Browser";
        }

        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new PluginConfigurationSchema() {
                @Override
                public AttributeDefinition[] getAttributeDefinitions() {
                    return new AttributeDefinition[0];
                }

                @Override
                public String[] getRequiredAttributes() {
                    return new String[]{ACTION_ATT_NAME};
                }

                @Override
                public String[] getOptionalAttributes() {
                    return new String[]{URL_ATT_NAME, PAGE_ATT_NAME, WAIT_ATT_NAME, JAVASCRIPT_ENABLED_ATT_NAME};
                }

                @Override
                public String getVersion() {
                    return "2.2.1";
                }

                @Override
                public boolean allowsBody() {
                    return true;
                }

                @Override
                public String[] getRequiredSubElements() {
                    return new String[0];
                }

                @Override
                public String[] getAllowedSubElements() {
                    return new String[0];
                }

                @Override
                public AttributeDefinition getAttribute(String name) {
                    return null;
                }

                @Override
                public void validate(PluginConfiguration configuration) throws PluginValidationException {
                    if (configuration == null) {
                        throw new PluginValidationException("Configuration cannot be null");
                    }
                    
                    String[] required = getRequiredAttributes();
                    for (String attr : required) {
                        if (configuration.getProperty(attr) == null || configuration.getProperty(attr).trim().isEmpty()) {
                            throw new PluginValidationException("Required attribute '" + attr + "' is missing or empty");
                        }
                    }
                }
            };
        }
    };

    /**
     * Returns the metadata used to register and describe the WebBrowser plugin.
     *
     * @return WebBrowser plugin metadata
     */
    @Override
    public PluginMetadata getMetadata() {
        return METADATA;
    }

    /**
     * Returns the WebBrowser configuration schema.
     * The schema requires an action and permits URL, page name, wait duration
     * and JavaScript-enabled attributes; it also permits a plugin body.
     *
     * @return WebBrowser configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return METADATA.getConfigurationSchema();
    }

    /**
     * Validates the supplied configuration before the plugin can execute.
     *
     * @param configuration plugin configuration to initialize
     * @throws PluginException if the configuration is invalid
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        doValidateConfiguration(configuration);
    }

    /**
     * Validates the configuration against the WebBrowser plugin schema.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException if the configuration is null or violates the schema
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        getConfigurationSchema().validate(configuration);
    }

    /**
     * Executes the configured browser action within the owner-bound browser session.
     *
     * @param context execution context providing the session, deadline and resource access
     * @return result produced by the configured browser action
     * @throws InterruptedException if execution is interrupted
     * @throws RuntimeException if the operation fails, the deadline expires or the browser session closes
     * @throws BrowserEffectException if JavaScript dispatch began but its external effect outcome is unknown
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        String action = config.getProperty(ACTION_ATT_NAME);
        String url = config.getProperty(URL_ATT_NAME, "");
        String pageName = config.getProperty(PAGE_ATT_NAME);
        String waitStr = config.getProperty(WAIT_ATT_NAME, "1000");
        String javascriptEnabledStr = config.getProperty(JAVASCRIPT_ENABLED_ATT_NAME, "true");
        
        int waitTime;
        try {
            waitTime = Integer.parseInt(waitStr);
        } catch (NumberFormatException e) {
            waitTime = 1000;
        }
        
        boolean javascriptEnabled = "true".equalsIgnoreCase(javascriptEnabledStr) 
            || "yes".equalsIgnoreCase(javascriptEnabledStr);
        
        LOGGER.debug("WebBrowser Plugin - Action: " + action + ", URL: " + url + 
            ", Page: " + pageName + ", Wait: " + waitTime + "ms");
        
        ScriptEffectTracker scriptEffect = new ScriptEffectTracker();
        try {
            requireDeadline(context);
            BrowserSessionState state = getBrowserSessionState(context);
            try (ExecutionResourceAccess.Lease lease = state.acquire()) {
                Variable result = executeAction(action, url, pageName, waitTime, javascriptEnabled, context,
                    scriptEffect);
                requireDeadline(context);
                if (state.isClosed()) {
                    throw new IllegalStateException("Browser session terminated during the operation");
                }
                return result;
            }
        } catch (ScraperExecutionExitException exit) {
            attachUnknownDispositionIfDispatched(scriptEffect, exit);
            throw exit;
        } catch (InterruptedException e) {
            attachUnknownDispositionIfDispatched(scriptEffect, e);
            throw e;
        } catch (Exception e) {
            ScraperExecutionExitException executionExit = findExecutionExitException(e);
            if (executionExit != null) {
                attachUnknownDispositionIfDispatched(scriptEffect, executionExit);
                throw executionExit;
            }
            InterruptedException interruption = interruptionFrom(e, "Browser operation interrupted");
            if (interruption != null) {
                attachUnknownDispositionIfDispatched(scriptEffect, interruption);
                throw interruption;
            }
            LOGGER.error("Error in webbrowser plugin", e);
            if (scriptEffect.wasDispatched()) {
                throw new BrowserEffectException("Browser script outcome is unknown after dispatch", e);
            }
            throw new RuntimeException("Error in webbrowser plugin: " + e.getMessage(), e);
        }
    }

    private Variable executeAction(String action, String url, String pageName, 
                                   int waitTime, boolean javascriptEnabled,
                                   DynamicScopeContext context, ScriptEffectTracker scriptEffect) 
            throws PluginException, InterruptedException {
        
        if ("load".equalsIgnoreCase(action)) {
            return handleLoad(url, pageName, waitTime, javascriptEnabled, context);
        } else if ("execute-script".equalsIgnoreCase(action)) {
            return handleExecuteScript(pageName, waitTime, context, scriptEffect);
        } else if ("get-content".equalsIgnoreCase(action)) {
            return handleGetContent(pageName, context);
        } else if ("close".equalsIgnoreCase(action)) {
            return handleClose(pageName, context);
        } else {
            throw new PluginException("Unsupported WebBrowser action: " + action + 
                ". Supported: load, execute-script, get-content, close");
        }
    }

    /**
     * Load URL with JavaScript and AJAX support.
     * 
     * <p>Bug #33 Fix: Uses HtmlUnit to fully execute JavaScript and wait for AJAX.</p>
     */
    private Variable handleLoad(String url, String pageName, int waitTime, boolean javascriptEnabled,
                                DynamicScopeContext context) throws PluginException, InterruptedException {
        LOGGER.info("WebBrowser load: " + url + " (page: " + pageName + 
            ", wait: " + waitTime + "ms, js: " + javascriptEnabled + ")");
        
        if (url == null || url.trim().isEmpty()) {
            throw new PluginException("URL is required for load action");
        }
        
        // Validate URL format
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new PluginException("Invalid URL format: " + url);
        }
        
        BrowserSessionState state = getBrowserSessionState(context);
        WebClient webClient = createWebClient(javascriptEnabled);
        // Publish and lease the new page before navigation. A concurrent explicit
        // close/replacement can remove it from lookup, but cannot close the client
        // until this navigation releases its page lease. Session abort remains forceful.
        PageLease pageLease = state.putAndAcquire(pageName, webClient);
        boolean loaded = false;
        try (PageLease ignored = pageLease) {
            try {
                LOGGER.debug("Loading page: {}", url);
                applyRemainingTimeout(webClient, context);
                HtmlPage page = webClient.getPage(url);
                requireDeadline(context);

                if (javascriptEnabled && waitTime > 0) {
                    long backgroundWait = remainingWaitMillis(context, waitTime);
                    if (backgroundWait > 0L) {
                        applyRemainingTimeout(webClient, context);
                        LOGGER.debug("Waiting {}ms for JavaScript/AJAX", backgroundWait);
                        webClient.waitForBackgroundJavaScript(backgroundWait);
                    }
                    requireDeadline(context);
                    long settleWait = remainingWaitMillis(context, waitTime);
                    if (settleWait > 0L) {
                        Thread.sleep(settleWait);
                    }
                    requireDeadline(context);
                }

                String content = page.asXml();
                LOGGER.debug("Page loaded successfully, content length: {} chars", content.length());
                loaded = true;
                return new NodeVariable(content);
            } catch (IOException e) {
                throw new PluginException("Failed to load page: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } finally {
                if (!loaded) {
                    state.removePage(pageName, pageLease.page);
                }
            }
        }
    }

    /**
     * Execute JavaScript on loaded page.
     * 
     * <p>Bug #33 Fix: Executes custom JavaScript and returns result.</p>
     */
    private Variable handleExecuteScript(String pageName, int waitTime, DynamicScopeContext context,
                                         ScriptEffectTracker scriptEffect)
            throws PluginException, InterruptedException {
        LOGGER.info("WebBrowser execute-script (page: {})", pageName);
        
        PageLease pageLease = getBrowserSessionState(context).acquirePage(pageName);
        if (pageLease == null) {
            throw new PluginException("Page '" + (pageName != null ? pageName : "default")
                + "' not found. Use 'load' action first.");
        }
        try (PageLease ignored = pageLease) {
            WebClient webClient = pageLease.getClient();
            Variable bodyVariable = super.executeBody(context);
            String javascriptCode = bodyVariable != null ? bodyVariable.toString() : "";
            if (javascriptCode.trim().isEmpty()) {
                throw new PluginException("JavaScript code is required for execute-script action");
            }
            try {
                applyRemainingTimeout(webClient, context);
                HtmlPage page = (HtmlPage) webClient.getCurrentWindow().getEnclosedPage();
                LOGGER.debug("Executing JavaScript: {}",
                    javascriptCode.substring(0, Math.min(100, javascriptCode.length())));
                scriptEffect.markDispatchStarted();
                Object result = page.executeJavaScript(javascriptCode).getJavaScriptResult();
                requireDeadline(context);
                if (waitTime > 0) {
                    long backgroundWait = remainingWaitMillis(context, waitTime);
                    if (backgroundWait > 0L) {
                        applyRemainingTimeout(webClient, context);
                        LOGGER.debug("Waiting {}ms for AJAX after script execution", backgroundWait);
                        webClient.waitForBackgroundJavaScript(backgroundWait);
                    }
                    requireDeadline(context);
                    long settleWait = remainingWaitMillis(context, waitTime);
                    if (settleWait > 0L) {
                        Thread.sleep(settleWait);
                    }
                    requireDeadline(context);
                }
                String resultStr = result != null ? result.toString() : "";
                LOGGER.debug("JavaScript execution result: {}", resultStr);
                return new NodeVariable(resultStr);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                throw new PluginException("Failed to execute JavaScript: " + e.getMessage(), e);
            }
        }
    }

    /**
     * Get current page content (after JavaScript/AJAX).
     * 
     * <p>Bug #33 Fix: Returns fully rendered HTML after all dynamic content loaded.</p>
     */
    private Variable handleGetContent(String pageName, DynamicScopeContext context)
            throws PluginException, InterruptedException {
        LOGGER.info("WebBrowser get-content (page: {})", pageName);
        
        PageLease pageLease = getBrowserSessionState(context).acquirePage(pageName);
        if (pageLease == null) {
            throw new PluginException("Page '" + (pageName != null ? pageName : "default")
                + "' not found. Use 'load' action first.");
        }
        try (PageLease ignored = pageLease) {
            try {
                HtmlPage page = (HtmlPage) pageLease.getClient().getCurrentWindow().getEnclosedPage();
                String content = page.asXml();
                LOGGER.debug("Retrieved content, length: {} chars", content.length());
                return new NodeVariable(content);
            } catch (ScraperExecutionExitException exit) {
                throw exit;
            } catch (Exception e) {
                rethrowExecutionExitIfPresent(e);
                InterruptedException interruption = interruptionFrom(e, "Browser get-content interrupted");
                if (interruption != null) {
                    throw interruption;
                }
                throw new PluginException("Failed to get content: " + e.getMessage(), e);
            }
        }
    }

    /**
     * Tracks whether this browser action crossed the JavaScript dispatch boundary.
     *
     * <p>Once dispatch starts, failures cannot establish whether page-side or
     * asynchronous effects were committed.</p>
     */
    static final class ScriptEffectTracker {
        private boolean dispatchStarted;

        /** Marks the point immediately before invoking HtmlUnit JavaScript execution. */
        void markDispatchStarted() {
            dispatchStarted = true;
        }

        /**
         * Returns whether JavaScript dispatch may have begun.
         *
         * @return {@code true} after the dispatch boundary has been crossed
         */
        boolean wasDispatched() {
            return dispatchStarted;
        }
    }

    /**
     * Attaches UNKNOWN effect evidence without replacing the original control-flow throwable.
     *
     * @param tracker script dispatch tracker
     * @param failure original interruption or execution-exit signal
     */
    static void attachUnknownDispositionIfDispatched(ScriptEffectTracker tracker, Throwable failure) {
        if (tracker == null || !tracker.wasDispatched() || failure == null) {
            return;
        }
        for (Throwable suppressed : failure.getSuppressed()) {
            if (suppressed instanceof ExternalEffectDispositionAware) {
                return;
            }
        }
        failure.addSuppressed(new BrowserEffectEvidence());
    }

    /**
     * Carries UNKNOWN effect evidence when a browser script fails after dispatch.
     */
    private static final class BrowserEffectException extends RuntimeException
            implements ExternalEffectDispositionAware {
        private static final long serialVersionUID = 1L;

        private BrowserEffectException(String message, Throwable cause) {
            super(message, cause);
        }

        @Override
        public ExternalEffectDisposition getExternalEffectDisposition() {
            return ExternalEffectDisposition.UNKNOWN;
        }
    }

    /**
     * Suppressed marker used when the original throwable must remain the control-flow signal.
     */
    private static final class BrowserEffectEvidence extends Exception
            implements ExternalEffectDispositionAware {
        private static final long serialVersionUID = 1L;

        private BrowserEffectEvidence() {
            super("Browser JavaScript dispatch began; external effect outcome is unknown");
        }

        @Override
        public ExternalEffectDisposition getExternalEffectDisposition() {
            return ExternalEffectDisposition.UNKNOWN;
        }
    }

    static void rethrowExecutionExitIfPresent(Throwable failure) {
        ScraperExecutionExitException exit = findExecutionExitException(failure);
        if (exit != null) {
            throw exit;
        }
    }

    static ScraperExecutionExitException findExecutionExitException(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof ScraperExecutionExitException) {
                return (ScraperExecutionExitException) current;
            }
            current = current.getCause();
        }
        return null;
    }

    static InterruptedException findInterruptedException(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof InterruptedException) {
                return (InterruptedException) current;
            }
            current = current.getCause();
        }
        return null;
    }

    static InterruptedException interruptionFrom(Throwable failure, String message) {
        InterruptedException interruption = findInterruptedException(failure);
        if (interruption != null) {
            Thread.currentThread().interrupt();
            return interruption;
        }
        if (Thread.currentThread().isInterrupted()) {
            InterruptedException interrupted = new InterruptedException(message);
            interrupted.initCause(failure);
            return interrupted;
        }
        return null;
    }

    /**
     * Close browser instance.
     */
    private Variable handleClose(String pageName, DynamicScopeContext context) throws PluginException {
        LOGGER.info("WebBrowser close (page: {})", pageName);
        
        BrowserSessionState state = getBrowserSessionState(context);
        boolean removed = state.removePage(pageName, null);
        if (removed) {
            LOGGER.debug("Requested browser page close in the current scraper session: {}",
                pageName != null && !pageName.isEmpty() ? pageName : "default");
        } else {
            LOGGER.warn("Page '{}' not found, nothing to close", pageName != null ? pageName : "default");
        }
        
        return EmptyVariable.INSTANCE;
    }

    /**
     * Applies the remaining owner-bound execution budget to HtmlUnit network I/O
     * and synchronous JavaScript execution. HtmlUnit accepts millisecond timeouts, so a positive sub-millisecond budget
     * is represented as 1 ms; the execution owner's resource abort remains the
     * authoritative deadline enforcement mechanism.
     */
    static void applyRemainingTimeout(WebClient webClient, DynamicScopeContext context) {
        int timeout = timeoutMillis(
            context == null ? null : context.getExecutionDeadline(), 30_000);
        webClient.getOptions().setTimeout(timeout);
        webClient.setJavaScriptTimeout(timeout);
    }

    static int timeoutMillis(ExecutionDeadline deadline, int configuredMillis) {
        if (deadline == null || !deadline.isBounded()) {
            return configuredMillis;
        }
        long remainingNanos = deadline.remainingNanos();
        if (remainingNanos <= 0L) {
            throw new IllegalStateException("Execution deadline expired during browser operation");
        }
        long remainingMillis = Math.max(1L, remainingNanos / 1_000_000L);
        return (int) Math.min(configuredMillis, remainingMillis);
    }

    private static long remainingWaitMillis(DynamicScopeContext context, long requestedMillis) {
        if (requestedMillis <= 0L) {
            return 0L;
        }
        ExecutionDeadline deadline = context == null ? null : context.getExecutionDeadline();
        if (deadline == null || !deadline.isBounded()) {
            return requestedMillis;
        }
        long remainingNanos = deadline.remainingNanos();
        if (remainingNanos <= 0L) {
            throw new IllegalStateException("Execution deadline expired during browser wait");
        }
        return Math.min(requestedMillis, remainingNanos / 1_000_000L);
    }

    private static void requireDeadline(DynamicScopeContext context) {
        ExecutionDeadline deadline = context == null ? null : context.getExecutionDeadline();
        if (deadline != null && deadline.isExpired()) {
            throw new IllegalStateException("Execution deadline expired during browser operation");
        }
    }

    /**
     * Create configured WebClient.
     * 
     * <p>Bug #33 Fix: Configured for JavaScript/AJAX support.</p>
     */
    private WebClient createWebClient(boolean javascriptEnabled) {
        // Use Chrome browser version for best compatibility
        WebClient webClient = new WebClient(BrowserVersion.CHROME);
        
        // Configure JavaScript
        webClient.getOptions().setJavaScriptEnabled(javascriptEnabled);
        
        // Configure AJAX controller
        webClient.setAjaxController(new NicelyResynchronizingAjaxController());
        
        // Disable CSS (faster, not needed for scraping)
        webClient.getOptions().setCssEnabled(false);
        
        // Throw exceptions on failing status codes (404, 500, etc.)
        webClient.getOptions().setThrowExceptionOnFailingStatusCode(true);
        
        // Don't throw exceptions on script errors (many sites have non-critical errors)
        webClient.getOptions().setThrowExceptionOnScriptError(false);
        
        // Disable redirects (we want to handle them explicitly)
        webClient.getOptions().setRedirectEnabled(true);
        
        // Set timeout (30 seconds)
        webClient.getOptions().setTimeout(30000);
        
        LOGGER.debug("Created WebClient (JavaScript: {}, Browser: Chrome)", javascriptEnabled);
        
        return webClient;
    }

    /**
     * Cleanup method - close all open browsers.
     */
    public static void closeAllPages() {
        LOGGER.info("Closing all WebBrowser pages (explicit global shutdown)");
        for (BrowserSessionState state : SESSION_PAGES.values()) {
            state.close();
        }
        SESSION_PAGES.clear();

        synchronized (CONTEXT_PAGES) {
            for (BrowserSessionState state : CONTEXT_PAGES.values()) {
                state.close();
            }
            CONTEXT_PAGES.clear();
        }
        LOGGER.info("All WebBrowser pages closed");
    }
}
