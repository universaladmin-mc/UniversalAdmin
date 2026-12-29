package dev.universaladmin.schedule;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * How a run went - as a text key with its values instead of a finished
 * sentence, because it is stored, and read later by staff in their own
 * language. The text is a few words without a colour: "3 world(s) changed".
 *
 * @since 2.4
 */
public record TaskOutcome(Status status, MessageKey key, List<String> args) {

    public enum Status {
        /** Done - or, for a countdown, on its way. */
        DONE,
        /** Nothing to do this time. */
        SKIPPED,
        FAILED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public TaskOutcome {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(key, "key");
        args = List.copyOf(args);
    }

    public static TaskOutcome done(MessageKey key, Object... args) {
        return new TaskOutcome(Status.DONE, key, strings(args));
    }

    public static TaskOutcome skipped(MessageKey key, Object... args) {
        return new TaskOutcome(Status.SKIPPED, key, strings(args));
    }

    public static TaskOutcome failed(MessageKey key, Object... args) {
        return new TaskOutcome(Status.FAILED, key, strings(args));
    }

    /** The outcome of an action: {@code done} says what a success means, a failure keeps the action's own words. */
    public static <R> TaskOutcome from(ActionResult<R> result, Function<R, TaskOutcome> done) {
        return switch (result) {
            case ActionResult.Success<R> success -> done.apply(success.value());
            case ActionResult.Failure<R> failure when failure.messageKey() != null ->
                    failed(failure.messageKey(), failure.messageArgs().toArray());
            case ActionResult.Failure<R> failure when failure.message() != null && !failure.message().isBlank() ->
                    failed(MessageKey.of("schedule.result.failed-with"), failure.message());
            case ActionResult.Failure<R> ignored -> failed(MessageKey.of("schedule.result.error"));
        };
    }

    /** In the reader's language, with its colours if it has any; the bare key if its text is gone with the extension it came from. */
    public String text(MessageService messages) {
        return messages.has(key) ? messages.get(key, args.toArray()) : key.value();
    }

    private static List<String> strings(Object[] args) {
        return Arrays.stream(args).map(String::valueOf).toList();
    }
}
