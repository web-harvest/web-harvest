package org.webharvest.plugin.core;

import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

import org.testng.annotations.Test;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.exceptions.PluginValidationException;

/**
 * Public {@link PluginConfigurationSchema#validate(PluginConfiguration)} branches
 * on nested metadata schemas that are cheap to exercise in isolation.
 */
public class NestedPluginSchemaBranchContractTest {

    @Test
    public void httpSchemaAcceptsAllRuntimeSupportedMethodsAndRejectsUnknownMethods() throws Exception {
        PluginConfigurationSchema schema = new HttpPlugin().getMetadata().getConfigurationSchema();

        for (String method : java.util.List.of("GET", "POST", "PUT", "DELETE", "HEAD", "OPTIONS", "PATCH", "TRACE")) {
            PluginConfiguration configuration = mock(PluginConfiguration.class);
            when(configuration.getProperty("url")).thenReturn("https://example.com/");
            when(configuration.getProperty("method", "GET")).thenReturn(method);
            schema.validate(configuration);
        }

        PluginConfiguration unsupported = mock(PluginConfiguration.class);
        when(unsupported.getProperty("url")).thenReturn("https://example.com/");
        when(unsupported.getProperty("method", "GET")).thenReturn("BREW");
        try {
            schema.validate(unsupported);
            fail("Unsupported methods must be rejected by metadata schema validator");
        } catch (PluginValidationException expected) {
            assertEquals(expected.getMessage(), "Unsupported HTTP method: BREW");
        }
    }

    @Test
    public void httpSchemaRequiresUrl() throws Exception {
        PluginConfigurationSchema schema = new HttpPlugin().getMetadata().getConfigurationSchema();
        PluginConfiguration missingUrl = mock(PluginConfiguration.class);
        when(missingUrl.getProperty("url")).thenReturn("  ");
        try {
            schema.validate(missingUrl);
            fail("Blank URL must be rejected");
        } catch (PluginValidationException e) {
            assertEquals(e.getMessage(), "URL is required");
        }
    }

    @Test
    public void whileSchemaValidatesMaxloopsRangeAndFormat() throws Exception {
        PluginConfigurationSchema schema = new WhilePlugin().getMetadata().getConfigurationSchema();

        PluginConfiguration valid = mock(PluginConfiguration.class);
        when(valid.getProperty("maxloops")).thenReturn("10");
        schema.validate(valid);

        PluginConfiguration tooLow = mock(PluginConfiguration.class);
        when(tooLow.getProperty("maxloops")).thenReturn("0");
        try {
            schema.validate(tooLow);
            fail("Zero maxloops must be rejected");
        } catch (PluginValidationException e) {
            assertEquals(e.getMessage(), "Maxloops must be between 1 and 1000000");
        }

        PluginConfiguration nonNumeric = mock(PluginConfiguration.class);
        when(nonNumeric.getProperty("maxloops")).thenReturn("lots");
        try {
            schema.validate(nonNumeric);
            fail("Non-numeric maxloops must be rejected");
        } catch (PluginValidationException e) {
            assertEquals(e.getMessage(), "Maxloops must be a valid integer");
        }
    }

    @Test
    public void textSchemaRejectsUnknownCharset() throws Exception {
        PluginConfigurationSchema schema = new TextPlugin().getMetadata().getConfigurationSchema();
        PluginConfiguration badCharset = mock(PluginConfiguration.class);
        when(badCharset.getProperty("charset")).thenReturn("NOT-A-CHARSET");
        try {
            schema.validate(badCharset);
            fail("Invalid charset must throw PluginValidationException");
        } catch (PluginValidationException e) {
            assertTrue(e.getMessage().contains("Invalid charset"));
        }
    }
}
