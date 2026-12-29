package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.concurrent.CompletableFuture;

/**
 * What a running task gets from the server
 * ({@link dev.universaladmin.schedule.TaskStart}). {@link ScheduleService}
 * itself knows no server and is tested with a stand-in for this.
 */
public interface TaskHost {

    /** Runs an action as the plugin itself. */
    <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input);

    /** Tells staff what is coming at {@code at}, with buttons to skip or postpone it - {@code run}, no later one. */
    void tellStaff(ScheduledTask task, Instant run, LocalTime at, Duration remaining);

    /** Tells staff, on every server of a network, that a run failed. */
    void tellFailure(ScheduledTask task, TaskOutcome outcome);
}
