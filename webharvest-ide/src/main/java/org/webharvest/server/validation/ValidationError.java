package org.webharvest.server.validation;

/**
 * Describes one validation error reported for a configuration.
 */
public class ValidationError {
    private final String message;
    private final int line;
    private final String plugin;
    private final String type;
    
    /**
     * Creates a validation error with its message and source context.
     *
     * @param message human-readable explanation of the validation failure
     * @param line line number associated with the error; zero when no line number is available
     * @param plugin plugin or element name associated with the error
     * @param type machine-readable validation error category
     */
    public ValidationError(String message, int line, String plugin, String type) {
        this.message = message;
        this.line = line;
        this.plugin = plugin;
        this.type = type;
    }
    
    /**
     * Returns the human-readable explanation of this validation error.
     *
     * @return validation error message
     */
    public String getMessage() {
        return message;
    }
    
    /**
     * Returns the line number associated with this error.
     *
     * @return source line number, or zero when unavailable
     */
    public int getLine() {
        return line;
    }
    
    /**
     * Returns the plugin or element name associated with this error.
     *
     * @return plugin or element name
     */
    public String getPlugin() {
        return plugin;
    }
    
    /**
     * Returns the machine-readable category assigned to this error.
     *
     * @return validation error category
     */
    public String getType() {
        return type;
    }
}











