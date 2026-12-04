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

package org.webharvest.plugin;

/**
 * Describes the best-known outcome of an operation that may have an external
 * side effect.
 *
 * <p>This contract is technology-neutral and is shared by plugin adapters.
 * A disposition records only what the adapter has observed; it is not a
 * transaction, rollback, durability, or idempotency guarantee.</p>
 *
 * <p>In particular, {@link #FAILED} does not prove that no partial external
 * effect occurred, and {@link #UNKNOWN} must not be treated as permission to
 * retry automatically. A successful disposition confirms only the success
 * level actually observed by the adapter (for example, a protocol completion
 * response), not downstream business processing or durable storage.</p>
 *
 * @author Web-Harvest Team
 * @since 2.3.0
 */
public enum ExternalEffectDisposition {

    /**
     * The external operation was not dispatched.
     *
     * <p>This value describes the observed adapter boundary; it does not make
     * claims about effects performed outside that boundary.</p>
     */
    NOT_STARTED,

    /**
     * The external operation was dispatched or accepted for processing, but
     * completion has not been established.
     */
    IN_PROGRESS,

    /**
     * The adapter observed the operation's defined success response.
     *
     * <p>This confirms only the adapter's documented protocol-level success,
     * not remote durability or completion of downstream processing.</p>
     */
    CONFIRMED,

    /**
     * The adapter observed an operation failure response.
     *
     * <p>Partial external effects may still exist; this value does not imply
     * rollback or retry safety.</p>
     */
    FAILED,

    /**
     * The operation may have been externally committed, but the adapter
     * observed no conclusive outcome.
     *
     * <p>This value is not a safe automatic-retry signal.</p>
     */
    UNKNOWN
}
