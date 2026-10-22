package com.ludorooms.shared;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Properties;

/**
 * Utility for loading configuration settings from config.properties.
 * First checks working directory for an external config.properties file,
 * then falls back to classpath resources, and finally hardcoded defaults.
 */
public final class ConfigLoader {

    private static final Logger logger = LoggerFactory.getLogger(ConfigLoader.class);
    private static final Properties properties = new Properties();

    static {
        loadConfig();
    }

    private ConfigLoader() {
        // Utility class
    }

    private static void loadConfig() {
        // Try external config.properties first
        File externalFile = new File("config.properties");
        if (externalFile.exists()) {
            try (InputStream is = new FileInputStream(externalFile)) {
                properties.load(is);
                logger.info("Loaded configuration from external file: {}", externalFile.getAbsolutePath());
                return;
            } catch (Exception e) {
                logger.warn("Failed to read external config.properties: {}", e.getMessage());
            }
        }

        // Fall back to classpath config.properties
        try (InputStream is = ConfigLoader.class.getResourceAsStream("/config.properties")) {
            if (is != null) {
                properties.load(is);
                logger.info("Loaded configuration from classpath resource /config.properties");
            } else {
                logger.info("No config.properties found on classpath; using default settings");
            }
        } catch (Exception e) {
            logger.warn("Error loading classpath config.properties: {}", e.getMessage());
        }
    }

    public static String getString(String key, String defaultValue) {
        String sysProp = System.getProperty(key);
        if (sysProp != null && !sysProp.isBlank()) {
            return sysProp.trim();
        }
        return properties.getProperty(key, defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        String val = getString(key, null);
        if (val != null) {
            try {
                return Integer.parseInt(val.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid integer for key {}: {}", key, val);
            }
        }
        return defaultValue;
    }

    public static boolean getBoolean(String key, boolean defaultValue) {
        String val = properties.getProperty(key);
        if (val != null) {
            return Boolean.parseBoolean(val.trim());
        }
        return defaultValue;
    }

    public static float getFloat(String key, float defaultValue) {
        String val = properties.getProperty(key);
        if (val != null) {
            try {
                return Float.parseFloat(val.trim());
            } catch (NumberFormatException e) {
                logger.warn("Invalid float for key {}: {}", key, val);
            }
        }
        return defaultValue;
    }
}
