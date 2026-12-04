/*
 * Copyright (c) 2006-2025 the original author or authors.
 */

package org.webharvest.settings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

/**
 * Unified settings for WebHarvest CLI and GUI/IDE.
 * 
 * <h2>Bug #39: Synchronize CLI Arguments and GUI Settings (v2.2.0)</h2>
 * <p>
 * This class provides a unified configuration system that can be used by both
 * CLI and GUI/IDE, eliminating the need to configure settings separately.
 * </p>
 * 
 * <h3>Settings File Locations (in order of priority):</h3>
 * <ol>
 *   <li>System property: {@code -Dwebharvest.settings=path/to/settings.properties}</li>
 *   <li>User home: {@code ~/.webharvest/webharvest.properties}</li>
 *   <li>Current directory: {@code ./webharvest.properties}</li>
 * </ol>
 * 
 * <h3>Usage Example (CLI):</h3>
 * <pre>{@code
 * // Load default settings (from file if exists)
 * WebHarvestSettings settings = WebHarvestSettings.loadDefault();
 * 
 * // Override with CLI arguments
 * settings.setWorkDir("/custom/workdir");
 * settings.setDebug(true);
 * 
 * // Use settings
 * String workDir = settings.getWorkDir();
 * }</pre>
 * 
 * <h3>Settings File Format:</h3>
 * <pre>
 * # ~/.webharvest/webharvest.properties
 * workdir=/projects/scraping
 * debug=true
 * loglevel=DEBUG
 * proxyhost=proxy.company.com
 * proxyport=8080
 * proxyuser=username
 * proxypassword=password
 * </pre>
 * 
 * @author Robert Bala
 * @since 2.2.0 (Bug #39)
 */
public class WebHarvestSettings {
    
    private static final Logger LOG = LoggerFactory.getLogger(WebHarvestSettings.class);
    
    /**
     * System property for custom settings file location.
     */
    public static final String SETTINGS_FILE_PROPERTY = "webharvest.settings";
    
    /**
     * Default settings file name.
     */
    public static final String DEFAULT_SETTINGS_FILE = "webharvest.properties";
    
    private final Properties properties;
    
    /**
     * Creates empty settings with defaults.
     */
    public WebHarvestSettings() {
        this.properties = new Properties();
        setDefaults();
    }
    
    /**
     * Creates settings from properties.
     *
     * @param properties the properties to use
     */
    public WebHarvestSettings(Properties properties) {
        this.properties = new Properties();
        this.properties.putAll(properties);
        setDefaults();
    }
    
    /**
     * Loads settings from default location.
     * 
     * @return settings instance
     */
    public static WebHarvestSettings loadDefault() {
        // 1. Check system property
        String customPath = System.getProperty(SETTINGS_FILE_PROPERTY);
        if (customPath != null) {
            File customFile = new File(customPath);
            if (customFile.exists()) {
                try {
                    return fromFile(customFile);
                } catch (IOException e) {
                    LOG.warn("Failed to load settings from: {}", customPath, e);
                }
            }
        }
        
        // 2. Check user home
        String userHome = System.getProperty("user.home");
        File userHomeFile = new File(userHome, ".webharvest/" + DEFAULT_SETTINGS_FILE);
        if (userHomeFile.exists()) {
            try {
                return fromFile(userHomeFile);
            } catch (IOException e) {
                LOG.warn("Failed to load settings from: {}", userHomeFile, e);
            }
        }
        
        // 3. Check current directory
        File currentDirFile = new File(DEFAULT_SETTINGS_FILE);
        if (currentDirFile.exists()) {
            try {
                return fromFile(currentDirFile);
            } catch (IOException e) {
                LOG.warn("Failed to load settings from: {}", currentDirFile, e);
            }
        }
        
        // 4. Return default settings
        LOG.info("No settings file found, using defaults");
        return new WebHarvestSettings();
    }
    
