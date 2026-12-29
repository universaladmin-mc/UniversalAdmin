package dev.universaladmin.modules.schedule;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Carries out what a task does. {@link ScheduleService} decides when - it
 * knows no server and is tested with a stand-in for this.
 */
public interface TaskOperations {

    /** A reason to leave out the planned run without calling it one, e.g. an announcement nobody would read. */
    Optional<RunOutcome> skipReason(TaskAction action);

    /**
     * Begins a run. Called on the main thread; must not throw for something
     * that can go wrong - that is a {@link RunOutcome.Status#FAILED failed} outcome.
     *
     * @param rotation  the text an announcement showed last, {@code -1} before the first
     * @param remaining until the planned moment: the length of the countdown, at most {@link TaskAction#lead()}
     * @param later     how a countdown ended, if it did end differently or later than the outcome said
     */
    Started start(ScheduledTask task, int rotation, Duration remaining, Consumer<RunOutcome> later);

    /**
     * @param rotation  the text that was shown now
     * @param countdown still running and can be called off, or {@code null} if the run is done with {@code outcome}
     */
    record Started(CompletableFuture<RunOutcome> outcome, int rotation, Countdown countdown) {
    }

    interface Countdown {

        /** @param movedTo the new time if the run was postponed, or {@code null} if it is called off */
        void cancel(Instant movedTo);
    }
}
