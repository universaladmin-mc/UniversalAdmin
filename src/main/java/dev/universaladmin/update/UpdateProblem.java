package dev.universaladmin.update;

import dev.universaladmin.config.ServerSetting;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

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
        /** Larger than anything that is expected there. */
        TOO_LARGE,
        /** The jar is not a plugin, or another one. */
        WRONG_PLUGIN,
        /** The jar says it is another version than the release it belongs to. */
        WRONG_VERSION,
        NEEDS_UNIVERSALADMIN,
        NEEDS_MINECRAFT,
        NEEDS_JAVA,
        NEEDS_PLUGIN,
        /** An extension that is downloaded already needs a newer UniversalAdmin than this one. */
        NEEDED_NEWER,
        /** {@link ServerSetting#updateFolder} is empty: the server installs no updates at all. */
        NO_UPDATE_FOLDER,
        /** Somebody put another jar of the same plugin there. */
        SECOND_JAR,
        /** A jar under the name of the installed one that is not from here, or that nobody remembers any more. */
        ALREADY_THERE,
        /** The disk is full, or the server may not write there. */
        NOT_WRITTEN,
        /** Nothing anybody expected. {@link #log} says more. */
        OTHER
    }

    public UpdateProblem {
        Objects.requireNonNull(reason, "reason");
        details = List.copyOf(details);
    }

    static UpdateProblem of(Reason reason, String... details) {
        return new UpdateProblem(reason, List.of(details));
    }

    /** Whether the file itself is the problem: downloading it again would end the same way. */
    boolean isAboutTheFile() {
        return switch (reason) {
            case TOO_LARGE, WRONG_PLUGIN, WRONG_VERSION, NEEDS_MINECRAFT, NEEDS_JAVA, NEEDS_PLUGIN -> true;
            default -> false;
        };
    }

    static UpdateProblem of(Exception error) {
        if (error instanceof UpdateException known) {
            return known.problem();
        }
        // What is left of an IOException comes from the connection; ours are all UpdateExceptions.
        return of(error instanceof IOException ? Reason.UNREACHABLE : Reason.OTHER);
    }

    /**
     * What the server log says about {@code error}: also the name of an
     * exception that is not ours, which staff do not get to see.
     */
    static String inLog(Exception error) {
        return error instanceof UpdateException ? error.getMessage()
                : error.getClass().getSimpleName() + (error.getMessage() == null ? "" : ": " + error.getMessage());
    }

    /** Warns that {@code what} went wrong - what nobody expected with its stack trace. */
    static void log(Logger logger, String what, Exception error) {
        logger.log(Level.WARNING, what + ": " + inLog(error), error instanceof IOException ? null : error);
    }

    /** {@link #text} without colours. */
    String plainText(MessageService messages) {
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(text(messages)));
    }

    /** The reason in the language {@code messages} answers in. */
    public String text(MessageService messages) {
        return messages.get(MessageKey.of("update.problem." + reason.name().toLowerCase(Locale.ROOT).replace('_', '-')),
                details.toArray());
    }
}
