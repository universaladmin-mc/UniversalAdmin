package dev.universaladmin.schedule;

import java.time.LocalTime;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * What {@link TaskKind#start} began.
 *
 * @param outcome   how it went; may be completed on any thread. A run that has not said so after a day is
 *                  given up and counts as failed
 * @param countdown goes on after {@code outcome} and can still be called off, or {@code null}
 * @since 2.4
 */
public record TaskRun(CompletableFuture<TaskOutcome> outcome, Countdown countdown) {

    /**
     * A countdown on its way to the planned moment. How it ends is told with
     * {@link TaskStart#finished}; one that says nothing is taken for over
     * five minutes after that moment.
     */
    @FunctionalInterface
    public interface Countdown {

        /**
         * The run was skipped or postponed, or its task was changed: stop,
         * and tell the players if they were told about it. Called on the main
         * thread, once, and never after {@link TaskStart#finished}.
         *
         * @param movedTo when it happens instead, within a day - the same time as before if only other things
         *                about the task were changed; {@code null} if it does not
         */
        void cancel(LocalTime movedTo);
    }

    public TaskRun {
        Objects.requireNonNull(outcome, "outcome");
    }

    public static TaskRun of(CompletableFuture<TaskOutcome> outcome) {
        return new TaskRun(outcome, null);
    }

    public static TaskRun of(TaskOutcome outcome) {
        return of(CompletableFuture.completedFuture(outcome));
    }

    /**
     * A countdown that has begun.
     *
     * @param started what the menu says meanwhile, e.g. "countdown started, restart at 04:00"
     */
    public static TaskRun countdown(TaskOutcome started, Countdown countdown) {
        return new TaskRun(CompletableFuture.completedFuture(started), Objects.requireNonNull(countdown, "countdown"));
    }
}
