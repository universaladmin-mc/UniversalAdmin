package dev.universaladmin.doctor;

import java.sql.SQLException;
import java.util.Optional;

/**
 * An exception in a few words, for the server owner with its message. Not for
 * the report file: a message can hold an address, a user name or a path.
 */
final class ErrorText {

    private static final int MAX_LENGTH = 160;
    private static final int MAX_DEPTH = 20;

    private ErrorText() {
    }

    /** What really happened is the innermost cause. */
    static Throwable cause(Throwable error) {
        Throwable cause = error;
        for (int depth = 0; depth < MAX_DEPTH && cause.getCause() != null && cause.getCause() != cause; depth++) {
            cause = cause.getCause();
        }
        return cause;
    }

    /**
     * The class or method that is missing because a plugin was built for
     * another version. The message of one of these is only ever its name - unlike
     * that of a class that broke while it was set up, which quotes the reason.
     */
    static Optional<LinkageError> otherVersion(Throwable error) {
        Throwable cause = error;
        for (int depth = 0; depth < MAX_DEPTH && cause != null; depth++, cause = cause.getCause()) {
            if (cause instanceof IncompatibleClassChangeError || cause instanceof UnsupportedClassVersionError
                    || cause instanceof NoClassDefFoundError && !(cause.getCause() instanceof ExceptionInInitializerError)) {
                return Optional.of((LinkageError) cause);
            }
        }
        return Optional.empty();
    }

    static PrivateText of(Throwable error) {
        Throwable cause = cause(error);
        String kind = kind(cause);
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return new PrivateText(kind, kind);
        }
        String line = message.strip().lines().findFirst().orElse("");
        return new PrivateText(kind + ": " + (line.length() > MAX_LENGTH ? line.substring(0, MAX_LENGTH) + "..." : line), kind);
    }

    /** The class, and the numbers a database gives its errors. */
    private static String kind(Throwable cause) {
        String name = cause.getClass().getSimpleName();
        return cause instanceof SQLException sql ? name + " " + sql.getSQLState() + "/" + sql.getErrorCode() : name;
    }
}
