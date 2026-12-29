package dev.universaladmin.health;

/**
 * How a {@link HealthCheck} went, best first.
 *
 * @since 2.5
 */
public enum HealthStatus {
    /** All is well. */
    OK,
    /** It works, but the server owner should know about it. */
    WARN,
    /** Something does not work. */
    FAIL
}
