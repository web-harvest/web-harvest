/*
 * Copyright (c) 2006-2025 the original author or authors.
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

package org.webharvest.plugin.mail;

import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.mockito.Mockito;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.scripting.ScriptEngine;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.scripting.ScriptSource;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.lang.reflect.Field;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.testng.Assert.*;

/**
 * Test class for MailPlugin.
 * 
 * @author Robert Bala
 * @since 2.1.0
 */
public class MailPluginTest {

    private MailPlugin plugin;
    private DynamicScopeContext context;

    @BeforeMethod
    public void setUp() {
        plugin = new MailPlugin();
        context = new org.webharvest.runtime.ScraperContext();
    }

    @Test
    public void testGetMetadata() {
        assertNotNull(plugin.getMetadata());
        assertEquals("Mail Plugin", plugin.getMetadata().getName());
        assertEquals("mail", plugin.getMetadata().getElementName());
        assertEquals("http://org.webharvest/schema/2.1/core", plugin.getMetadata().getNamespace());
    }

    @Test
    public void testGetConfigurationSchema() {
        assertNotNull(plugin.getConfigurationSchema());
        assertNotNull(plugin.getConfigurationSchema().getAttributeDefinitions());
        assertTrue(plugin.getConfigurationSchema().getAttributeDefinitions().length >= 0);
    }

    @Test
    public void testConfigurationValidation() throws Exception {
        // Test valid configuration
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "localhost");
        config.setProperty("smtp-port", "25");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        config.setProperty("body", "Test Body");
        
