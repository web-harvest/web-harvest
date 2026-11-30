/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.services;

import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.Header;
import org.mockito.Mockito;
import org.testng.annotations.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.testng.Assert.*;

/** Deterministic tests for shared HTTP client admission and retirement. */
public class HttpServiceLifecycleTest {

    @Test(groups = {"unit", "service"})
    public void closeRejectsNewRequestsAndWaitsForEveryAdmittedRequest() throws Exception {
        CloseableHttpClient client = Mockito.mock(CloseableHttpClient.class);
        CloseableHttpResponse response = Mockito.mock(CloseableHttpResponse.class);
        CountDownLatch requestStarted = new CountDownLatch(1);
        CountDownLatch releaseRequest = new CountDownLatch(1);
        CountDownLatch clientClosed = new CountDownLatch(1);
        when(response.getCode()).thenReturn(200);
        when(response.getEntity()).thenReturn(null);
        when(response.getHeaders()).thenReturn(new Header[0]);
        when(client.execute(any(ClassicHttpRequest.class))).thenAnswer(invocation -> {
            requestStarted.countDown();
            releaseRequest.await();
            return response;
        });
        doAnswer(invocation -> {
            clientClosed.countDown();
            return null;
        }).when(client).close();

        HttpServiceImpl service = new HttpServiceImpl(client);
        AtomicReference<Throwable> requestFailure = new AtomicReference<>();
        AtomicReference<Throwable> closeFailure = new AtomicReference<>();
        Thread requestThread = new Thread(() -> {
            try {
                service.get("https://example.test/active", null);
            } catch (Throwable failure) {
                requestFailure.set(failure);
            }
        }, "http-lifecycle-request");
        Thread closeThread = new Thread(() -> {
            try {
                service.close();
            } catch (Throwable failure) {
                closeFailure.set(failure);
            }
        }, "http-lifecycle-close");

        try {
            requestThread.start();
            assertTrue(requestStarted.await(5, TimeUnit.SECONDS),
                "The first request must enter the shared client before close begins");

            closeThread.start();
            long closeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!service.isCloseRequested() && System.nanoTime() < closeDeadline) {
                Thread.yield();
            }
            assertTrue(service.isCloseRequested(), "Close must atomically stop new request admission");
            assertEquals(clientClosed.getCount(), 1L,
                "The shared client must remain open while an admitted request is active");

            try {
                service.get("https://example.test/rejected", null);
                fail("A request arriving after close admission must be rejected");
            } catch (HttpServiceException expected) {
                assertTrue(expected.getMessage().contains("closing"));
            }

            releaseRequest.countDown();
            requestThread.join(TimeUnit.SECONDS.toMillis(5));
            closeThread.join(TimeUnit.SECONDS.toMillis(5));
            assertFalse(requestThread.isAlive(), "The admitted request must finish");
            assertFalse(closeThread.isAlive(), "Close must finish after the admitted request releases");
            assertNull(requestFailure.get(), "The admitted request should complete successfully");
            assertNull(closeFailure.get(), "The client close should succeed");
            assertEquals(clientClosed.getCount(), 0L);
        } finally {
            releaseRequest.countDown();
            requestThread.join(TimeUnit.SECONDS.toMillis(5));
            closeThread.join(TimeUnit.SECONDS.toMillis(5));
        }
    }
}
