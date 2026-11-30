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
import org.webharvest.runtime.resource.RuntimeResourceManager;

import java.io.IOException;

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
    public void runtimeCloseTimesOutWithoutClosingClientDuringActiveRequest() throws Exception {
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
        RuntimeResourceManager resources = new RuntimeResourceManager();
        resources.register("http-client", service);
        AtomicReference<Throwable> requestFailure = new AtomicReference<>();
        Thread requestThread = new Thread(() -> {
            try {
                service.get("https://example.test/active", null);
            } catch (Throwable failure) {
                requestFailure.set(failure);
            }
        }, "http-lifecycle-request");

        try {
            requestThread.start();
            assertTrue(requestStarted.await(5, TimeUnit.SECONDS),
                "The first request must enter the shared client before runtime close begins");

            RuntimeResourceManager.CloseResult timedOut = resources.close(java.time.Duration.ZERO);
            assertFalse(timedOut.isComplete(),
                "Runtime retirement must report incomplete while the HTTP request is active");

            long closeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!service.isCloseRequested() && System.nanoTime() < closeDeadline) {
                Thread.yield();
            }
            assertTrue(service.isCloseRequested(), "Runtime close must atomically stop new request admission");
            assertEquals(clientClosed.getCount(), 1L,
                "The shared client must remain open while an admitted request is active");

            try {
                service.get("https://example.test/rejected", null);
                fail("A request arriving after runtime close admission must be rejected");
            } catch (HttpServiceException expected) {
                assertTrue(expected.getMessage().contains("closing"));
            }

            releaseRequest.countDown();
            requestThread.join(TimeUnit.SECONDS.toMillis(5));
            assertFalse(requestThread.isAlive(), "The admitted request must finish");
            assertNull(requestFailure.get(), "The admitted request should complete successfully");

            RuntimeResourceManager.CloseResult completed = resources.close(java.time.Duration.ofSeconds(5));
            assertTrue(completed.isComplete(), "Runtime retirement should finish after the request releases");
            assertNull(completed.getFailure(), "HTTP client retirement should succeed");
            assertEquals(clientClosed.getCount(), 0L);
        } finally {
            releaseRequest.countDown();
            requestThread.join(TimeUnit.SECONDS.toMillis(5));
        }
    }

    @Test(groups = {"unit", "service"})
    public void httpClientCloseFailureIsSurfacedAndAdmissionRemainsClosed() throws Exception {
        CloseableHttpClient client = Mockito.mock(CloseableHttpClient.class);
        IOException failure = new IOException("controlled HTTP client close failure");
        doAnswer(invocation -> {
            throw failure;
        }).when(client).close();
        HttpServiceImpl service = new HttpServiceImpl(client);

        try {
            service.close();
            fail("HTTP client close failure must be surfaced");
        } catch (IOException expected) {
            assertSame(expected, failure);
        }

        try {
            service.get("https://example.test/rejected", null);
            fail("A failed close must not reopen request admission");
        } catch (HttpServiceException expected) {
            assertTrue(expected.getMessage().contains("closing"));
        }

        try {
            service.close();
            fail("The original close failure must remain observable");
        } catch (IOException expected) {
            assertSame(expected, failure);
        }
        Mockito.verify(client, Mockito.times(1)).close();
    }
}
