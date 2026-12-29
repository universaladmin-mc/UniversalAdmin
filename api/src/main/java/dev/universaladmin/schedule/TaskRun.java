package dev.universaladmin.schedule;

import java.time.LocalTime;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * What {@link TaskKind#start} began.
 *
 * @param outcome   how it went
 * @param countdown runs on after {@code outcome} and can still be called off, or {@code null}
 * @since 2.0
 */
public record TaskRun(CompletableFuture<TaskOutcome> outcome, Countdown countdown) {

    /** A countdown on its way to the planned moment. How it ends is told with {@link TaskStart#finished}. */
    @FunctionalInterface
    public interface Countdown {

        /**
         * Staff skipped or postponed the run: stop, and tell the players if
         * they were told about it.
         *
         * @param movedTo the new time if it was postponed, {@code null} if it is left out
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

    /** @param started what the menu says meanwhile, e.g. "countdown started, restart at 04:00" */
    public static TaskRun countdown(TaskOutcome started, Countdown countdown) {
        return new TaskRun(CompletableFuture.completedFuture(started), Objects.requireNonNull(countdown, "countdown"));
    }
}
