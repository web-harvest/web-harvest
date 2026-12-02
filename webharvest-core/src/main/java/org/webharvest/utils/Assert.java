/*
 Copyright (c) 2006-2025 the original author or authors.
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

package org.webharvest.utils;

import java.text.MessageFormat;

/**
 * Provides assertion helpers that throw exceptions when supplied conditions are not met.
 */
@SuppressWarnings({"UnusedDeclaration"})
public class Assert {

    /**
     * Asserts that the supplied reference is {@code null}.
     *
     * @param obj reference expected to be null
     * @throws IllegalArgumentException if {@code obj} is not null
     */
    public static void isNull(Object obj) {
        isNull(obj, "Expected null reference, but was {0}", obj);
    }

    /**
     * Asserts that the supplied reference is {@code null}, using a formatted failure message.
     *
     * @param obj reference expected to be null
     * @param messagePattern {@link MessageFormat} pattern used when the assertion fails
     * @param args arguments substituted into {@code messagePattern}
     * @throws IllegalArgumentException if {@code obj} is not null
     */
    public static void isNull(Object obj, String messagePattern, Object... args) {
        isTrue(obj == null, messagePattern, args);
    }

    /**
     * Asserts that the supplied reference is not {@code null}.
     *
     * @param obj reference required to be non-null
     * @throws IllegalArgumentException if {@code obj} is null
     */
    public static void notNull(Object obj) {
        notNull(obj, "Should not be null");
    }

    /**
     * Asserts that the supplied reference is not {@code null}, using a formatted failure message.
     *
     * @param obj reference required to be non-null
     * @param messagePattern {@link MessageFormat} pattern used when the assertion fails
     * @param args arguments substituted into {@code messagePattern}
     * @throws IllegalArgumentException if {@code obj} is null
     */
    public static void notNull(Object obj, String messagePattern, Object... args) {
        isTrue(obj != null, messagePattern, args);
    }

    /**
     * Asserts that a condition is true.
     *
     * @param bool condition to evaluate
     * @param messagePattern {@link MessageFormat} pattern used when the assertion fails
     * @param args arguments substituted into {@code messagePattern}
     * @throws IllegalArgumentException if {@code bool} is false
     */
    public static void isTrue(boolean bool, String messagePattern, Object... args) {
        if (!bool) {
            throw new IllegalArgumentException(MessageFormat.format(messagePattern, args));
        }
    }

    /**
     * Asserts that a condition is false.
     *
     * @param bool condition to evaluate
     * @param messagePattern {@link MessageFormat} pattern used when the assertion fails
     * @param args arguments substituted into {@code messagePattern}
     * @throws IllegalArgumentException if {@code bool} is true
     */
    public static void isFalse(boolean bool, String messagePattern, Object... args) {
        if (bool) {
            throw new IllegalArgumentException(MessageFormat.format(messagePattern, args));
        }
    }

    /**
     * Creates and throws an exception for a code path that must be unreachable.
     *
     * @param th cause associated with the unexpected code path
     * @return never returns; the method always throws
     * @throws IllegalStateException always
     */
    public static IllegalStateException shouldNeverHappen(Throwable th) {
        throw new IllegalStateException("This should NEVER happen", th);
    }
}
