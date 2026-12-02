package org.webharvest.server.manager;

/**
 * Execution request containing configuration and metadata.
 */
public class ExecutionRequest {
    
    private final String executionId;
    private final String configName;
    private final String configXml;
    
    /**
     * Creates a request containing the execution identifier and configuration payload.
     *
     * @param executionId unique identifier assigned to the execution
     * @param configName display name of the configuration
     * @param configXml XML configuration to execute
     */
    public ExecutionRequest(String executionId, String configName, String configXml) {
        this.executionId = executionId;
        this.configName = configName;
        this.configXml = configXml;
    }
    
    /**
     * Returns the identifier assigned to this execution request.
     *
     * @return execution identifier
     */
    public String getExecutionId() {
        return executionId;
    }
    
    /**
     * Returns the display name of the requested configuration.
     *
     * @return configuration name
     */
    public String getConfigName() {
        return configName;
    }
    
    /**
     * Returns the XML payload to be executed.
     *
     * @return configuration XML
     */
    public String getConfigXml() {
        return configXml;
    }
}

