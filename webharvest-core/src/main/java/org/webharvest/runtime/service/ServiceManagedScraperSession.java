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
package org.webharvest.runtime.service;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.webharvest.definition.Config;
import org.webharvest.runtime.composition.RuntimeEventPort;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.session.ResourceDrainTrackedSession;
import org.webharvest.runtime.session.ScraperSessionImpl;

/**
 * Session implementation used only by the built-in service, which owns an
 * explicit resource-drain continuation after worker invocation exit.
 */
final class ServiceManagedScraperSession extends ScraperSessionImpl
        implements ResourceDrainTrackedSession {

    private final CountDownLatch resourceDrainCompletion = new CountDownLatch(1);

    /**
     * Creates a service-managed session that defers creation-event publication.
     *
     * @param sessionId unique session identifier
     * @param clientId optional client identifier
     * @param config configuration to execute
     * @param eventPort shared runtime event port
     * @param executionOwner immutable runtime/session/generation identity
     */
    ServiceManagedScraperSession(String sessionId, String clientId, Config config,
                                 RuntimeEventPort eventPort, ExecutionOwner executionOwner) {
        super(sessionId, clientId, config, eventPort, executionOwner, false);
    }

    @Override
    public boolean isResourceDrainComplete() {
        return resourceDrainCompletion.getCount() == 0;
    }

    @Override
    public void awaitResourceDrainCompletion() throws InterruptedException {
        resourceDrainCompletion.await();
    }

    @Override
    public boolean awaitResourceDrainCompletion(long timeoutMillis) throws InterruptedException {
        if (timeoutMillis < 0) {
            throw new IllegalArgumentException("Timeout cannot be negative: " + timeoutMillis);
        }
        return resourceDrainCompletion.await(timeoutMillis, TimeUnit.MILLISECONDS);
    }

    /** Called by the owning service after diagnostics have been published. */
    void markResourceDrainCompleted() {
        resourceDrainCompletion.countDown();
    }
}
