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

package org.webharvest.events;

import org.webharvest.Harvester;

/**
 * Event informing that the execution of {@link Harvester} has been stopped. It
 * implements {@link HarvesterEvent} to be able to be fired from outside of
 * scraping scope.
 *
 * @author mczapiewski
 * @since 2.1-SNAPSHOT
 * @version %I%, %G%
 */
public final class ScraperExecutionStoppedEvent implements HarvesterEvent {

    private final Harvester harvester;
    private final long executionGeneration;

    /**
     * Constructs {@link ScraperExecutionStoppedEvent} accepting reference to
     * {@link Harvester} which execution has been stopped.
     *
     * @param harvester
     *            {@link Harvester} which execution has been stopped
     */
    public ScraperExecutionStoppedEvent(final Harvester harvester) {
        this(harvester, harvester != null ? harvester.getExecutionGeneration() : -1L);
    }

    /**
     * Constructs a stop event with the generation captured when the stop was requested.
     *
     * @param harvester execution owner
     * @param executionGeneration generation captured by the command initiator
     */
    public ScraperExecutionStoppedEvent(final Harvester harvester, final long executionGeneration) {
        if (harvester == null) {
            throw new IllegalArgumentException("Harvester is mandatory.");
        }
        this.harvester = harvester;
        this.executionGeneration = executionGeneration;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Harvester getHarvester() {
        return harvester;
    }

    @Override
    public long getExecutionGeneration() {
        return executionGeneration;
    }

}
