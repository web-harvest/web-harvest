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

package org.webharvest.plugin.ftp;

import java.io.IOException;

import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * FTP directory listing processor - lists files on FTP server.
 * 
 * <p>
 * The {@code <ftp-list>} processor lists files in FTP directory.
 * Must be used as a child element of {@code <ftp>}.
 * </p>
 * 
 * <h2>Usage</h2>
 * <pre>
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;ftp host="ftp.example.com" username="user" password="pass"&gt;
 *     &lt;def var="fileList"&gt;
 *         &lt;ftp-list path="/data/"/&gt;
 *     &lt;/def&gt;
 *     
 *     &lt;loop item="filename"&gt;
 *         ${fileList}
 *         &lt;ftp-get path="/data/${filename}"/&gt;
 *     &lt;/loop&gt;
 * &lt;/ftp&gt;
 * &lt;/config&gt;
 * </pre>
 * 
 * <p>See {@link FtpPlugin} for complete FTP examples.</p>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 2.0
 * @see FtpPlugin
 */
@CorePlugin(elementName = "ftp-list")
public class FtpListPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger(FtpListPlugin.class);

    private static final String HOST_ATT_NAME = "host";
    private static final String PORT_ATT_NAME = "port";
    private static final String USERNAME_ATT_NAME = "user";
    private static final String PASSWORD_ATT_NAME = "password";
    private static final String PATH_ATT_NAME = "path";

    private static final PluginMetadata METADATA = new PluginMetadata() {
        @Override
        public String getName() {
            return "FTP List Plugin";
        }

        @Override
        public String getDescription() {
            return "Plugin for listing files in FTP server directory";
        }

        @Override
        public String getVersion() {
            return "2.1.0";
        }

        @Override
        public String getClassName() {
            return FtpListPlugin.class.getName();
        }

        @Override
        public boolean isCorePlugin() {
            return true;
        }

        @Override
        public String getElementName() {
            return "ftp-list";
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
            return "FTP";
        }

        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        @Override
        public String getId() {
            return "FtpListPlugin";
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
                    return new String[] { HOST_ATT_NAME, USERNAME_ATT_NAME, PASSWORD_ATT_NAME };
                }

                @Override
                public String[] getOptionalAttributes() {
                    return new String[] { PORT_ATT_NAME, PATH_ATT_NAME };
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
                public String[] getRequiredParents() {
                    return new String[]{"ftp"};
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
                }
            };
        }
    };

    /**
     * Returns the metadata that identifies this FTP directory-listing plugin.
     *
     * @return metadata descriptor for the {@code ftp-list} element
     */
    @Override
    public PluginMetadata getMetadata() {
        return METADATA;
    }

    /**
     * Returns the schema describing the FTP directory-listing element.
     * The element requires host, user and password, accepts an optional port
     * and path, and may obtain the path from its body when omitted.
     *
     * @return the FTP directory-listing configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return METADATA.getConfigurationSchema();
    }

    /**
     * Validates the plugin configuration during initialization.
     *
     * @param configuration configuration supplied for this plugin instance
     * @throws PluginException if the configuration is null or lacks a required attribute
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        doValidateConfiguration(configuration);
    }

    /**
     * Checks the FTP directory-listing configuration against its declared schema.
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
     * Lists the entries in the configured remote directory as an XML fragment.
     * The path attribute defaults to {@code /}; a non-empty body overrides it.
     *
     * @param context execution context providing the FTP resource
     * @return XML containing each entry's name, size and file type
     * @throws InterruptedException if body evaluation or the FTP operation is interrupted or cancelled
     * @throws RuntimeException if FTP connection, authentication or directory listing fails
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        PluginConfiguration config = getConfiguration();
        
        String host = config.getProperty(HOST_ATT_NAME);
        int port = Integer.parseInt(config.getProperty(PORT_ATT_NAME, "21"));
        String username = config.getProperty(USERNAME_ATT_NAME);
        String password = config.getProperty(PASSWORD_ATT_NAME);
        String path = config.getProperty(PATH_ATT_NAME, "/");
        
        // If no path in attribute, get from body
        if (path.equals("/")) {
            String bodyPath;
            try {
                bodyPath = getBodyContent(context);
            } catch (PluginException e) {
                throw new RuntimeException("Error getting body content: " + e.getMessage(), e);
            }
            if (!bodyPath.isEmpty()) {
                path = bodyPath;
            }
        }
        
        LOGGER.debug("FTP List Plugin - Host: " + host + ":" + port + ", User: " + username + ", Path: " + path);
        
        try (FtpClientResource ftpResource = FtpClientResource.open(context)) {
            // Create FTP connection
            FTPClient ftpClient = ftpResource.getClient();
            ftpClient.connect(host, port);
            ftpResource.applyDeadlineToConnectedSocket();
            
            if (!ftpClient.login(username, password)) {
                throw new PluginException("FTP login failed");
            }
            
            // Change to directory
            if (!ftpClient.changeWorkingDirectory(path)) {
                throw new PluginException("Failed to change to directory: " + path);
            }
            
            // List files
            FTPFile[] files = ftpClient.listFiles();
            
            StringBuilder result = new StringBuilder();
            result.append("<files>");
            
            for (FTPFile file : files) {
                result.append("<file>");
                result.append("<name>").append(file.getName()).append("</name>");
                result.append("<size>").append(file.getSize()).append("</size>");
                result.append("<type>").append(file.isDirectory() ? "directory" : "file").append("</type>");
                result.append("</file>");
            }
            
            result.append("</files>");
            
            LOGGER.debug("FTP List Plugin - Found " + files.length + " items in " + path);
            
            return new NodeVariable(result.toString());
            
        } catch (IOException e) {
            FtpPlugin.rethrowControlFlow(e);
            LOGGER.error("FTP List Plugin - IOException", e);
            throw new RuntimeException("FTP List failed: " + e.getMessage(), e);
        } catch (Exception e) {
            FtpPlugin.rethrowControlFlow(e);
            LOGGER.error("FTP List Plugin - Unexpected error", e);
            throw new RuntimeException("FTP List failed: " + e.getMessage(), e);
        }
    }

    private String getBodyContent(DynamicScopeContext context) throws InterruptedException, PluginException {
        Variable bodyContent = executeBody(context);
        if (bodyContent == null || bodyContent instanceof EmptyVariable) {
            return "";
        }
        return bodyContent.toString();
    }
}










