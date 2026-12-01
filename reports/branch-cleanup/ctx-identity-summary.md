# runtime/context-identity-propagation — concept extract

## webharvest-core/src/main/java/org/webharvest/runtime/session/ExecutionContextCarrier.java

```java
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

package org.webharvest.runtime.session;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * Explicit per-thread execution identity carrier.
 *
 * <p>The stack supports nested runtimes/executions. Scope tokens are
 * thread-bound and LIFO; the ThreadLocal is removed as soon as the stack is
 * empty. Async work must capture a {@link ContextToken} and install it on the
 * destination thread instead of relying on implicit inheritance.</p>
 */
public final class ExecutionContextCarrier {

    private static final ThreadLocal<Deque<ExecutionIdentity>> CURRENT = new ThreadLocal<>();

    private ExecutionContextCarrier() {
    }

    public static ScopeToken install(ExecutionIdentity identity) {
        if (identity == null) {
            throw new IllegalArgumentException("Execution identity is mandatory.");
        }
        Deque<ExecutionIdentity> stack = CURRENT.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            CURRENT.set(stack);
        }
        stack.push(identity);
        return new ScopeToken(stack, identity, Thread.currentThread());
    }

    public static Optional<ExecutionIdentity> currentIdentity() {
        Deque<ExecutionIdentity> stack = CURRENT.get();
        if (stack == null || stack.isEmpty()) {
            CURRENT.remove();
            return Optional.empty();
        }
        return Optional.of(stack.peek());
    }

    public static ContextToken capture() {
        ExecutionIdentity identity = currentIdentity().orElseThrow(
            () -> new IllegalStateException("No execution identity is installed on this thread."));
        return new ContextToken(identity);
    }

    public static final class ContextToken {
        private final ExecutionIdentity identity;

        private ContextToken(ExecutionIdentity identity) {
            this.identity = identity;
        }

        public ExecutionIdentity getIdentity() {
            return identity;
        }

        public ScopeToken install() {
            return ExecutionContextCarrier.install(identity);
        }
    }

    public static final class ScopeToken implements AutoCloseable {
        private final Deque<ExecutionIdentity> stack;
        private final ExecutionIdentity identity;
        private final Thread ownerThread;
        private boolean closed;

        private ScopeToken(Deque<ExecutionIdentity> stack,
                           ExecutionIdentity identity,
                           Thread ownerThread) {
            this.stack = stack;
            this.identity = identity;
            this.ownerThread = ownerThread;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            if (Thread.currentThread() != ownerThread) {
                throw new IllegalStateException("Execution context scope must close on its owner thread.");
            }
            Deque<ExecutionIdentity> current = CURRENT.get();
            if (current != stack || current.isEmpty() || !identity.equals(current.peek())) {
                throw new IllegalStateException("Execution context scopes must close in LIFO order.");
            }
            current.pop();
            if (current.isEmpty()) {
                CURRENT.remove();
            }
            closed = true;
        }
    }
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/session/ExecutionIdentity.java

```java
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

package org.webharvest.runtime.session;

/**
 * Immutable identity of one accepted execution generation inside a runtime.
 *
 * <p>Generation zero is reserved for legacy sessions that do not have an
 * explicit runtime composition root. Runtime-managed executions must use a
 * positive generation.</p>
 */
public final class ExecutionIdentity {

    private final String runtimeId;
    private final String sessionId;
    private final long executionGeneration;

    public ExecutionIdentity(String runtimeId, String sessionId, long executionGeneration) {
        if (runtimeId == null || runtimeId.trim().isEmpty()) {
            throw new IllegalArgumentException("Runtime ID is mandatory.");
        }
        if (sessionId == null || sessionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Session ID is mandatory.");
        }
        if (executionGeneration < 0) {
            throw new IllegalArgumentException("Execution generation cannot be negative.");
        }
        this.runtimeId = runtimeId;
        this.sessionId = sessionId;
        this.executionGeneration = executionGeneration;
    }

    /**
     * Compatibility identity for third-party ScraperSession implementations.
     * Runtime-managed sessions must override this with an explicit identity.
     */
    public static ExecutionIdentity legacy(String sessionId) {
        return new ExecutionIdentity("legacy", sessionId, 0);
    }

    public String getRuntimeId() {
        return runtimeId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public long getExecutionGeneration() {
        return executionGeneration;
    }

    public boolean isLegacy() {
        return executionGeneration == 0;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ExecutionIdentity)) {
            return false;
        }
        ExecutionIdentity that = (ExecutionIdentity) other;
        return executionGeneration == that.executionGeneration
            && runtimeId.equals(that.runtimeId)
            && sessionId.equals(that.sessionId);
    }

    @Override
    public int hashCode() {
        int result = runtimeId.hashCode();
        result = 31 * result + sessionId.hashCode();
        result = 31 * result + Long.hashCode(executionGeneration);
        return result;
    }

    @Override
    public String toString() {
        return "ExecutionIdentity{runtimeId='" + runtimeId + "', sessionId='" + sessionId
            + "', executionGeneration=" + executionGeneration + '}';
    }
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/session/ExecutionState.java

