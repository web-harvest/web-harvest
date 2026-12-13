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

/**
 * Contract for executing a configured scraping flow within a per-execution
 * {@link DynamicScopeContext}.
 *
 * <p>Implementations receive the dynamic context prepared by the harvester and
 * perform the configured scraping work using that context. Execution failures
 * may be propagated to the caller as unchecked exceptions.</p>
 *
 * The optional Guice adapter supplies a concrete harvester implementation.
 * @see DynamicScopeContext
 */
public interface WebScraper {

    /**
     * Executes the configured scraping flow in the supplied dynamic context.
     *
     * @param context dynamic scope context for this scraper execution
     */
    void execute(DynamicScopeContext context);

    /**
     * Notifies legacy error listeners that scraper execution failed.
     *
     * @param e exception describing the execution failure
     * @deprecated Retained for compatibility with legacy integrations. New code should use
     *             the normal execution failure and exception-propagation path instead.
     */
    @Deprecated
    void informListenersAboutError(Exception e);

}