    /**
     * Loads settings from specific file.
     * 
     * @param file the settings file
     * @return settings instance
     * @throws IOException if file cannot be read
     */
    public static WebHarvestSettings fromFile(File file) throws IOException {
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(file)) {
            props.load(fis);
        }
        LOG.info("Loaded settings from: {}", file.getAbsolutePath());
        return new WebHarvestSettings(props);
    }
    
    /**
     * Saves settings to file.
     * 
     * @param file the target file
     * @throws IOException if file cannot be written
     */
    public void save(File file) throws IOException {
        file.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(file)) {
            properties.store(fos, "WebHarvest Settings");
        }
        LOG.info("Saved settings to: {}", file.getAbsolutePath());
    }
    
    private void setDefaults() {
        // Set default values if not present
        if (!properties.containsKey("workdir")) {
            properties.setProperty("workdir", ".");
        }
        if (!properties.containsKey("debug")) {
            properties.setProperty("debug", "false");
        }
    }
    
    // Getters
    
    /**
     * Returns the configured working directory.
     *
     * @return working directory; defaults to {@code .}
     */
    public String getWorkDir() {
        return properties.getProperty("workdir");
    }
    
    /**
     * Returns whether debug logging is enabled.
     *
     * @return parsed debug flag; defaults to {@code false}
     */
    public Boolean getDebug() {
        String value = properties.getProperty("debug");
        return value != null ? Boolean.parseBoolean(value) : null;
    }
    
    /**
     * Returns the configured logging level.
     *
     * @return logging level, or {@code null} when unset
     */
    public String getLogLevel() {
        return properties.getProperty("loglevel");
    }
    
    /**
     * Returns the path to the logging properties file.
     *
     * @return logging properties file path, or {@code null} when unset
     */
    public String getLogPropsFile() {
        return properties.getProperty("logpropsfile");
    }
    
    /**
     * Returns the configured HTTP proxy host.
     *
     * @return proxy host, or {@code null} when unset
     */
    public String getProxyHost() {
        return properties.getProperty("proxyhost");
    }
    
    /**
     * Returns the configured HTTP proxy port.
     *
     * @return proxy port, or {@code null} when unset
     * @throws NumberFormatException if the configured value is not a valid integer
     */
    public Integer getProxyPort() {
        String value = properties.getProperty("proxyport");
        return value != null ? Integer.parseInt(value) : null;
    }
    
    /**
     * Returns the configured HTTP proxy user name.
     *
     * @return proxy user name, or {@code null} when unset
     */
    public String getProxyUser() {
        return properties.getProperty("proxyuser");
    }
    
    /**
     * Returns the configured HTTP proxy password.
     *
     * @return proxy password, or {@code null} when unset
     */
    public String getProxyPassword() {
        return properties.getProperty("proxypassword");
    }
    
    /**
     * Returns the configured NT proxy host.
     *
     * @return NT proxy host, or {@code null} when unset
     */
    public String getProxyNtHost() {
        return properties.getProperty("proxynthost");
    }
    
    /**
     * Returns the configured NT proxy domain.
     *
     * @return NT proxy domain, or {@code null} when unset
     */
    public String getProxyNtDomain() {
        return properties.getProperty("proxyntdomain");
    }
    
    /**
     * Returns the configured database driver setting.
     *
     * @return database driver setting, or {@code null} when unset
     */
    public String getDbDrivers() {
        return properties.getProperty("dbdrivers");
    }
    
    /**
     * Returns the configured plugin setting.
     *
     * @return plugin setting, or {@code null} when unset
     */
    public String getPlugins() {
        return properties.getProperty("plugins");
    }
    
    // Setters
    
    /**
     * Sets the working directory property.
     *
     * @param workDir working directory to store
     * @throws NullPointerException if {@code workDir} is {@code null}
     */
    public void setWorkDir(String workDir) {
        properties.setProperty("workdir", workDir);
    }
    
    /**
     * Sets the debug property using the supplied Boolean value.
     *
     * <p>A {@code null} value is stored as the literal string {@code "null"};
     * {@link #getDebug()} subsequently interprets that value as {@code false}.</p>
     *
     * @param debug whether debug logging is enabled
     */
    public void setDebug(Boolean debug) {
        properties.setProperty("debug", String.valueOf(debug));
    }
    
    /**
     * Sets the logging level when a non-null value is supplied.
     *
     * @param logLevel logging level; {@code null} leaves the current value unchanged
     */
    public void setLogLevel(String logLevel) {
        if (logLevel != null) {
            properties.setProperty("loglevel", logLevel);
        }
    }
    
    /**
     * Sets the logging properties file when a non-null value is supplied.
     *
     * @param logPropsFile logging properties file path; {@code null} leaves the current value unchanged
     */
    public void setLogPropsFile(String logPropsFile) {
        if (logPropsFile != null) {
            properties.setProperty("logpropsfile", logPropsFile);
        }
    }
    
    /**
     * Sets the proxy host when a non-null value is supplied.
     *
     * @param proxyHost proxy host; {@code null} leaves the current value unchanged
     */
    public void setProxyHost(String proxyHost) {
        if (proxyHost != null) {
            properties.setProperty("proxyhost", proxyHost);
        }
    }
    
    /**
     * Sets the proxy port when a non-null value is supplied.
     *
     * @param proxyPort proxy port; {@code null} leaves the current value unchanged
     */
    public void setProxyPort(Integer proxyPort) {
        if (proxyPort != null) {
            properties.setProperty("proxyport", String.valueOf(proxyPort));
        }
    }
    
    /**
     * Sets the proxy user when a non-null value is supplied.
     *
     * @param proxyUser proxy user name; {@code null} leaves the current value unchanged
     */
    public void setProxyUser(String proxyUser) {
        if (proxyUser != null) {
            properties.setProperty("proxyuser", proxyUser);
        }
    }
    
    /**
     * Sets the proxy password when a non-null value is supplied.
     *
     * @param proxyPassword proxy password; {@code null} leaves the current value unchanged
     */
    public void setProxyPassword(String proxyPassword) {
        if (proxyPassword != null) {
            properties.setProperty("proxypassword", proxyPassword);
        }
    }
    
    /**
     * Sets the NT proxy host when a non-null value is supplied.
     *
     * @param proxyNtHost NT proxy host; {@code null} leaves the current value unchanged
     */
    public void setProxyNtHost(String proxyNtHost) {
        if (proxyNtHost != null) {
            properties.setProperty("proxynthost", proxyNtHost);
        }
    }
    
    /**
     * Sets the NT proxy domain when a non-null value is supplied.
     *
     * @param proxyNtDomain NT proxy domain; {@code null} leaves the current value unchanged
     */
    public void setProxyNtDomain(String proxyNtDomain) {
        if (proxyNtDomain != null) {
            properties.setProperty("proxyntdomain", proxyNtDomain);
        }
    }
    
    /**
     * Sets the database driver property when a non-null value is supplied.
     *
     * @param dbDrivers database driver setting; {@code null} leaves the current value unchanged
     */
    public void setDbDrivers(String dbDrivers) {
        if (dbDrivers != null) {
            properties.setProperty("dbdrivers", dbDrivers);
        }
    }
    
    /**
     * Sets the plugin property when a non-null value is supplied.
     *
     * @param plugins plugin setting; {@code null} leaves the current value unchanged
     */
    public void setPlugins(String plugins) {
        if (plugins != null) {
            properties.setProperty("plugins", plugins);
        }
    }
    
    /**
     * Gets all properties.
     * 
     * @return the properties
     */
    public Properties getProperties() {
        return (Properties) properties.clone();
    }
}

