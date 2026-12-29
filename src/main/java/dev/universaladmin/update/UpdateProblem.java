package dev.universaladmin.update;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Why a plugin could not be checked or updated - a reason with a text in the
 * language files ({@code update.problem.*}) instead of the English sentence of
 * an exception.
 *
 * @param details what the text names: a file, a version, a plugin
 */
public record UpdateProblem(Reason reason, List<String> details) {

    /** One text per value: {@code NO_RELEASE} is {@code update.problem.no-release}. */
    public enum Reason {
        /** The repository has no published release (or does not exist). */
        NO_RELEASE,
        /** Everybody without a login shares 60 requests per hour and address. */
        LIMIT,
        /** Any other answer that is not a success. */
        STATUS,
        UNREACHABLE,
        NO_JAR,
        NO_CHECKSUM,
        WRONG_CHECKSUM,
        /** The jar is not a plugin, or another one. */
        WRONG_PLUGIN,
        NEEDS_UNIVERSALADMIN,
        NEEDS_MINECRAFT,
        NEEDS_JAVA,
        NEEDS_PLUGIN,
        OTHER
    }

    public UpdateProblem {
        Objects.requireNonNull(reason, "reason");
        details = List.copyOf(details);
    }

    static UpdateProblem of(Reason reason, String... details) {
        return new UpdateProblem(reason, List.of(details));
    }

    static UpdateProblem of(Exception error) {
        if (error instanceof UpdateException known) {
            return known.problem();
        }
        // What is left of an IOException comes from the connection; ours are all UpdateExceptions.
        return of(error instanceof IOException ? Reason.UNREACHABLE : Reason.OTHER, inLog(error));
    }

    /** What the server log says about {@code error}. A refused connection has no message, only a name. */
    static String inLog(Exception error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    /** The reason in the language {@code messages} answers in. */
    public String text(MessageService messages) {
        return messages.get(MessageKey.of("update.problem." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-')),
                details.toArray());
    }
}
