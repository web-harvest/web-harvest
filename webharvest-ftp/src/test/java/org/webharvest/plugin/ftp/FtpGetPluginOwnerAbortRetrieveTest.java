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

package org.webharvest.plugin.ftp;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.resource.ExecutionResourceAccess;
import org.webharvest.runtime.resource.LedgerExecutionResourceCoordinator;
import org.webharvest.runtime.resource.ResourceLedger;
import org.webharvest.runtime.session.ExecutionOwner;
import org.webharvest.runtime.variables.Variable;

/**
 * Plugin-level regression for an owner-aborted FTP RETR.
 *
 * <p>The loopback server accepts the download data connection and withholds the
 * file payload. Owner termination must abort the in-flight {@code ftp-get}
 * transfer without reporting a successful download, without issuing a second
 * RETR, and while retiring the registered FTP operation resource.</p>
 */
public class FtpGetPluginOwnerAbortRetrieveTest {

    private static final String USER = "webharvest";
    private static final String PASSWORD = "secret";
    private static final String REMOTE_PATH = "/blocked-plugin.bin";

    @Test
    public void ownerAbortDuringBlockedRetrievePreservesCancellationAndDoesNotRetry()
            throws Exception {
        ServerSocket controlServer = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
        ServerSocket dataServer = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress());
        CountDownLatch dataAccepted = new CountDownLatch(1);
        CountDownLatch dataClosed = new CountDownLatch(1);
        AtomicInteger retrCount = new AtomicInteger();
        AtomicReference<Throwable> serverFailure = new AtomicReference<>();
        Thread serverThread = new Thread(() -> serveBlockedRetrieve(
                controlServer, dataServer, dataAccepted, dataClosed, retrCount, serverFailure),
                "ftp-get-plugin-owner-abort-server");
        serverThread.start();

        ExecutionOwner owner = new ExecutionOwner(
                "ftp-get-plugin-abort-runtime", "ftp-get-plugin-abort-session", 1);
        ResourceLedger ledger = new ResourceLedger(owner.getRuntimeId());
        LedgerExecutionResourceCoordinator resources =
                new LedgerExecutionResourceCoordinator(ledger, owner);
        AtomicReference<ExecutionResourceAccess.OperationResource> operationHandle =
                new AtomicReference<>();
        DynamicScopeContext context = managedContext(resources, operationHandle);

        FtpGetPlugin plugin = new FtpGetPlugin();
        plugin.initialize(configuration(controlServer.getLocalPort()));

        AtomicReference<Variable> executionResult = new AtomicReference<>();
        AtomicReference<Throwable> executionFailure = new AtomicReference<>();
        AtomicReference<Boolean> interruptRestored = new AtomicReference<>(false);
        Thread worker = new Thread(() -> {
            try {
                executionResult.set(plugin.execute(context));
            } catch (Throwable failure) {
                executionFailure.set(failure);
            } finally {
                interruptRestored.set(Thread.currentThread().isInterrupted());
            }
        }, "ftp-get-plugin-owner-abort-worker");

