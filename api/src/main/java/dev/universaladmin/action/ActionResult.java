package dev.universaladmin.action;

import dev.universaladmin.localization.MessageKey;
import java.util.List;
import java.util.Map;

/**
 * Outcome of an {@link Action}. A sealed type instead of exceptions or
 * {@code null} so every frontend (GUI, command, web API) is forced to handle
 * failure explicitly and can render {@link Failure#reason()} to the user
 * without knowing anything about the action's internals.
 *
 * <p>{@code messageKey}/{@code messageArgs} let a failure be rendered through
 * {@link dev.universaladmin.localization.MessageService} like any other
 * user-facing text (see {@code GetPlayerProfileAction}
 * for an example); {@code message} remains available for a plain, non-localized
 * detail (logs, debugging, or a frontend that has no better key to show).
 * {@code metadata} is a small, action-defined bag for anything else worth
 * carrying alongside the result (e.g. an affected-count a GUI wants to
 * display) without inventing a new result type per action.
 *
 * <p>A success can describe what it did the same way - "Spawn of world set
 * to 120, 64, -30" instead of a bare "Done." - via
 * {@link #success(Object, MessageKey, Object...)}. Commands and GUI pages
 * show that text (see {@link dev.universaladmin.localization.ResultMessages}),
 * so every frontend reports the same, precise outcome.
 */
public sealed interface ActionResult<R> {

    /**
     * @param messageKey  what the action did, for the user - {@code null} if the action has nothing better than the frontend's default
     * @param messageArgs arguments for {@code messageKey}; never {@code null} elements
     */
    record Success<R>(R value, Map<String, Object> metadata, MessageKey messageKey, List<Object> messageArgs)
            implements ActionResult<R> {
        public Success {
            metadata = Map.copyOf(metadata);
            messageArgs = List.copyOf(messageArgs);
        }

        public Success(R value, Map<String, Object> metadata) {
            this(value, metadata, null, List.of());
        }
    }

    record Failure<R>(FailureReason reason, String message, MessageKey messageKey, List<Object> messageArgs, Map<String, Object> metadata)
            implements ActionResult<R> {
        public Failure {
            messageArgs = List.copyOf(messageArgs);
            metadata = Map.copyOf(metadata);
        }
    }

    static <R> ActionResult<R> success(R value) {
        return new Success<>(value, Map.of());
    }

    static <R> ActionResult<R> success(R value, Map<String, Object> metadata) {
        return new Success<>(value, metadata);
    }

    /** A success that tells the user exactly what happened - see the class documentation. */
    static <R> ActionResult<R> success(R value, MessageKey messageKey, Object... args) {
        return new Success<>(value, Map.of(), messageKey, List.of(args));
    }

    static <R> ActionResult<R> failure(FailureReason reason, String message) {
        return new Failure<>(reason, message, null, List.of(), Map.of());
    }

    static <R> ActionResult<R> failure(FailureReason reason, MessageKey messageKey, Object... args) {
        return new Failure<>(reason, null, messageKey, List.of(args), Map.of());
    }

    static <R> ActionResult<R> failure(
            FailureReason reason, String message, MessageKey messageKey, Map<String, Object> metadata, Object... args) {
        return new Failure<>(reason, message, messageKey, List.of(args), metadata);
    }

    /**
     * Something failed that nobody could foresee, a database for example. The
     * user only reads that the details are in the server log; there it is
     * {@code error} with the innermost cause, which says what really happened
     * ("[SQLITE_FULL] database or disk is full").
     *
     * @since 2.1
     */
    static <R> ActionResult<R> internalError(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = String.valueOf(error.getMessage());
        return failure(FailureReason.INTERNAL_ERROR,
                cause == error || message.contains(String.valueOf(cause.getMessage())) ? message : message + " - " + cause);
    }

    /** Broad categories a frontend can use to decide how to present a failure. */
    enum FailureReason {
        VALIDATION,
        NOT_FOUND,
        NOT_PERMITTED,
        CONFLICT,
        FEATURE_DISABLED,
        INTERNAL_ERROR
    }
}
