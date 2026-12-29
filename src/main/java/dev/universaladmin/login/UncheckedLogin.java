package dev.universaladmin.login;

/** What happens to a login the database gives no answer for - {@code database.when-login-check-fails}, see ADR 0033. */
public enum UncheckedLogin {
    /** Turned away with "try again in a moment". */
    REFUSE,
    /** Let in without the check. */
    ALLOW
}
