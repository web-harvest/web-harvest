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
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.services;

import java.util.Objects;

/**
 * Exception thrown when HTTP service operations fail.
 * 
 * @author Robert Bala
 * @since 2.1.0-SNAPSHOT
 */
public class HttpServiceException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Describes what is known about the remote effect of an HTTP request. */
    public enum EffectDisposition {
        /** Request dispatch did not begin. */
        NOT_STARTED,
        /** The server accepted the request for asynchronous processing. */
        IN_PROGRESS,
        /** The server returned a successful response status. */
        CONFIRMED,
        /** The server returned a client or server error status; partial effects may remain. */
        FAILED,
        /** Request dispatch began but no conclusive response was observed. */
        UNKNOWN
    }

    private final EffectDisposition effectDisposition;
    private final Integer responseStatusCode;
    
    /**
     * Creates a new HttpServiceException with the specified message.
     * 
     * @param message the detail message
     */
    public HttpServiceException(String message) {
        super(message);
        this.effectDisposition = EffectDisposition.NOT_STARTED;
        this.responseStatusCode = null;
    }
    
    /**
     * Creates a new HttpServiceException with the specified message and cause.
     * 
     * @param message the detail message
     * @param cause the cause of the exception
     */
    public HttpServiceException(String message, Throwable cause) {
        super(message, cause);
        this.effectDisposition = EffectDisposition.NOT_STARTED;
        this.responseStatusCode = null;
    }

    /**
     * Creates an HTTP failure with the known remote-effect disposition.
     *
     * @param message the detail message
     * @param effectDisposition known or uncertain remote-effect disposition
     * @param responseStatusCode received HTTP status, or {@code null} when no response arrived
     * @param cause the transport or response-processing failure
     * @throws NullPointerException if {@code effectDisposition} is {@code null}
     */
    public HttpServiceException(String message, EffectDisposition effectDisposition,
            Integer responseStatusCode, Throwable cause) {
        super(message, cause);
        this.effectDisposition = Objects.requireNonNull(effectDisposition, "effectDisposition");
        this.responseStatusCode = responseStatusCode;
    }

    /**
     * Returns what is known about the remote effect of the request.
     *
     * @return the request effect disposition
     */
    public EffectDisposition getEffectDisposition() {
        // Older serialized instances predate this field and deserialize it as null.
        return effectDisposition == null ? EffectDisposition.NOT_STARTED : effectDisposition;
    }

    /**
     * Returns the HTTP status received before response processing failed.
     *
     * @return response status code, or {@code null} when no response was received
     */
    public Integer getResponseStatusCode() {
        return responseStatusCode;
    }
}


