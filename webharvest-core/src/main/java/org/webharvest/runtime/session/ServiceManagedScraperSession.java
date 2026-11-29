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

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.google.common.eventbus.EventBus;
import org.webharvest.definition.Config;

/**
 * Session implementation used by the built-in service, which owns an explicit
 * resource-drain continuation after worker invocation exit.
 *
 * <p>Directly constructed {@link ScraperSessionImpl} instances do not implement
 * {@link ResourceDrainTrackedSession}; only this service-managed subtype can
 * truthfully signal completion of the service-owned drain phase.</p>
 */
public final class ServiceManagedScraperSession extends ScraperSessionImpl
        implements ResourceDrainTrackedSession {

    private final CountDownLatch resourceDrainCompletion = new CountDownLatch(1);

    public ServiceManagedScraperSession(String sessionId, String clientId, Config config,
                                        EventBus eventBus, ExecutionOwner executionOwner) {
        super(sessionId, clientId, config, eventBus, executionOwner, false);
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
    public void markResourceDrainCompleted() {
        resourceDrainCompletion.countDown();
    }
}
