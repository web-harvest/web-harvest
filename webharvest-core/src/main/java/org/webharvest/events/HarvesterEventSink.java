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

package org.webharvest.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.Harvester;
import org.webharvest.Registry;
import org.webharvest.runtime.composition.RuntimeEventPort;

import com.google.inject.Inject;

/**
 * Implementation of {@link EventSink} for Harvester-scoped events on the
 * runtime-shared {@link RuntimeEventPort}. The registry records which Harvesters
 * have an active execution route to that runtime port. Publishing an event for an
 * inactive or unknown Harvester fails with {@link IllegalStateException}.
 * The registry implementation must be thread-safe for concurrent sessions.
 *
 * @author Robert Bala
 * @since 2.1.0-SNAPSHOT
 * @version %I%, %G%
 * @see EventSink
 * @see Registry
 * @see Harvester
 * @see RuntimeEventPort
 */
public final class HarvesterEventSink implements EventSink {

    private static final Logger LOG = LoggerFactory
            .getLogger(HarvesterEventSink.class);

    private final Registry<Harvester, RuntimeEventPort> registry;

    /**
     * Default class constructor expecting {@link Registry} to be injected
     * possibly by IoC container.
     *
     * @param registry
     *            reference to storage of {@link Harvester} and
     *            {@link RuntimeEventPort} associations.
     */
    @Inject
    public HarvesterEventSink(final Registry<Harvester, RuntimeEventPort> registry) {
        this.registry = registry;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <E extends HarvesterEvent> void publish(final E event) {
        lookup(event).publish(event);
        LOG.debug("Posted event [{}])", event);
    }

    private <E extends HarvesterEvent> RuntimeEventPort lookup(final E event) {
        if (event == null) {
            throw new IllegalArgumentException("Event is requried");
        }
        final Harvester harvester = event.getHarvester();
        if (harvester == null) {
            throw new IllegalArgumentException("Event Harvester is required");
        }
        final long activeGeneration = harvester.getExecutionGeneration();
        final long eventGeneration = event.getExecutionGeneration();
        if (eventGeneration < 0L ? activeGeneration != 0L : eventGeneration != activeGeneration) {
            throw new IllegalStateException("Event execution generation does not match the current Harvester generation");
        }

        final RuntimeEventPort eventPort = registry.lookup(harvester);
        if (eventPort == null) {
            throw new IllegalStateException("Cound not find event bus");
        }

        return eventPort;
    }

}
