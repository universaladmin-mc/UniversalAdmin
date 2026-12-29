package dev.universaladmin.modules.schedule;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * How a run went, as a text key with its values instead of a finished
 * sentence - it is stored, and read later by staff in their own language.
 *
 * @param args values of the text; one that starts with {@code text:} is itself a text from the language files
 */
public record RunOutcome(Status status, String key, List<String> args) {

    public enum Status {
        /** Done - or, for a countdown, on its way. */
        DONE,
        /** Nothing to do this time, e.g. an announcement with nobody online. */
        SKIPPED,
        FAILED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final Gson GSON = new Gson();
    private static final String TEXT = "text:";

    public RunOutcome {
        args = List.copyOf(args);
    }

    public static RunOutcome done(String key, Object... args) {
        return new RunOutcome(Status.DONE, key, strings(args));
    }

    public static RunOutcome skipped(String key, Object... args) {
        return new RunOutcome(Status.SKIPPED, key, strings(args));
    }

    public static RunOutcome failed(String key, Object... args) {
        return new RunOutcome(Status.FAILED, key, strings(args));
    }

    /** Why another module's action failed - in its own words. */
    static RunOutcome failed(ActionResult.Failure<?> failure) {
        if (failure.messageKey() != null) {
            return new RunOutcome(Status.FAILED, failure.messageKey().value(), strings(failure.messageArgs().toArray()));
        }
        return failure.message() == null || failure.message().isBlank()
                ? failed("schedule.result.error") : failed("schedule.result.failed-with", failure.message());
    }

    public MessageKey messageKey() {
        return MessageKey.of(key);
    }

    public Object[] messageArgs() {
        return args.stream().map(arg -> arg.startsWith(TEXT) ? MessageKey.of(arg.substring(TEXT.length())) : arg).toArray();
    }

    /** In the reader's language ({@link dev.universaladmin.localization.LocaleScope}). */
    public String text(MessageService messages) {
        return messages.has(messageKey()) ? messages.get(messageKey(), messageArgs()) : key;
    }

    public String encode() {
        return GSON.toJson(new Stored(key, args));
    }

    /** @throws IllegalArgumentException if {@code text} was not written by {@link #encode} */
    public static RunOutcome decode(Status status, String text) {
        try {
            Stored stored = GSON.fromJson(text, Stored.class);
            return new RunOutcome(status, stored.key(), stored.args() == null ? List.of() : stored.args());
        } catch (JsonParseException | NullPointerException e) {
            throw new IllegalArgumentException("Not an outcome: " + text, e);
        }
    }

    private static List<String> strings(Object[] args) {
        return Arrays.stream(args).map(arg -> arg instanceof MessageKey key ? TEXT + key.value() : String.valueOf(arg)).toList();
    }

    private record Stored(String key, List<String> args) {
    }
}
