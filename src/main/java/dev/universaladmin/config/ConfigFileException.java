package dev.universaladmin.config;

/**
 * {@code config.yml} could not be read or written. The message names the
 * file and, for a YAML mistake, the line - it is shown to whoever ran
 * {@code /admin reload} or changed a setting.
 */
public final class ConfigFileException extends RuntimeException {

    public ConfigFileException(String message, Throwable cause) {
        super(message, cause);
    }

    public ConfigFileException(String message) {
        super(message);
    }
}
