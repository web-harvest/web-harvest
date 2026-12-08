/*
 * Copyright (c) 2006-2026 the original author or authors.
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
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.runtime.composition;

import java.util.Objects;

import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.core.HttpPlugin;
import org.webharvest.plugin.services.HttpService;
import org.webharvest.plugin.services.HttpServiceImpl;
import org.webharvest.runtime.resource.RuntimeResourceManager;

/**
 * Typed, runtime-scoped services supplied to built-in Core plugins.
 *
 * <p>The service set is deliberately separate from {@link RuntimePluginFactory}:
 * the factory remains generic and delegates construction through the host's
 * {@link PluginConstructionPort}. This class decorates that port with the
 * narrow built-in service bindings currently required by plain-Java runtime
 * composition.</p>
 *
 * <p>The default HTTP service is created lazily and registered with the supplied
 * resource manager. A runtime-created manager is retired by {@link CoreRuntime};
 * a host-supplied manager remains borrowed and its host is responsible for
 * closing the registered service. If a host construction adapter already
 * supplies an HTTP service to {@link HttpPlugin}, that service is preserved and
 * the default service is never created.</p>
 */
public final class RuntimeBuiltInServices {

    private final RuntimeResourceManager resourceManager;
    private HttpService httpService;

    RuntimeBuiltInServices(RuntimeResourceManager resourceManager) {
        this.resourceManager = Objects.requireNonNull(
            resourceManager, "Runtime resource manager cannot be null");
    }

    /**
     * Returns the default HTTP service, creating and registering it on first use.
     *
     * @return runtime-scoped HTTP service
     */
    public synchronized HttpService getHttpService() {
        if (httpService == null) {
            httpService = new HttpServiceImpl(resourceManager);
        }
        return httpService;
    }

    /**
     * Decorates a host construction port with the typed built-in service bindings.
     *
     * <p>The host port remains borrowed and is still responsible for its own
     * dependencies and lifecycle. The runtime HTTP service is supplied only
     * when an {@link HttpPlugin} does not already have a host-provided service.</p>
     *
     * @param delegate host or reflective plugin construction port
     * @return construction port that adds runtime-owned built-in service bindings
     */
    PluginConstructionPort decorate(PluginConstructionPort delegate) {
        Objects.requireNonNull(delegate, "Construction port cannot be null");
        return pluginClass -> {
            Plugin plugin = delegate.create(pluginClass);
            if (plugin instanceof HttpPlugin) {
                ((HttpPlugin) plugin).setHttpServiceIfAbsent(this::getHttpService);
            }
            return plugin;
        };
    }
}
