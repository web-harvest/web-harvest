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

/**
 * Framework-neutral synchronous event/notification port owned by one Core runtime.
 *
 * <p>Delivery is in-process and synchronous on the publishing thread. Listener
 * failures must not prevent remaining listeners from receiving the same event.
 * Optional adapters may bridge this port to Guava {@code EventBus} or another
 * host event system; Core contracts must not require those frameworks.</p>
 */
public interface RuntimeEventPort extends AutoCloseable {

    /**
     * Publishes {@code event} to every active subscription whose registered type
     * is assignable from the event's runtime class.
     *
     * @param event non-null event payload
     * @throws IllegalArgumentException when {@code event} is {@code null}
     * @throws IllegalStateException when this port has been closed
     */
    void publish(Object event);

    /**
     * Registers a listener for events assignable to {@code eventType}.
     *
     * @param eventType non-null event class or interface
     * @param listener non-null listener
     * @return subscription handle used to cancel delivery
     * @throws IllegalArgumentException when either argument is {@code null}
     * @throws IllegalStateException when this port has been closed
     */
    RuntimeEventSubscription subscribe(Class<?> eventType, RuntimeEventListener listener);

    /**
     * Returns whether this port still accepts publish and subscribe calls.
     *
     * @return {@code true} when open
     */
    boolean isOpen();

    /**
     * Closes this port, cancels outstanding subscriptions and rejects further use.
     */
    @Override
    void close();
}
