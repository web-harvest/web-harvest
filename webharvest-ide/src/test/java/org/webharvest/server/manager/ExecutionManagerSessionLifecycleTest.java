package org.webharvest.server.manager;

import java.util.concurrent.atomic.AtomicBoolean;

import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.session.ScraperSessionImpl;
import org.webharvest.runtime.session.SessionMetrics;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.session.events.SessionCompletedEvent;
import org.webharvest.runtime.tracking.ResourceType;
import org.webharvest.runtime.tracking.TokenTrackerImpl;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class ExecutionManagerSessionLifecycleTest {

    @Test
    public void sessionTerminalEventsArePublishedOnTheContextEventPort() {
        ScraperContext context = new ScraperContext();
        ScraperSessionImpl session = ExecutionManager.createSessionForContext(
                "event-bus-session", "test-client", mock(Config.class), context);
        AtomicBoolean completionReceived = new AtomicBoolean(false);
        assertNotNull(context.getEventPort());
        context.getEventPort().subscribe(SessionCompletedEvent.class, event -> completionReceived.set(true));

        session.markRunning(context);
        session.markCompleted();

        assertEquals(session.getStatus(), SessionStatus.COMPLETED);
        assertTrue(completionReceived.get(),
                "Session terminal events must reach subscribers registered on the context event port");
    }

    @Test
    public void emptyTrackerDoesNotInventHttpMetrics() {
        SessionMetrics metrics = new SessionMetrics();
        TokenTrackerImpl tracker = new TokenTrackerImpl("empty-tracker-session", "test-client");

        ExecutionManager.copyExplicitHttpMetrics(tracker, metrics);

        assertEquals(metrics.getHttpRequestCount(), 0L);
        assertEquals(metrics.getHttpBytesDownloaded(), 0L);
        assertEquals(metrics.getHttpBytesUploaded(), 0L);
        assertTrue(metrics.getPluginBreakdown().isEmpty());
    }

    @Test
    public void explicitlyRecordedZeroByteRequestRemainsARequest() {
        SessionMetrics metrics = new SessionMetrics();
        TokenTrackerImpl tracker = new TokenTrackerImpl("zero-byte-session", "test-client");
        tracker.record(ResourceType.HTTP_REQUEST, 1);

        ExecutionManager.copyExplicitHttpMetrics(tracker, metrics);

        assertEquals(metrics.getHttpRequestCount(), 1L);
        assertEquals(metrics.getHttpBytesDownloaded(), 0L);
    }

    @Test
    public void explicitlyRecordedHttpTotalsAreCopiedWithoutLoss() {
        SessionMetrics metrics = new SessionMetrics();
        TokenTrackerImpl tracker = new TokenTrackerImpl("measured-tracker-session", "test-client");
        tracker.record(ResourceType.HTTP_REQUEST, 2);
        tracker.record(ResourceType.HTTP_BYTES, 101);

        ExecutionManager.copyExplicitHttpMetrics(tracker, metrics);

        assertEquals(metrics.getHttpRequestCount(), 2L);
        assertEquals(metrics.getHttpBytesDownloaded(), 101L);
        assertEquals(metrics.getHttpBytesUploaded(), 0L);
    }

}