        plugin.initialize(config);
        // Configuration is protected, so we can't access it directly
    }

    @Test
    public void interruptedBodyExecutionPropagatesBeforeSmtpSend() throws Exception {
        InterruptedException interruption = new InterruptedException("mail body interrupted");
        MailPlugin interruptingPlugin = new InterruptingBodyMailPlugin(interruption);
        DefaultPluginConfiguration config = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "127.0.0.1");
        config.setProperty("smtp-port", "25");
        config.setProperty("from", "sender@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Interrupted message");
        interruptingPlugin.initialize(config);

        try {
            interruptingPlugin.execute(context);
            fail("Expected the nested body interruption to propagate");
        } catch (InterruptedException actual) {
            assertSame(actual, interruption, "The original interruption must be preserved");
            assertTrue(Thread.currentThread().isInterrupted(), "The interrupt flag must be restored");
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    public void wrappedTemplateInterruptionPropagatesBeforeSmtpSetup() throws Exception {
        ScraperContext templateContext = new ScraperContext();
        templateContext.setScriptingLanguage(ScriptingLanguage.BEANSHELL);

        InterruptedException interruption = new InterruptedException("mail template interrupted");
        ScriptEngine engine = Mockito.mock(ScriptEngine.class);
        when(engine.evaluate(any(DynamicScopeContext.class), any(ScriptSource.class)))
            .thenThrow(new IllegalStateException("script wrapper", interruption));
        ScriptEngineFactory factory = Mockito.mock(ScriptEngineFactory.class);
        when(factory.getEngine(any(ScriptSource.class))).thenReturn(engine);

        Field factoryField = ScraperContext.class.getDeclaredField("scriptEngineFactory");
        factoryField.setAccessible(true);
        factoryField.set(templateContext, factory);

        MailPlugin templatePlugin = new MailPlugin();
        DefaultPluginConfiguration config = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "${interrupted}");
        config.setProperty("smtp-port", "25");
        config.setProperty("from", "sender@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Interrupted template");
        templatePlugin.initialize(config);

        try {
            templatePlugin.execute(templateContext);
            fail("A wrapped interruption during template evaluation must not fall back to the original template");
        } catch (InterruptedException actual) {
            assertSame(actual, interruption, "The original nested interruption must be preserved");
            assertTrue(Thread.currentThread().isInterrupted(), "The interrupt flag must be restored");
        } finally {
            Thread.interrupted();
        }
    }

    @Test(expectedExceptions = PluginException.class)
    public void testConfigurationValidationWithNullConfig() throws Exception {
        plugin.initialize(null);
    }

    @Test(expectedExceptions = PluginException.class)
    public void testConfigurationValidationWithMissingRequiredAttributes() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        // Missing required attributes
        plugin.initialize(config);
    }

    @Test
    public void emptyBodyRemainsSupportedForPlainAndHtmlMessages() throws Exception {
        SimpleEmail plainEmail = new SimpleEmail();
        plainEmail.setHostName("localhost");
        plainEmail.setFrom("sender@example.com");
        plainEmail.addTo("recipient@example.com");
        plainEmail.setSubject("Empty body");
        MailPlugin.setBodyContent(plainEmail, "", false);
        plainEmail.buildMimeMessage();
        assertNotNull(plainEmail.getMimeMessage());

        HtmlEmail htmlEmail = new HtmlEmail();
        htmlEmail.setHostName("localhost");
        htmlEmail.setFrom("sender@example.com");
        htmlEmail.addTo("recipient@example.com");
        htmlEmail.setSubject("Empty HTML body");
        MailPlugin.setBodyContent(htmlEmail, "", true);
        htmlEmail.buildMimeMessage();
        assertNotNull(htmlEmail.getMimeMessage());

        SimpleEmail plainWithBody = new SimpleEmail();
        plainWithBody.setHostName("localhost");
        plainWithBody.setFrom("sender@example.com");
        plainWithBody.addTo("recipient@example.com");
        plainWithBody.setSubject("Plain body");
        MailPlugin.setBodyContent(plainWithBody, "Plaintext body", false);
        plainWithBody.buildMimeMessage();
        assertNotNull(plainWithBody.getMimeMessage().getContent());

        HtmlEmail htmlWithBody = new HtmlEmail();
        htmlWithBody.setHostName("localhost");
        htmlWithBody.setFrom("sender@example.com");
        htmlWithBody.addTo("recipient@example.com");
        htmlWithBody.setSubject("HTML body");
        MailPlugin.setBodyContent(htmlWithBody, "<p>Hello</p>", true);
        htmlWithBody.buildMimeMessage();
        assertNotNull(htmlWithBody.getMimeMessage().getContent());
    }

    @Test(expectedExceptions = PluginValidationException.class)
    public void configurationSchemaRejectsNullConfiguration() throws Exception {
        plugin.getConfigurationSchema().validate(null);
    }

    @Test
    public void testExecuteWithInvalidHost() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "invalid-host-that-does-not-exist");
        config.setProperty("smtp-port", "25");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        plugin = new TestMailPlugin("Test Body");
        plugin.initialize(config);

        // Should throw PluginException due to DNS/connection failure
        try {
            plugin.execute(context);
            fail("Expected PluginException");
        } catch (Exception e) {
            assertTrue(e.getMessage().contains("Mail operation failed")
                    || e.getMessage().contains("operation failed")
                    || e.getMessage().contains("Failed to initialize plugin")
                    || e.getMessage().contains("Failed to send email"));
        }
    }

    @Test
    public void testExecuteWithUnavailableLocalSmtpServer() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "127.0.0.1");
        config.setProperty("smtp-port", "1");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        plugin = new TestMailPlugin("Test Body");

        plugin.initialize(config);

        // The plugin must reach SMTP delivery and report the unavailable server.
        try {
            plugin.execute(context);
            fail("Expected PluginException");
        } catch (Exception e) {
            assertTrue(e.getMessage().contains("Mail operation failed")
                    || e.getMessage().contains("Failed to send email")
                    || e.getMessage().contains("operation failed"));
        }
    }

    private static class TestMailPlugin extends MailPlugin {
        private final String body;

        private TestMailPlugin(String body) {
            this.body = body;
        }

        @Override
        protected Variable executeBody(DynamicScopeContext context) {
            return new NodeVariable(body);
        }
    }

    @Test
    public void schemaDeclaresExplicitTransportAndCredentialReferenceAttributes() {
        java.util.List<String> optionalAttributes = java.util.Arrays.asList(
                plugin.getConfigurationSchema().getOptionalAttributes());

        assertTrue(optionalAttributes.contains("smtp-transport"));
        assertTrue(optionalAttributes.contains("smtp-auth"));
        assertTrue(optionalAttributes.contains("smtp-credential-ref"));
        assertTrue(optionalAttributes.contains("smtp-trust-server-certificate"));
        assertTrue(optionalAttributes.contains("smtp-trust-store-path"));
        assertTrue(optionalAttributes.contains("smtp-certificate-pin-sha256"));
        assertFalse(optionalAttributes.contains("username"));
        assertFalse(optionalAttributes.contains("password"));
        assertFalse(optionalAttributes.contains("ssl"));
        assertFalse(optionalAttributes.contains("starttls"));
    }

    @Test
    public void legacyUsernameAttributeAcceptedDuringTransition() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration(
                "mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "localhost");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        config.setProperty("username", "legacy-user");
        plugin.initialize(config);
    }

    @Test
    public void testExecuteWithValidConfiguration() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "localhost");
        config.setProperty("smtp-port", "25");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        config.setProperty("body", "Test Body");
        
        plugin.initialize(config);
        
        // Test that plugin can be initialized without errors
        // Note: executeAction is private, so we can't test it directly
    }

    @Test
    public void testGetStringProperty() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "test-host");
        config.setProperty("smtp-port", "25");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        config.setProperty("body", "Test Body");
        
        plugin.initialize(config);
        
        // Test that plugin can be initialized without errors
        // Note: getStringProperty is protected, so we can't test it directly
    }

    @Test
    public void testGetIntProperty() throws Exception {
        DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
        config.setProperty("smtp-host", "localhost");
        config.setProperty("smtp-port", "587");
        config.setProperty("from", "test@example.com");
        config.setProperty("to", "recipient@example.com");
        config.setProperty("subject", "Test Subject");
        config.setProperty("body", "Test Body");
        
        plugin.initialize(config);
        
        // Test that plugin can be initialized without errors
        // Note: getIntProperty is protected, so we can't test it directly
    }

    private static final class InterruptingBodyMailPlugin extends MailPlugin {
        private final InterruptedException interruption;

        private InterruptingBodyMailPlugin(InterruptedException interruption) {
            this.interruption = interruption;
        }

        @Override
        protected Variable executeBody(DynamicScopeContext context) throws InterruptedException {
            throw interruption;
        }
    }

    @Test
    public void testExecuteWithDifferentActions() throws Exception {
        String[] actions = {"send"};
        
        for (String action : actions) {
            MailPlugin testPlugin = new MailPlugin();
            DefaultPluginConfiguration config = new DefaultPluginConfiguration("mail", "http://org.webharvest/schema/2.1/core", "mail");
            config.setProperty("smtp-host", "localhost");
            config.setProperty("smtp-port", "25");
            config.setProperty("from", "test@example.com");
            config.setProperty("to", "recipient@example.com");
            config.setProperty("subject", "Test Subject");
            config.setProperty("body", "Test Body");
            config.setProperty("action", action);
            
            testPlugin.initialize(config);
            
            // Test that plugin can be initialized for each action
        }
    }
}
