package org.webharvest.plugin.core;

import com.google.common.eventbus.EventBus;
import com.google.common.util.concurrent.Monitor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.events.ScraperExecutionExitEvent;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.EventBasedStatusHolder;
import org.webharvest.runtime.ScraperState;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

/**
 * Unit tests for ExitPlugin.
 * 
 * @author Web-Harvest Team
 * @since 2.1.0
 */
public class ExitPluginTest {

    @Mock
    private PluginConfiguration configuration;
    
    @Mock
    private DynamicScopeContext context;
    
    @Mock
    private EventBus eventBus;
    
    private ExitPlugin plugin;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        plugin = new ExitPlugin();
        
        // Inject EventBus using reflection
        try {
            java.lang.reflect.Field eventBusField = ExitPlugin.class.getDeclaredField("eventBus");
            eventBusField.setAccessible(true);
            eventBusField.set(plugin, eventBus);
        } catch (Exception e) {
            throw new RuntimeException("Failed to inject EventBus", e);
        }
    }

    @Test
    public void testGetMetadata() {
        PluginMetadata metadata = plugin.getMetadata();
        
        assertNotNull(metadata);
        assertEquals(metadata.getId(), "exit");
        assertEquals(metadata.getName(), "Exit");
        assertEquals(metadata.getVersion(), "2.3.0");
        assertNotNull(metadata.getDescription());
        assertEquals(metadata.getAuthor(), "Web-Harvest Team");
        assertEquals(metadata.getCategory(), "Utilities");
        assertTrue(metadata.isCorePlugin());
        assertEquals(metadata.getElementName(), "exit");
        assertEquals(plugin.getMetadata().getNamespace(), "http://org.webharvest/schema/2.1/core");
    }

    @Test
    public void testGetConfigurationSchema() {
        PluginConfigurationSchema schema = plugin.getConfigurationSchema();
        
        assertNotNull(schema);
        assertEquals(schema.getVersion(), "2.3.0");
        assertFalse(schema.allowsBody());
        assertEquals(schema.getRequiredSubElements().length, 0);
        assertEquals(schema.getAllowedSubElements().length, 0);
        assertEquals(schema.getRequiredAttributes().length, 0);
        assertEquals(schema.getOptionalAttributes().length, 3);
        
        // Check attribute definitions
        PluginConfigurationSchema.AttributeDefinition[] attributes = schema.getAttributeDefinitions();
        assertEquals(attributes.length, 3);
        
        // Check id attribute
        PluginConfigurationSchema.AttributeDefinition idAttr = schema.getAttribute("id");
        assertNotNull(idAttr);
        assertEquals(idAttr.getName(), "id");
        assertEquals(idAttr.getType(), PluginConfigurationSchema.AttributeType.STRING);
        assertFalse(idAttr.isRequired());
        assertNull(idAttr.getDefaultValue());
        
        // Check condition attribute
        PluginConfigurationSchema.AttributeDefinition conditionAttr = schema.getAttribute("condition");
        assertNotNull(conditionAttr);
        assertEquals(conditionAttr.getName(), "condition");
        assertEquals(conditionAttr.getType(), PluginConfigurationSchema.AttributeType.STRING);
        assertFalse(conditionAttr.isRequired());
        assertEquals(conditionAttr.getDefaultValue(), "true");
        
        // Check message attribute
        PluginConfigurationSchema.AttributeDefinition messageAttr = schema.getAttribute("message");
        assertNotNull(messageAttr);
        assertEquals(messageAttr.getName(), "message");
        assertEquals(messageAttr.getType(), PluginConfigurationSchema.AttributeType.STRING);
        assertFalse(messageAttr.isRequired());
        assertEquals(messageAttr.getDefaultValue(), "");
    }

    @Test
    public void testInitializeWithValidConfiguration() throws PluginException {
        plugin.initialize(configuration);
        
        assertTrue(plugin.isInitialized(), "Valid configuration should initialize the plugin");
    }

    @Test(expectedExceptions = PluginException.class)
    public void testInitializeWithNullConfiguration() throws PluginException {
        plugin.initialize(null);
    }

    @Test
    public void testValidateConfigurationWithValidConfiguration() throws PluginValidationException {
        plugin.validateConfiguration(configuration);
        
        // Successful return confirms the valid configuration is accepted.
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void testValidateConfigurationWithNullConfiguration() throws PluginValidationException {
        plugin.validateConfiguration(null);
    }

    private void assertExitSignal(String expectedMessage) throws InterruptedException, PluginException {
        try {
            plugin.execute(context);
            fail("Expected ScraperExecutionExitException");
        } catch (ScraperExecutionExitException expected) {
            assertEquals(expected.getMessage(), expectedMessage);
        }
    }

    @Test
    public void testExecuteWithTrueCondition() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn("true");
        when(configuration.getProperty("message")).thenReturn("Test exit message");
        
        plugin.initialize(configuration);
        
        assertExitSignal("Test exit message");
        
        // Verify that exit event was posted
        verify(eventBus).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecutePublishesExitToTheOwningExecutionOnly() throws Exception {
        Harvester owner = mock(Harvester.class);
        Harvester otherOwner = mock(Harvester.class);
        ExecutionScopeContext executionScope = new ExecutionScopeContext();
        executionScope.begin(owner);
        EventBasedStatusHolder ownerStatus = new EventBasedStatusHolder(new Monitor(), executionScope);
        ExecutionScopeContext otherScope = new ExecutionScopeContext();
        otherScope.begin(otherOwner);
        EventBasedStatusHolder otherStatus = new EventBasedStatusHolder(new Monitor(), otherScope);
        EventBus runtimeBus = new EventBus();
        runtimeBus.register(ownerStatus);
        runtimeBus.register(otherStatus);

        java.lang.reflect.Field eventBusField = ExitPlugin.class.getDeclaredField("eventBus");
        eventBusField.setAccessible(true);
        eventBusField.set(plugin, runtimeBus);
        java.lang.reflect.Field scopeField = ExitPlugin.class.getDeclaredField("executionScope");
        scopeField.setAccessible(true);
        scopeField.set(plugin, executionScope);

        when(configuration.getProperty("condition")).thenReturn("true");
        when(configuration.getProperty("message")).thenReturn("owned exit");
        plugin.initialize(configuration);

        assertExitSignal("owned exit");

        assertEquals(ownerStatus.getStatus(), ScraperState.EXIT,
                "The owner-scoped status holder must receive the real ExitPlugin event");
        assertEquals(otherStatus.getStatus(), ScraperState.RUNNING,
                "A concurrent execution must not receive another Harvester's exit event");
    }

    @Test
    public void testExecuteWithFalseCondition() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn("false");
        
        plugin.initialize(configuration);
        
        Variable result = plugin.execute(context);
        
        assertNotNull(result);
        assertTrue(result instanceof EmptyVariable);
        
        // Verify that no exit event was posted
        verify(eventBus, never()).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecuteWithEmptyCondition() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn("");
        
        plugin.initialize(configuration);
        
        assertExitSignal("");
        
        // Verify that exit event was posted (empty condition defaults to "true")
        verify(eventBus).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecuteWithNullCondition() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn(null);
        
        plugin.initialize(configuration);
        
        assertExitSignal("");
        
        // Verify that exit event was posted (null condition defaults to "true")
        verify(eventBus).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecuteWithNullMessage() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn("true");
        when(configuration.getProperty("message")).thenReturn(null);
        
        plugin.initialize(configuration);
        
        assertExitSignal("");
        
        // Verify that exit event was posted with empty message
        verify(eventBus).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecuteWithEmptyMessage() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn("true");
        when(configuration.getProperty("message")).thenReturn("");
        
        plugin.initialize(configuration);
        
        assertExitSignal("");
        
        // Verify that exit event was posted with empty message
        verify(eventBus).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecuteWithIdAttribute() throws InterruptedException, PluginException {
        when(configuration.getProperty("id")).thenReturn("test-exit");
        when(configuration.getProperty("condition")).thenReturn("true");
        when(configuration.getProperty("message")).thenReturn("Exit with ID");
        
        plugin.initialize(configuration);
        
        assertExitSignal("Exit with ID");
        
        // Verify that exit event was posted
        verify(eventBus).post(any(ScraperExecutionExitEvent.class));
    }

    @Test
    public void testExecuteMultipleTimes() throws InterruptedException, PluginException {
        when(configuration.getProperty("condition")).thenReturn("true");
        when(configuration.getProperty("message")).thenReturn("Multiple executions");
        
        plugin.initialize(configuration);
        
        // Execute multiple times
        assertExitSignal("Multiple executions");
        assertExitSignal("Multiple executions");
        
        // Verify that exit event was posted for each execution
        verify(eventBus, times(2)).post(any(ScraperExecutionExitEvent.class));
    }
}
