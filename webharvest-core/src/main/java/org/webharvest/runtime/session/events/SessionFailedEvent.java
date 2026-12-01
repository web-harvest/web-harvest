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

package org.webharvest.runtime.session.events;

import org.webharvest.runtime.session.ScraperSession;

/**
 * Event published when session fails due to an error.
 * 
 * <p>This event includes the error that caused the failure.</p>
 * 
 * @author Robert Bala
 * @since 2.2.0
 */
public final class SessionFailedEvent extends SessionEvent {
    
    private final Throwable error;
    
    public SessionFailedEvent(ScraperSession session, Throwable error) {
        super(session);
        this.error = error;
    }
    
    /**
     * Returns the original error that caused the session to fail.
     *
     * <p>The Throwable may contain sensitive data in its message, cause chain,
     * suppressed exceptions or stack trace. Consumers must not log its message
     * or the raw Throwable by default; use an approved, access-controlled
     * diagnostic path for deep failure details.</p>
     *
     * @return the original error (may be null if generic failure)
     */
    public Throwable getError() {
        return error;
    }
    
    @Override
    public String toString() {
        return "SessionFailedEvent{" +
                "sessionId='" + getSessionId() + '\'' +
                ", clientId='" + getClientId() + '\'' +
                ", errorType=" + (error != null ? error.getClass().getName() : "unknown") +
                '}';
    }
}