```java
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

package org.webharvest.runtime.session;

/**
 * Observed execution state, independent of the session's business outcome.
 *
 * <p>{@link #UNRESPONSIVE} means interruption was requested but worker exit
 * has not been observed. It is not a claim that an in-process Java thread was
 * forcibly killed. A late worker exit may still transition the state to
 * {@link #EXITED}.</p>
 */
public enum ExecutionState {
    NOT_SUBMITTED,
    QUEUED,
    RUNNING,
    INTERRUPT_REQUESTED,
    UNRESPONSIVE,
    EXITED
}
```

## webharvest-core/src/main/java/org/webharvest/runtime/session/ExecutionTrackedSession.java

```java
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

package org.webharvest.runtime.session;

/**
 * Optional execution-tracking view implemented by sessions managed by the
 * built-in WebHarvest service.
 *
 * <p>Business completion ({@link ScraperSession#awaitCompletion()}) and worker
 * quiescence are separate facts. This interface exposes the latter without
 * changing the contract required of third-party {@link ScraperSession}
 * implementations.</p>
 */
public interface ExecutionTrackedSession extends ScraperSession {

    /** Returns the latest observed worker execution state. */
    ExecutionState getExecutionState();

    /** Returns the termination disposition, independently of business outcome. */
    TerminationDisposition getTerminationDisposition();

    /** Blocks until the worker is known to have exited. */
    void awaitExecutionCompletion() throws InterruptedException;

    /**
     * Blocks until an unresponsive execution state is observed or the timeout expires.
     *
     * @param timeoutMillis maximum time to wait, in milliseconds
     * @return true only if UNRESPONSIVE was observed
     * @throws IllegalArgumentException if timeoutMillis is negative
     */
    boolean awaitExecutionUnresponsive(long timeoutMillis) throws InterruptedException;

    /**
     * Blocks until worker exit is observed or the timeout expires.
     *
     * @return true only when worker exit has been observed
     */
    boolean awaitExecutionCompletion(long timeoutMillis) throws InterruptedException;
}
```

## main ExecutionOwner

```java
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

package org.webharvest.runtime.session;

import java.util.Objects;

/**
 * Immutable identity for one execution owner within a WebHarvest runtime.
 *
 * <p>The generation distinguishes successive execution ownership even when
 * external systems reuse a session identifier. It is not a mutable lifecycle
 * or health record.</p>
 */
public final class ExecutionOwner {

    private final String runtimeId;
    private final String sessionId;
    private final long executionGeneration;

    public ExecutionOwner(String runtimeId, String sessionId, long executionGeneration) {
        if (runtimeId == null || runtimeId.trim().isEmpty()) {
            throw new IllegalArgumentException("Runtime ID cannot be null or empty");
        }
        if (sessionId == null || sessionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Session ID cannot be null or empty");
        }
        if (executionGeneration < 1) {
            throw new IllegalArgumentException("Execution generation must be positive");
        }
        this.runtimeId = runtimeId;
        this.sessionId = sessionId;
        this.executionGeneration = executionGeneration;
    }

    public String getRuntimeId() {
        return runtimeId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public long getExecutionGeneration() {
        return executionGeneration;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ExecutionOwner)) {
            return false;
        }
        ExecutionOwner that = (ExecutionOwner) other;
        return executionGeneration == that.executionGeneration
            && runtimeId.equals(that.runtimeId)
            && sessionId.equals(that.sessionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(runtimeId, sessionId, executionGeneration);
    }

    @Override
    public String toString() {
        return "ExecutionOwner{runtimeId='" + runtimeId + "', sessionId='"
            + sessionId + "', executionGeneration=" + executionGeneration + '}';
    }
}
```

## main ScraperContext (head)
```java
/*  Copyright (c) 2006-2025 the original author or authors.
    All rights reserved.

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

    You can contact Vladimir Nikic by sending e-mail to
    nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
    subject line.
*/
package org.webharvest.runtime;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

import javax.annotation.PostConstruct;

import org.apache.commons.collections.IteratorUtils;
import org.apache.commons.collections.Transformer;
import org.apache.commons.lang3.ObjectUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.definition.Config;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionTrackedSession;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ScriptingVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.runtime.variables.VariableName;
import org.webharvest.utils.Assert;
import org.webharvest.utils.CommonUtil;
import org.webharvest.utils.KeyValuePair;
import org.webharvest.utils.Stack;
import org.webharvest.utils.SystemUtilities;

import com.google.common.eventbus.EventBus;
import com.google.inject.Inject;

/**
 * Context of scraper execution. All the variables created during
 * scraper execution are stored in this context.
 */
public class ScraperContext implements DynamicScopeContext {

    private static final Logger LOGGER = LoggerFactory.getLogger(ScraperContext.class);
...
```
