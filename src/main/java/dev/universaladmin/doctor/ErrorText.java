package dev.universaladmin.doctor;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * An exception in a few words, for the server owner with its message. Not for
 * the report file: a message can hold an address, a user name or a path.
 */
final class ErrorText {

    private static final int MAX_LENGTH = 160;
    private static final int MAX_DEPTH = 20;
    /** The whole message if a class is missing. One that broke while it was set up has a sentence with the reason. */
    private static final Pattern CLASS = Pattern.compile("[\\w$]+(/[\\w$]+)*");
    /** Whose classes come with the server or with UniversalAdmin: if one is missing, a version does not fit. */
    private static final List<String> SERVER_AND_OURSELVES = List.of("dev/universaladmin/", "org/bukkit/", "io/papermc/", "net/minecraft/",
            "com/destroystokyo/paper/", "org/spigotmc/", "net/kyori/adventure/", "com/mojang/", "java/");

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
     * What the code needs and does not find: a method, a class. The message
     * of one of these is only ever its name, so it may be in the report.
     */
    static Optional<LinkageError> notFound(Throwable error) {
        Throwable cause = error;
        for (int depth = 0; depth < MAX_DEPTH && cause != null; depth++, cause = cause.getCause()) {
            if (cause instanceof IncompatibleClassChangeError || cause instanceof UnsupportedClassVersionError
                    || cause instanceof NoClassDefFoundError && CLASS.matcher(String.valueOf(cause.getMessage())).matches()) {
                return Optional.of((LinkageError) cause);
            }
        }
        return Optional.empty();
    }

    /**
     * The missing class if it is neither ours nor the server's, e.g.
     * {@code net.milkbowl.vault.economy.Economy}: then no version is wrong,
     * but another plugin is not there.
     */
    static Optional<String> foreignClass(LinkageError notFound) {
        return Optional.of(notFound).filter(NoClassDefFoundError.class::isInstance).map(Throwable::getMessage)
                .filter(name -> SERVER_AND_OURSELVES.stream().noneMatch(name::startsWith))
                .map(name -> name.replace('/', '.'));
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
