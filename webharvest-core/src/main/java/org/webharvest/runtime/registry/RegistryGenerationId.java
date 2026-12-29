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

package org.webharvest.runtime.registry;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Stable identity of one immutable registry generation within one runtime.
 *
 * <p>The opaque value identifies one generation lifetime and must be unique
 * among generations that may coexist in the same runtime. It may contain a
 * snapshot digest, but a digest alone is insufficient if the same snapshot can
 * be published with a distinct live provider/loader lifecycle. It is deliberately
 * distinct from an execution generation, which identifies one session/task owner.</p>
 */
public final class RegistryGenerationId {

    private static final ConcurrentHashMap<String, AtomicLong> NEXT_LIFETIME_SEQUENCE =
            new ConcurrentHashMap<String, AtomicLong>();

    private final String runtimeId;
    private final String value;

    /**
     * Creates a generation identity scoped to one runtime.
     *
     * @param runtimeId owning runtime identity
     * @param value opaque lifetime or content identity token
     * @throws IllegalArgumentException when either argument is null or blank
     */
    public RegistryGenerationId(String runtimeId, String value) {
        if (runtimeId == null || runtimeId.trim().isEmpty()) {
            throw new IllegalArgumentException("Runtime ID cannot be null or empty");
        }
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Registry generation value cannot be null or empty");
        }
        this.runtimeId = runtimeId;
        this.value = value;
    }

    /**
     * @return owning runtime identity
     */
    public String getRuntimeId() {
        return runtimeId;
    }

    /**
     * @return opaque generation lifetime or content identity token
     */
    public String getValue() {
        return value;
    }

    /**
     * Allocates the next opaque lifetime value for one runtime-scoped registry generation.
     *
     * <p>Distinct from dispatch mapping or descriptor content digests; monotonic within
     * {@code runtimeId} for the life of the JVM.</p>
     *
     * @param runtimeId owning runtime identity
     * @return non-empty lifetime token
     * @throws IllegalArgumentException when {@code runtimeId} is null or blank
     */
    public static String allocateNextLifetimeValue(String runtimeId) {
        if (runtimeId == null || runtimeId.trim().isEmpty()) {
            throw new IllegalArgumentException("Runtime ID cannot be null or empty");
        }
        String normalized = runtimeId.trim();
        AtomicLong sequence = NEXT_LIFETIME_SEQUENCE.computeIfAbsent(
                normalized, ignored -> new AtomicLong(0L));
        return "lifetime:" + sequence.incrementAndGet();
    }

    /**
     * @param other object to compare
     * @return whether runtime id and value match
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RegistryGenerationId)) {
            return false;
        }
        RegistryGenerationId that = (RegistryGenerationId) other;
        return runtimeId.equals(that.runtimeId) && value.equals(that.value);
    }

    /**
     * @return hash combining runtime id and value
     */
    @Override
    public int hashCode() {
        return Objects.hash(runtimeId, value);
    }

    /**
     * @return debug representation of this identity
     */
    @Override
    public String toString() {
        return "RegistryGenerationId{runtimeId='" + runtimeId + "', value='" + value + "'}";
    }
}
