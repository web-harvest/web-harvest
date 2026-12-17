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

import org.webharvest.plugin.Plugin;

/**
 * Host-neutral construction port for plugin implementation classes.
 *
 * <p>Adapters may resolve dependencies through Guice, Spring or manual wiring.
 * Core must not require a container type on this contract. The returned plugin
 * is not initialized; callers invoke {@link Plugin#initialize} after
 * construction. A runtime requires a fresh object for every invocation and
 * rejects reuse of a previously leased instance.</p>
 */
@FunctionalInterface
public interface PluginConstructionPort {

    /**
     * Creates one uninitialized plugin instance of {@code pluginClass}.
     *
     * @param pluginClass non-null plugin implementation class
     * @return newly constructed plugin instance
     * @throws IllegalArgumentException when {@code pluginClass} is {@code null}
     * @throws IllegalStateException when construction fails
     */
    Plugin create(Class<? extends Plugin> pluginClass);
}
