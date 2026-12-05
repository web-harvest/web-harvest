package org.webharvest.events;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.Registry;
import org.webharvest.runtime.composition.RuntimeEventPort;

import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

/**
 * Tests for HarvesterEventSink - event publishing to the Harvester runtime event port.
 *
 * @author Robert Bala
 * @since 2.2.0
 */
public class HarvesterEventSinkTest {

    private HarvesterEventSink sink;
    private Registry<Harvester, RuntimeEventPort> mockRegistry;
    private RuntimeEventPort mockEventPort;
    private Harvester mockHarvester;

    @BeforeMethod
    public void setUp() {
        mockRegistry = mock(Registry.class);
        mockEventPort = mock(RuntimeEventPort.class);
        mockHarvester = mock(Harvester.class);

        sink = new HarvesterEventSink(mockRegistry);
    }

    // ========== Constructor Tests ==========

    @Test
    public void testConstructor() {
        assertNotNull(sink);
    }

    // ========== publish() Tests ==========

    @Test
    public void testPublishEvent() {
        HarvesterEvent event = mock(HarvesterEvent.class);
        when(event.getHarvester()).thenReturn(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event);

        verify(mockEventPort).publish(event);
    }

    @Test
    public void testPublishMultipleEvents() {
        HarvesterEvent event1 = mock(HarvesterEvent.class);
        HarvesterEvent event2 = mock(HarvesterEvent.class);

        when(event1.getHarvester()).thenReturn(mockHarvester);
        when(event2.getHarvester()).thenReturn(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event1);
        sink.publish(event2);

        verify(mockEventPort).publish(event1);
        verify(mockEventPort).publish(event2);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testPublishNullEventThrows() {
        sink.publish(null);
    }

    @Test
    public void testPublishNullEventMessage() {
        try {
            sink.publish(null);
            fail("Should throw IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("Event is requried") ||
                      e.getMessage().contains("Event is required")); // Note: typo in original
        }
    }

    @Test(expectedExceptions = IllegalStateException.class)
    public void testPublishWhenEventBusNotFoundThrows() {
        HarvesterEvent event = mock(HarvesterEvent.class);
        when(event.getHarvester()).thenReturn(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(null);

        sink.publish(event);
    }

    @Test
    public void testPublishEventBusNotFoundMessage() {
        HarvesterEvent event = mock(HarvesterEvent.class);
        when(event.getHarvester()).thenReturn(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(null);

        try {
            sink.publish(event);
            fail("Should throw IllegalStateException");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Could not find") ||
                      e.getMessage().contains("Cound not find")); // Note: typo in original
        }
    }

    // ========== Event Routing Tests ==========

    @Test
    public void testEventRoutedToCorrectHarvester() {
        Harvester harvester1 = mock(Harvester.class);
        Harvester harvester2 = mock(Harvester.class);
        RuntimeEventPort eventPort1 = mock(RuntimeEventPort.class);
        RuntimeEventPort eventPort2 = mock(RuntimeEventPort.class);

        HarvesterEvent event1 = mock(HarvesterEvent.class);
        HarvesterEvent event2 = mock(HarvesterEvent.class);

        when(event1.getHarvester()).thenReturn(harvester1);
        when(event2.getHarvester()).thenReturn(harvester2);
        when(mockRegistry.lookup(harvester1)).thenReturn(eventPort1);
        when(mockRegistry.lookup(harvester2)).thenReturn(eventPort2);

        sink.publish(event1);
        sink.publish(event2);

        // Each event goes to its own port
        verify(eventPort1).publish(event1);
        verify(eventPort2).publish(event2);
        verify(eventPort1, never()).publish(event2);
        verify(eventPort2, never()).publish(event1);
    }

    @Test
    public void testLookupCallsRegistry() {
        HarvesterEvent event = mock(HarvesterEvent.class);
        when(event.getHarvester()).thenReturn(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event);

        verify(mockRegistry).lookup(mockHarvester);
    }

    @Test
    public void testPublishGetsHarvesterFromEvent() {
        HarvesterEvent event = mock(HarvesterEvent.class);
        when(event.getHarvester()).thenReturn(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event);

        verify(event).getHarvester();
    }

    @Test
    public void rejectsEventCreatedByPreviousHarvesterGeneration() {
        when(mockHarvester.getExecutionGeneration()).thenReturn(1L, 2L);
        ScraperExecutionStoppedEvent stale = new ScraperExecutionStoppedEvent(mockHarvester);

        try {
            sink.publish(stale);
            fail("A stale event must not be published into the next execution generation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("generation"));
        }

        verify(mockRegistry, never()).lookup(mockHarvester);
        verifyNoInteractions(mockEventPort);
    }

    @Test
    public void explicitCommandGenerationSurvivesDelayedEventConstruction() {
        when(mockHarvester.getExecutionGeneration()).thenReturn(2L);
        ScraperExecutionStoppedEvent delayed =
            new ScraperExecutionStoppedEvent(mockHarvester, 1L);

        try {
            sink.publish(delayed);
            fail("An asynchronously constructed event must retain its request generation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("generation"));
        }

        verify(mockRegistry, never()).lookup(mockHarvester);
    }

    @Test
    public void rejectsLegacyEventWithoutGenerationForGenerationAwareHarvester() {
        when(mockHarvester.getExecutionGeneration()).thenReturn(4L);
        HarvesterEvent legacy = new HarvesterEvent() {
            @Override
            public Harvester getHarvester() {
                return mockHarvester;
            }
        };

        try {
            sink.publish(legacy);
            fail("Generation-aware runs must reject events without a captured generation");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("generation"));
        }

        verify(mockRegistry, never()).lookup(mockHarvester);
    }

    // ========== Concrete Event Types Tests ==========

    @Test
    public void testPublishScraperExecutionPausedEvent() {
        ScraperExecutionPausedEvent event = new ScraperExecutionPausedEvent(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event);

        verify(mockEventPort).publish(event);
    }

    @Test
    public void testPublishScraperExecutionContinuedEvent() {
        ScraperExecutionContinuedEvent event = new ScraperExecutionContinuedEvent(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event);

        verify(mockEventPort).publish(event);
    }

    @Test
    public void testPublishScraperExecutionStoppedEvent() {
        ScraperExecutionStoppedEvent event = new ScraperExecutionStoppedEvent(mockHarvester);
        when(mockRegistry.lookup(mockHarvester)).thenReturn(mockEventPort);

        sink.publish(event);

        verify(mockEventPort).publish(event);
    }

    // Note: ScraperExecutionExitEvent is NOT a HarvesterEvent (different interface)
    // It has String message instead of Harvester reference
}
