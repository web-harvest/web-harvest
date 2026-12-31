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
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISING OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.mail;

import java.io.IOException;
import java.time.Duration;

import javax.activation.DataSource;

import org.apache.commons.mail.ByteArrayDataSource;
import org.apache.commons.mail.Email;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.apache.commons.mail.SimpleEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Sends plain-text or HTML email through an SMTP server.
 *
 * <p>
 * Transport security is selected explicitly with {@code smtp-transport}
 * ({@code plain}, {@code starttls}, or {@code tls}). Port numbers do not imply
 * a transport mode. STARTTLS and implicit TLS requests fail closed when the
 * negotiated security cannot be established.
 * </p>
 * <p>
 * SMTP authentication is optional via {@code smtp-auth} and an opaque
 * {@code smtp-credential-ref} resolved by a host secret capability (see issue
 * #424). Plaintext password attributes are not supported.
 * </p>
 *
 * <h2>Usage</h2>
 * <pre>
 * &lt;mail smtp-host="localhost"
 *       smtp-port="25"
 *       from="scraper@example.com"
 *       to="admin@example.com"
 *       subject="Scraping completed"&gt;
 *     Scraping job completed successfully.
 * &lt;/mail&gt;
 * </pre>
 *
 * <h2>Supported parameters</h2>
 * <ul>
 *   <li><strong>smtp-host:</strong> SMTP server hostname (required)</li>
 *   <li><strong>smtp-port:</strong> SMTP server port (default: 25)</li>
 *   <li><strong>from:</strong> Sender email address (required)</li>
 *   <li><strong>from-name:</strong> Optional friendly sender name</li>
 *   <li><strong>to:</strong> Recipient email address (required)</li>
 *   <li><strong>subject:</strong> Email subject (required)</li>
 *   <li><strong>type:</strong> Email type, "text" or "html" (default: text)</li>
 *   <li><strong>smtp-transport:</strong> {@code plain} (default), {@code starttls}, or {@code tls}</li>
 *   <li><strong>smtp-auth:</strong> {@code true} to authenticate (default: false)</li>
 *   <li><strong>smtp-credential-ref:</strong> opaque secret reference when {@code smtp-auth=true}</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 */
@CorePlugin(elementName = "mail")
public class MailPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(MailPlugin.class);

    private static final String SMTP_HOST_ATT_NAME = "smtp-host";
    private static final String SMTP_PORT_ATT_NAME = "smtp-port";
    private static final String FROM_ATT_NAME = "from";
    private static final String FROM_NAME_ATT_NAME = "from-name";  // Bug #4: Friendly sender name
    private static final String TO_ATT_NAME = "to";
    private static final String SUBJECT_ATT_NAME = "subject";
    private static final String TYPE_ATT_NAME = "type";

    private static final PluginMetadata METADATA = new PluginMetadata() {
        @Override
        public String getName() {
            return "Mail Plugin";
        }

        @Override
        public String getDescription() {
            return "Plugin for sending emails";
        }

        @Override
        public String getVersion() {
            return "2.1.0";
        }

        @Override
        public String getClassName() {
            return MailPlugin.class.getName();
        }

        @Override
        public boolean isCorePlugin() {
            return true;
        }

        @Override
        public String getElementName() {
            return "mail";
        }

        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }

        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        @Override
        public String[] getTags() {
            return new String[0];
        }

        @Override
        public String getCategory() {
            return "Communication";
        }

        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        @Override
        public String getId() {
            return "MailPlugin";
        }

        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new PluginConfigurationSchema() {
                @Override
                public AttributeDefinition[] getAttributeDefinitions() {
                    return new AttributeDefinition[0];
                }

                @Override
                public String[] getRequiredAttributes() {
                    return new String[] { SMTP_HOST_ATT_NAME, FROM_ATT_NAME, TO_ATT_NAME, SUBJECT_ATT_NAME };
                }

                @Override
                public String[] getOptionalAttributes() {
                    return new String[] {
                        SMTP_PORT_ATT_NAME,
                        TYPE_ATT_NAME,
                        FROM_NAME_ATT_NAME,
                        SmtpMailSessionConfigurer.SMTP_TRANSPORT_ATT_NAME,
                        SmtpMailSessionConfigurer.SMTP_AUTH_ATT_NAME,
                        SmtpMailSessionConfigurer.SMTP_CREDENTIAL_REF_ATT_NAME,
                        SmtpMailSessionConfigurer.SMTP_TRUST_SERVER_CERT_ATT_NAME,
                        SmtpTlsTrustConfiguration.TRUST_STORE_PATH_ATT_NAME,
                        SmtpTlsTrustConfiguration.TRUST_STORE_TYPE_ATT_NAME,
                        SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME,
                        SmtpTlsTrustConfiguration.CERTIFICATE_PIN_SHA256_ATT_NAME
                    };
                }

                @Override
                public String getVersion() {
                    return "2.1.0";
                }

                @Override
                public boolean allowsBody() {
                    return true;
                }

                @Override
                public String[] getRequiredSubElements() {
                    return new String[0];
                }

                @Override
                public String[] getAllowedSubElements() {
                    return new String[0];
                }

                @Override
                public AttributeDefinition getAttribute(String name) {
                    return null;
                }

                @Override
                public void validate(PluginConfiguration configuration) throws PluginValidationException {
                    if (configuration == null) {
                        throw new PluginValidationException("Configuration cannot be null");
                    }

                    String[] required = getRequiredAttributes();
                    for (String attr : required) {
                        if (configuration.getProperty(attr) == null || configuration.getProperty(attr).trim().isEmpty()) {
                            throw new PluginValidationException("Required attribute '" + attr + "' is missing or empty");
                        }
                    }

                    SmtpMailSessionConfigurer.resolveAndValidate(
                            configuration, configuration.getProperty(SMTP_HOST_ATT_NAME));
                }
            };
        }
    };

    /**
     * Returns the metadata that identifies the SMTP mail plugin.
     *
     * @return metadata descriptor for the {@code mail} element
     */
    @Override
    public PluginMetadata getMetadata() {
        return METADATA;
    }

    /**
     * Returns the schema for SMTP mail configuration.
     * The schema requires smtp-host, from, to and subject; accepts optional
     * smtp-port, type and from-name attributes; and permits a message body.
     *
     * @return the mail plugin configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return METADATA.getConfigurationSchema();
    }

    /**
     * Validates the mail configuration during plugin initialization.
     *
     * @param configuration configuration supplied for this plugin instance
     * @throws PluginException if the configuration is null or a required attribute is missing
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        doValidateConfiguration(configuration);
    }

    /**
     * Checks the SMTP mail configuration against its declared schema.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException if the configuration is null or a required attribute is missing
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        getConfigurationSchema().validate(configuration);
    }

    /**
     * Builds and sends a plain-text or HTML email through the configured SMTP server.
     * A successful send returns the provider's message identifier; a failed send
     * is wrapped with the best-known external delivery disposition.
     *
     * @param context execution context providing the message body, charset and deadline
     * @return a node variable containing the successful SMTP message identifier
     * @throws InterruptedException if execution is interrupted
     * @throws RuntimeException if email setup or SMTP delivery fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        String smtpHost = config.getProperty(SMTP_HOST_ATT_NAME);
        int smtpPort = Integer.parseInt(evaluateTemplate(config.getProperty(SMTP_PORT_ATT_NAME, "25"), context));
        String from = config.getProperty(FROM_ATT_NAME);
        String fromName = config.getProperty(FROM_NAME_ATT_NAME);  // Bug #4: Friendly sender name
        String to = config.getProperty(TO_ATT_NAME);
        String subject = config.getProperty(SUBJECT_ATT_NAME);
        String type = config.getProperty(TYPE_ATT_NAME, "text");
        // Evaluate template expressions
        smtpHost = evaluateTemplate(smtpHost, context);
        from = evaluateTemplate(from, context);
        fromName = evaluateTemplate(fromName, context);  // Bug #4: Expand template in from-name
        to = evaluateTemplate(to, context);
        subject = evaluateTemplate(subject, context);

        SmtpResolvedSecuritySettings securitySettings;
        try {
            securitySettings = SmtpMailSessionConfigurer.resolveAndValidate(config, smtpHost);
        } catch (PluginValidationException validationFailure) {
            throw new RuntimeException(validationFailure.getMessage(), validationFailure);
        }
        SmtpTransportMode transportMode = securitySettings.transportMode();
        boolean smtpAuthRequested = securitySettings.smtpAuthRequested();
        SmtpTlsTrustConfiguration tlsTrustConfiguration = securitySettings.tlsTrustConfiguration();
        String smtpCredentialRef = securitySettings.smtpCredentialRef();
        
        LOGGER.debug("Mail Plugin - SMTP: " + smtpHost + ":" + smtpPort + " transport=" + transportMode.configToken()
                + ", auth=" + smtpAuthRequested + ", From: " + from + ", To: " + to + ", Subject: " + subject);

        boolean sendStarted = false;
        boolean sendConfirmed = false;
        SmtpCredentials smtpCredentials = null;
        char[] smtpPassword = null;
        try {
            Email email;
            if ("html".equalsIgnoreCase(type)) {
                email = new HtmlEmail();
            } else {
                email = new SimpleEmail();
            }
            
            email.setHostName(smtpHost);
            email.setSmtpPort(smtpPort);
            
            // Bug #4: Set friendly sender name if provided
            if (fromName != null && !fromName.trim().isEmpty()) {
                email.setFrom(from, fromName);
                LOGGER.debug("Mail from: {} <{}>", fromName, from);
            } else {
                email.setFrom(from);
                LOGGER.debug("Mail from: {}", from);
            }
            
            email.addTo(to);
            email.setSubject(subject);
            
            // Get body content
            String bodyContent = getBodyContent(context);
            setBodyContent(email, bodyContent, "html".equalsIgnoreCase(type));
            
            // Cap every provider timeout to the remaining owner-bound execution budget.
            // Legacy and unbounded executions retain the established finite defaults.
            ExecutionDeadline deadline = context == null ? null : context.getExecutionDeadline();
            int connectTimeout = TrackingSmtpSocketFactory.timeoutMillis(
                deadline, SmtpSocketResource.CONNECT_TIMEOUT_MILLIS);
            int readTimeout = TrackingSmtpSocketFactory.timeoutMillis(
                deadline, SmtpSocketResource.READ_TIMEOUT_MILLIS);
            int writeTimeout = TrackingSmtpSocketFactory.timeoutMillis(
                deadline, SmtpSocketResource.WRITE_TIMEOUT_MILLIS);
            email.setSocketConnectionTimeout(Duration.ofMillis(connectTimeout));
            email.setSocketTimeout(Duration.ofMillis(readTimeout));

            if (smtpAuthRequested) {
                try {
                    smtpCredentials = SmtpMailSessionConfigurer.resolveCredentials(context, smtpCredentialRef);
                    smtpPassword = smtpCredentials.password();
                    email.setAuthentication(smtpCredentials.username(), new String(smtpPassword));
                } catch (SmtpCredentialResolutionException credentialFailure) {
                    throw new RuntimeException(credentialFailure.getMessage(), credentialFailure);
                }
            }

            javax.net.ssl.SSLSocketFactory sslSocketFactory = null;
            if (tlsTrustConfiguration.hasExplicitTrust()) {
                String resolvedTrustStorePath = tlsTrustConfiguration.hasTrustStore()
                        ? evaluateTemplate(
                                tlsTrustConfiguration.trustStorePath(),
                                context,
                                SmtpTlsTrustConfiguration.TRUST_STORE_PATH_ATT_NAME)
                        : null;
                String resolvedTrustStorePassword = tlsTrustConfiguration.trustStorePassword() == null
                        ? null
                        : evaluateTemplate(
                                tlsTrustConfiguration.trustStorePassword(),
                                context,
                                SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME);
                char[] trustStorePassword =
                        SmtpTlsTrustSupport.resolveTrustStorePassword(resolvedTrustStorePassword);
                try {
                    sslSocketFactory = SmtpTlsTrustSupport.createSocketFactory(
                            tlsTrustConfiguration, resolvedTrustStorePath, trustStorePassword);
                } finally {
                    if (trustStorePassword != null) {
                        java.util.Arrays.fill(trustStorePassword, '\0');
                    }
                }
            }
            TrackingSmtpSocketFactory socketFactory =
                    new TrackingSmtpSocketFactory(deadline, sslSocketFactory);
            SmtpMailSessionConfigurer.applyTransport(
                    email, transportMode, smtpHost, smtpPort, tlsTrustConfiguration, socketFactory);
            javax.mail.Session mailSession = email.getMailSession();
            mailSession.getProperties().setProperty(
                "mail.smtp.writetimeout", Integer.toString(writeTimeout));
            if (smtpAuthRequested) {
                mailSession.getProperties().setProperty("mail.smtp.auth", "true");
            }

            try (SmtpSocketResource smtpResource = SmtpSocketResource.open(context, socketFactory)) {
                sendStarted = true;
                String messageId = email.send();
                sendConfirmed = true;
                LOGGER.debug("Mail sent successfully with message ID: " + messageId);
                return new NodeVariable("Email sent successfully. Message ID: " + messageId);
            }

        } catch (InterruptedException interrupted) {
            ExternalEffectDisposition disposition = sendConfirmed
                ? ExternalEffectDisposition.CONFIRMED
                : sendStarted ? ExternalEffectDisposition.UNKNOWN
                    : ExternalEffectDisposition.NOT_STARTED;
            interrupted.addSuppressed(MailPluginException.withDisposition(
                "SMTP delivery disposition: " + disposition, disposition, null));
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (EmailException e) {
            LOGGER.error("Failed to send email", e);
            ExternalEffectDisposition disposition = sendStarted
                ? ExternalEffectDisposition.UNKNOWN
                : ExternalEffectDisposition.NOT_STARTED;
            MailPluginException failure = MailPluginException.withDisposition(
                "SMTP delivery disposition: " + disposition, disposition, e);
            rethrowControlFlowWithDisposition(e, failure);
            throw new RuntimeException("Failed to send email: " + e.getMessage(), failure);
        } catch (Exception e) {
            LOGGER.error("Unexpected error in mail plugin", e);
            ExternalEffectDisposition disposition = sendConfirmed
                ? ExternalEffectDisposition.CONFIRMED
                : sendStarted ? ExternalEffectDisposition.UNKNOWN
                    : ExternalEffectDisposition.NOT_STARTED;
            MailPluginException failure = MailPluginException.withDisposition(
                "SMTP delivery disposition: " + disposition, disposition, e);
            rethrowControlFlowWithDisposition(e, failure);
            throw new RuntimeException("Unexpected error in mail plugin: " + e.getMessage(), failure);
        } finally {
            if (smtpPassword != null) {
                java.util.Arrays.fill(smtpPassword, '\0');
            }
            if (smtpCredentials != null) {
                smtpCredentials.close();
            }
        }
    }

    private static void rethrowControlFlowWithDisposition(
            Throwable failure, MailPluginException disposition) throws InterruptedException {
        org.webharvest.exception.ScraperExecutionExitException executionExit =
            findExecutionExitSignal(failure);
        if (executionExit != null) {
            executionExit.addSuppressed(disposition);
            throw executionExit;
        }
        InterruptedException interruption = findInterruptionCause(failure);
        if (interruption != null || Thread.currentThread().isInterrupted()) {
            if (interruption == null) {
                interruption = new InterruptedException("SMTP operation interrupted");
            }
            interruption.addSuppressed(disposition);
            Thread.currentThread().interrupt();
            throw interruption;
        }
    }

    static void setBodyContent(Email email, String bodyContent, boolean html) throws EmailException {
        // Commons Email 1.6.0 rejects empty strings in setMsg/setHtmlMsg.
        // Preserve WebHarvest's previous behavior: an omitted body is a valid empty message.
        if (bodyContent == null || bodyContent.isEmpty()) {
            return;
        }
        if (html) {
            ((HtmlEmail) email).setHtmlMsg(bodyContent);
        } else {
            email.setMsg(bodyContent);
        }
    }

    private String getBodyContent(DynamicScopeContext context) throws InterruptedException, PluginException {
        Variable bodyContent = executeBody(context);
        if (bodyContent == null || bodyContent instanceof EmptyVariable) {
            return "";
        }
        return bodyContent.toString(context.getCharset());
    }

    /**
     * Converts a runtime variable into a byte-backed attachment data source.
     *
     * @param variable variable to serialize; {@code null} produces no data source
     * @param charset character encoding used to serialize the variable
     * @param mimeType MIME type assigned to the resulting data source
     * @return a data source containing the serialized variable, or {@code null} when the input is null
     * @throws IOException if the variable cannot be converted to bytes using the requested charset
     */
    public static DataSource createDataSourceOfVariable(Variable variable, String charset, String mimeType) throws IOException {
        if (variable != null) {
            byte[] bytes = variable.toBinary(charset);
            return new ByteArrayDataSource(bytes, mimeType);
        }
        return null;
    }
    
    private String evaluateTemplate(String template, DynamicScopeContext context) throws InterruptedException {
        return evaluateTemplate(template, context, null);
    }

    private String evaluateTemplate(String template, DynamicScopeContext context, String attributeName)
            throws InterruptedException {
        if (template == null || template.isEmpty()) {
            return template;
        }

        try {
            return org.webharvest.runtime.templaters.BaseTemplater.evaluateToString(
                    template, context.getScriptingLanguage(), context);
        } catch (Exception e) {
            rethrowControlFlowIfPresent(e);
            if (attributeName != null && !attributeName.isBlank()) {
                LOGGER.warn("Failed to evaluate mail attribute '{}': {}", attributeName, e.getMessage());
            } else {
                LOGGER.warn("Failed to evaluate mail template: {}", e.getMessage());
            }
            return template;
        }
    }
}










