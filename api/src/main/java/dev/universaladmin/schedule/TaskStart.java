package dev.universaladmin.schedule;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import java.time.Duration;
import java.time.LocalTime;
import java.util.concurrent.CompletableFuture;

/**
 * One run of a task, handed to {@link TaskKind#start}.
 *
 * @since 2.4
 */
public interface TaskStart {

    /** The name staff gave the task. */
    String taskName();

    TaskOptions options();

    /** Until the planned moment: at most {@link TaskKind#lead}, less if the server started in the middle of it. */
    Duration remaining();

    /** The planned moment, to the minute. */
    LocalTime at();

    /**
     * Runs an action as UniversalAdmin itself: with its checks and its
     * audit entry, but without a permission - who may plan it was checked
     * ({@link TaskKind#permissions}).
     */
    <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input);

    /** The number the last run on this server left with {@link #remember}, e.g. which text was shown; {@code -1} before the first. */
    int memory();

    void remember(int value);

    /**
     * During a countdown: tells staff who may manage the schedule what is
     * coming, with buttons to skip or postpone it.
     */
    void tellStaff(Duration remaining);

    /** A {@link TaskRun.Countdown countdown} came to its end, or something else called it off. */
    void finished(TaskOutcome outcome);
}
