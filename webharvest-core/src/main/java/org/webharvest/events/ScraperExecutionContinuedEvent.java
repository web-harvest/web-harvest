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
 * Notification that a scraper execution has been continued.
 *
 * <p>The event identifies the execution generation associated with the continue
 * command so listeners can ignore notifications from an earlier execution.</p>
 */
public final class ScraperExecutionContinuedEvent implements HarvesterEvent {

    private final Harvester harvester;
    private final long executionGeneration;

    /**
     * Creates a continue notification using the Harvester's current generation.
     *
     * @param harvester execution owner; may be null when no owner is available
     */
    public ScraperExecutionContinuedEvent(final Harvester harvester) {
        this(harvester, harvester != null ? harvester.getExecutionGeneration() : -1L);
    }

    /**
     * Creates an event with the generation captured when the command was issued.
     *
     * @param harvester execution owner
     * @param executionGeneration generation captured by the command initiator
     */
    public ScraperExecutionContinuedEvent(final Harvester harvester, final long executionGeneration) {
        this.harvester = harvester;
        this.executionGeneration = executionGeneration;
    }

    /**
     * Returns the Harvester associated with this notification.
     *
     * @return execution owner, or null when none was supplied
     */
    @Override
    public Harvester getHarvester() {
        return harvester;
    }

    /**
     * Returns the execution generation captured for this notification.
     *
     * @return execution generation, or -1 when no owner was available
     */
    @Override
    public long getExecutionGeneration() {
        return executionGeneration;
    }

}
