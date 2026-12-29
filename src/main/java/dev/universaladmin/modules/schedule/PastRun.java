package dev.universaladmin.modules.schedule;

import dev.universaladmin.schedule.TaskOutcome;
import java.time.Instant;
import java.util.Objects;

/**
 * A run of a task on this server, and how it went.
 *
 * @param at when it began, or was left out
 */
public record PastRun(Instant at, TaskOutcome outcome) {

    public PastRun {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(outcome, "outcome");
    }
}
