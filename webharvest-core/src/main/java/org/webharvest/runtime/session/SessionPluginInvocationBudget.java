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

package org.webharvest.runtime.session;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.service.SessionOptions;

/**
 * Per-session runtime budget for started plugin invocations.
 *
 * <p>This is distinct from {@link org.webharvest.semantic.internal.SemanticXmlAnalyzer.Limits#maxElements},
 * which bounds parse-time XML element count during semantic analysis. {@link SessionOptions#getMaxElements()}
 * configures this runtime counter instead.</p>
 *
 * <p>A limit of {@code 0} means unlimited. When a positive limit {@code N} is configured,
 * invocations {@code 1..N} may start; invocation {@code N+1} is rejected before execution side
 * effects. Reaching the limit ends the session successfully when the engine stops scheduling
 * further plugins; it does not fail the session.</p>
 */
public final class SessionPluginInvocationBudget {

    /** Admission decision for one plugin invocation attempt. */
    public enum Admission {
        /** Invocation may proceed and counts toward the budget when unlimited or under the cap. */
        PROCEED,
        /** Invocation was rejected because the session budget is exhausted. */
        REJECTED_LIMIT
    }

    private final long limit;
    private final SessionMetrics metrics;
    private final AtomicLong acceptedInvocations = new AtomicLong(0);
    private final AtomicBoolean limitBarrier = new AtomicBoolean(false);
    private final AtomicBoolean limitReachedFlag = new AtomicBoolean(false);

    SessionPluginInvocationBudget(long limit, SessionMetrics metrics) {
        if (limit < 0) {
            throw new IllegalArgumentException("maxElements cannot be negative: " + limit);
        }
        this.limit = limit;
        this.metrics = metrics;
    }

    /**
     * Creates a budget from session options and metrics.
     *
     * @param options session options (never null)
     * @param metrics session metrics accumulator (never null)
     * @return new budget bound to the metrics instance
     */
    public static SessionPluginInvocationBudget fromSessionOptions(SessionOptions options, SessionMetrics metrics) {
        return new SessionPluginInvocationBudget(options.getMaxElements(), metrics);
    }

    /**
     * Returns the configured positive limit, or {@code 0} when unlimited.
     *
     * @return configured limit, or zero when unlimited
     */
    public long getLimit() {
        return limit;
    }

    /**
     * Returns whether the session exhausted its positive invocation limit.
     *
     * @return {@code true} when a positive limit was reached
     */
    public boolean isInvocationLimitReached() {
        return limit > 0 && limitReachedFlag.get();
    }

    /**
     * Returns accepted invocation count for this session (includes unlimited sessions).
     *
     * @return number of admitted invocations
     */
    public long getAcceptedInvocationCount() {
        return acceptedInvocations.get();
    }

    /**
     * Attempts to admit one plugin invocation against this session budget.
     *
     * @return admission decision for this attempt
     */
    public Admission tryAdmit() {
        if (limit == 0) {
            recordAccepted();
            return Admission.PROCEED;
        }
        if (limitBarrier.get()) {
            markLimitReached();
            return Admission.REJECTED_LIMIT;
        }
        while (true) {
            final long current = acceptedInvocations.get();
            if (current >= limit) {
                limitBarrier.set(true);
                markLimitReached();
                return Admission.REJECTED_LIMIT;
            }
            if (acceptedInvocations.compareAndSet(current, current + 1)) {
                recordAccepted();
                if (current + 1 >= limit) {
                    limitBarrier.set(true);
                    markLimitReached();
                }
                return Admission.PROCEED;
            }
        }
    }

    private void recordAccepted() {
        if (metrics != null) {
            metrics.incrementProcessedElements();
        }
    }

    private void markLimitReached() {
        limitReachedFlag.set(true);
        if (metrics != null) {
            metrics.markPluginInvocationLimitReached();
        }
    }

    /**
     * Resolves the budget bound on {@code context}, when present.
     *
     * @param context active execution context
     * @return bound budget, or {@code null} when unavailable
     */
    public static SessionPluginInvocationBudget get(DynamicScopeContext context) {
        return context != null ? context.getPluginInvocationBudget() : null;
    }

    /**
     * Returns whether {@code context} allows another plugin invocation to start.
     *
     * <p>When a child plugin was already admitted before construction, call
     * pre-admission charged before construction from {@code execute()} instead of this method.</p>
     *
     * @param context active execution context
     * @return {@code false} when the budget rejects the next invocation
     */
    public static boolean admitForExecution(DynamicScopeContext context) {
        if (PluginInvocationPreAdmission.consume()) {
            return true;
        }
        final SessionPluginInvocationBudget budget = get(context);
        if (budget == null) {
            return true;
        }
        return budget.tryAdmit() != Admission.REJECTED_LIMIT;
    }

    /**
     * Admits one invocation before plugin construction on child or direct-root paths.
     *
     * @param context active execution context
     * @return {@code false} when the budget rejects the next invocation
     */
    public static boolean admitBeforeConstruction(DynamicScopeContext context) {
        final SessionPluginInvocationBudget budget = get(context);
        if (budget == null) {
            return true;
        }
        if (budget.tryAdmit() == Admission.REJECTED_LIMIT) {
            return false;
        }
        PluginInvocationPreAdmission.mark();
        return true;
    }

    /**
     * Clears thread-local pre-admission markers after a session worker finishes.
     */
    public static void clearThreadLocalAdmissionState() {
        PluginInvocationPreAdmission.clear();
    }
}