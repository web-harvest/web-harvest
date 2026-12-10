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

package org.webharvest.runtime.service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Framework-neutral lifecycle boundary for registrations associated with one service runtime.
 *
 * <p>Host adapters own the registrations they create and expose only retirement
 * and diagnostic state to the service. The service does not depend on the host
 * registration implementation.</p>
 */
public interface RuntimeRegistrationLifecycle {

    /**
     * Stops registration admission and completes when tracked registrations retire.
     *
     * @return completion stage for registration retirement
     */
    CompletionStage<Void> closeAsync();

    /** @return number of subscriber registrations still awaiting retirement */
    int getSubscriberRegistrationCount();

    /** @return number of ScrapingAware registrations still awaiting retirement */
    int getScrapingAwareRegistrationCount();

    /** @return whether registration admission has been stopped */
    boolean isCloseRequested();

    /**
     * Creates an isolated no-op lifecycle for plain-Java service composition.
     *
     * @return a fresh no-op lifecycle
     */
    static RuntimeRegistrationLifecycle none() {
        return new RuntimeRegistrationLifecycle() {
            private volatile boolean closeRequested;

            @Override
            public CompletionStage<Void> closeAsync() {
                closeRequested = true;
                return CompletableFuture.completedFuture(null);
            }

            @Override public int getSubscriberRegistrationCount() { return 0; }
            @Override public int getScrapingAwareRegistrationCount() { return 0; }
            @Override public boolean isCloseRequested() { return closeRequested; }
        };
    }
}
