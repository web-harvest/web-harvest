/*
 Copyright (c) 2006-2026 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above copyright notice,
   this list of conditions and the following disclaimer.
 * Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES ARE DISCLAIMED.
 */
package org.webharvest.runtime.session;

/**
 * Optional capability for sessions that expose completion of the separate
 * owner-resource drain phase.
 *
 * <p>Worker invocation exit and resource-drain completion are distinct facts.
 * Implementations that do not provide this capability can continue to expose
 * {@link ExecutionTrackedSession} without claiming that its worker-exit wait
 * also waits for resource cleanup.</p>
 */
public interface ResourceDrainTrackedSession extends ExecutionTrackedSession {

    /**
     * Returns whether the owner-resource drain attempt has finished publishing diagnostics.
     *
     * @return true after the drain attempt and its diagnostics are complete
     */
    boolean isResourceDrainComplete();

    /**
     * Blocks until the owner-resource drain attempt has finished.
     *
     * @throws InterruptedException if this waiting thread is interrupted; the drain attempt
     *         remains owned by the session and is not cancelled by interrupting the waiter
     */
    void awaitResourceDrainCompletion() throws InterruptedException;

    /**
     * Blocks until the owner-resource drain attempt has finished or the timeout expires.
     *
     * @param timeoutMillis maximum time to wait, in milliseconds
     * @return true only when the drain attempt has finished
     * @throws IllegalArgumentException if timeoutMillis is negative
     * @throws InterruptedException if this waiting thread is interrupted; the drain attempt
     *         remains owned by the session and is not cancelled by interrupting the waiter
     */
    boolean awaitResourceDrainCompletion(long timeoutMillis) throws InterruptedException;
}
