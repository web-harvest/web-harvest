package org.webharvest.server.manager;

/**
 * Represents a single log entry with timestamp and level.
 * 
 * <p>Used to store execution logs per job for later retrieval.</p>
 * 
 * @author Robert Bala
 * @since 2.2.0
 */
public class LogEntry {
    
    private final long timestamp;
    private final String level;
    private final String message;
    
    /**
     * Creates a log entry timestamped with the current system time.
     *
     * @param level severity label for the entry
     * @param message log message text
     */
    public LogEntry(String level, String message) {
        this.timestamp = System.currentTimeMillis();
        this.level = level;
        this.message = message;
    }
    
    /**
     * Creates a log entry with an explicit timestamp.
     *
     * @param timestamp entry timestamp in epoch milliseconds
     * @param level severity label for the entry
     * @param message log message text
     */
    public LogEntry(long timestamp, String level, String message) {
        this.timestamp = timestamp;
        this.level = level;
        this.message = message;
    }
    
    /**
     * Returns the timestamp associated with this entry.
     *
     * @return timestamp in epoch milliseconds
     */
    public long getTimestamp() {
        return timestamp;
    }
    
    /**
     * Returns the severity label associated with this entry.
     *
     * @return log severity label
     */
    public String getLevel() {
        return level;
    }
    
    /**
     * Returns the message text stored in this entry.
     *
     * @return log message text
     */
    public String getMessage() {
        return message;
    }
    
    /**
     * Converts this entry to the JSON object sent over the execution WebSocket.
     *
     * @return JSON representation containing type, level, message and timestamp
     */
    public String toJson() {
        return String.format(
            "{\"type\":\"log\",\"level\":\"%s\",\"message\":\"%s\",\"timestamp\":%d}",
            level, 
            escapeJson(message), 
            timestamp
        );
    }
    
    private String escapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\", "\\\\")
                  .replace("\"", "\\\"")
                  .replace("\n", "\\n")
                  .replace("\r", "\\r")
                  .replace("\t", "\\t");
    }
    
    /**
     * Returns a concise human-readable representation of this log entry.
     *
     * @return formatted timestamp, severity and message
     */
    @Override
    public String toString() {
        return String.format("[%s] %s: %s", 
            new java.text.SimpleDateFormat("HH:mm:ss.SSS").format(new java.util.Date(timestamp)),
            level, 
            message);
    }
}