        boolean terminationRequested = false;
        try {
            worker.start();
            assertTrue(dataAccepted.await(5, TimeUnit.SECONDS),
                    "The loopback server must observe the FTP GET data connection before owner abort");
            assertEquals(retrCount.get(), 1, "The plugin must dispatch exactly one RETR before abort");
            assertTrue(worker.isAlive(),
                    "The plugin RETR must remain blocked until owner abort closes the transfer");

            resources.requestTermination();
            terminationRequested = true;

            ExecutionResourceAccess.OperationResource registered = operationHandle.get();
            assertNotNull(registered, "The plugin RETR must register an FTP operation resource");
            worker.join(5000);
            assertFalse(worker.isAlive(), "The owner-aborted plugin worker must exit");
            assertNull(executionResult.get(), "An aborted RETR must not report a successful download");
            assertNotNull(executionFailure.get(), "Owner abort must surface a plugin execution failure");
            assertTrue(dataClosed.await(3, TimeUnit.SECONDS),
                    "Owner abort must close the blocked RETR data channel");

            if (executionFailure.get() instanceof InterruptedException) {
                assertTrue(interruptRestored.get(),
                        "Interrupted plugin execution must restore the worker interrupt status");
            } else {
                assertTrue(executionFailure.get() instanceof RuntimeException
                                || causedByInterruption(executionFailure.get()),
                        "An aborted RETR must preserve cancellation or fail the download");
            }

            assertTrue(ledger.awaitExecutionResourcesRetired(java.time.Duration.ofSeconds(3)),
                    "The FTP operation resource must retire after the plugin worker exits");
            assertEquals(registered.getState(), ExecutionResourceAccess.ResourceState.CLOSED);
            assertTrue(registered.isRetired(), "The exact FTP registration token must be retired");
            assertEquals(ledger.size(), 0);
            assertEquals(retrCount.get(), 1, "Owner abort must not retry the RETR command");
        } finally {
            if (!terminationRequested) {
                resources.requestTermination();
            }
            if (worker.isAlive()) {
                worker.interrupt();
                worker.join(3000);
            }
            controlServer.close();
            dataServer.close();
            serverThread.join(3000);
            Thread.interrupted();
        }
        if (serverThread.isAlive()) {
            fail("The controlled FTP server must terminate after the plugin abort");
        }
        if (serverFailure.get() != null && !(serverFailure.get() instanceof java.net.SocketException)) {
            throw new AssertionError("FTP plugin abort test server failed", serverFailure.get());
        }
    }

    private static DynamicScopeContext managedContext(
            LedgerExecutionResourceCoordinator resources,
            AtomicReference<ExecutionResourceAccess.OperationResource> operationHandle) {
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        ExecutionResourceAccess delegate = resources.getAccess();
        ExecutionResourceAccess access = new ExecutionResourceAccess() {
            @Override
            public ExecutionOwner getOwner() {
                return delegate.getOwner();
            }

            @Override
            public ResourceHandle registerSessionResource(String resourceId,
                    AbortAction abortAction, CloseAction closeAction) {
                return delegate.registerSessionResource(resourceId, abortAction, closeAction);
            }

            @Override
            public OperationResource registerOperationResource(String resourceId,
                    AbortAction abortAction, CloseAction closeAction) {
                OperationResource registered = delegate.registerOperationResource(
                        resourceId, abortAction, closeAction);
                operationHandle.set(registered);
                return registered;
            }
        };
        when(context.getResourceAccess()).thenReturn(access);
        when(context.getCharset()).thenReturn(StandardCharsets.UTF_8.name());
        return context;
    }

    private static PluginConfiguration configuration(int port) {
        Map<String, String> properties = new HashMap<String, String>();
        properties.put("host", "127.0.0.1");
        properties.put("port", Integer.toString(port));
        properties.put("user", USER);
        properties.put("password", PASSWORD);
        properties.put("path", REMOTE_PATH);

        PluginConfiguration configuration = mock(PluginConfiguration.class);
        when(configuration.getProperty(anyString())).thenAnswer(invocation ->
                properties.get(invocation.getArgument(0)));
        when(configuration.getProperty(anyString(), anyString())).thenAnswer(invocation -> {
            String name = invocation.getArgument(0);
            String defaultValue = invocation.getArgument(1);
            return properties.containsKey(name) ? properties.get(name) : defaultValue;
        });
        when(configuration.getBooleanProperty(anyString(), anyBoolean())).thenReturn(false);
        when(configuration.hasChildren()).thenReturn(false);
        when(configuration.getChildren()).thenReturn(Collections.<PluginConfiguration>emptyList());
        when(configuration.getElementName()).thenReturn("ftp-get");
        return configuration;
    }

    private static void serveBlockedRetrieve(ServerSocket controlServer, ServerSocket dataServer,
            CountDownLatch dataAccepted, CountDownLatch dataClosed, AtomicInteger retrCount,
            AtomicReference<Throwable> serverFailure) {
        try (Socket control = controlServer.accept();
             BufferedReader reader = new BufferedReader(new InputStreamReader(
                     control.getInputStream(), StandardCharsets.US_ASCII));
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                     control.getOutputStream(), StandardCharsets.US_ASCII))) {
            reply(writer, "220 test FTP ready");
            String activeHost = null;
            int activePort = -1;
            boolean passive = false;
            String command;
            while ((command = reader.readLine()) != null) {
                String[] parts = command.split(" ", 2);
                String verb = parts[0];
                if ("USER".equals(verb)) {
                    reply(writer, "331 password required");
                } else if ("PASS".equals(verb)) {
                    reply(writer, "230 logged in");
                } else if ("TYPE".equals(verb)) {
                    reply(writer, "200 binary type set");
                } else if ("PORT".equals(verb)) {
                    String[] nums = parts[1].split(",");
                    activeHost = nums[0] + "." + nums[1] + "." + nums[2] + "." + nums[3];
                    activePort = Integer.parseInt(nums[4]) * 256 + Integer.parseInt(nums[5]);
                    passive = false;
                    reply(writer, "200 PORT completed");
                } else if ("EPSV".equals(verb)) {
                    passive = true;
                    reply(writer, "229 Entering Extended Passive Mode (|||"
                            + dataServer.getLocalPort() + "|)");
                } else if ("PASV".equals(verb)) {
                    passive = true;
                    int port = dataServer.getLocalPort();
                    reply(writer, "227 Entering Passive Mode (127,0,0,1,"
                            + (port / 256) + "," + (port % 256) + ")");
                } else if ("RETR".equals(verb)) {
                    retrCount.incrementAndGet();
                    reply(writer, "150 opening data connection");
                    Socket data;
                    if (passive) {
                        data = dataServer.accept();
                    } else {
                        data = new Socket(activeHost, activePort);
                    }
                    try (Socket opened = data) {
                        dataAccepted.countDown();
                        while (opened.getInputStream().read() != -1) {
                            // Keep the data channel open until owner abort closes it.
                        }
                    } finally {
                        dataClosed.countDown();
                    }
                } else if ("QUIT".equals(verb)) {
                    reply(writer, "221 goodbye");
                    return;
                } else {
                    reply(writer, "200 command accepted");
                }
            }
        } catch (Throwable failure) {
            if (!controlServer.isClosed()) {
                serverFailure.compareAndSet(null, failure);
            }
        }
    }

    private static void reply(BufferedWriter writer, String line) throws java.io.IOException {
        writer.write(line);
        writer.write("\r\n");
        writer.flush();
    }

    private static boolean causedByInterruption(Throwable failure) {
        Throwable current = failure;
        int depth = 0;
        while (current != null && depth <= 16) {
            if (current instanceof InterruptedException) {
                return true;
            }
            current = current.getCause();
            depth++;
        }
        return false;
    }
}
