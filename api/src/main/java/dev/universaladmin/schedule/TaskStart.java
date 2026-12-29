package dev.universaladmin.schedule;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import java.time.Duration;
import java.time.LocalTime;
import java.util.concurrent.CompletableFuture;

/**
 * One run of a task, handed to {@link TaskKind#start}. May be kept until the
 * run is over, and used on any thread.
 *
 * @since 2.4
 */
public interface TaskStart {

    /** The name staff gave the task. */
    String taskName();

    TaskOptions options();

    /**
     * How long until it should happen: {@link TaskKind#lead} as a rule -
     * also if staff started it by hand -, less if the server was started in
     * the middle of it, and zero for a kind without a lead.
     */
    Duration remaining();

    /** When it should happen: now and {@link #remaining}, to the minute, in the time zone of the schedule. */
    LocalTime at();

    /** Whether its time has come, and not somebody clicked on "Run now" - who reads the outcome as the answer to that. */
    boolean planned();

    /**
     * Runs an action as UniversalAdmin itself: with its checks and its
     * audit entry, but without a permission - who may plan it was checked
     * ({@link TaskKind#permissions}). An action against a player is refused
     * if an {@link dev.universaladmin.action.ActionGuard} protects them, as
     * it does for staff with a rank ({@link dev.universaladmin.action.ActorType#AUTOMATIC}).
     */
    <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input);

    /** The number the last run on this server left with {@link #remember}, e.g. which text was shown; {@code -1} before the first. */
    int memory();

    /** Keeps a number for the next run of this task on this server, also across restarts. */
    void remember(int value);

    /**
     * During a countdown: tells staff who may manage the schedule what is
     * coming, with buttons to skip or postpone it.
     */
    void tellStaff(Duration remaining);

    /**
     * During a countdown: what the menu says about this run from now on,
     * instead of what it began with. It goes on.
     */
    void update(TaskOutcome outcome);

    /**
     * A {@link TaskRun.Countdown countdown} came to its end, or something
     * else than the schedule called it off. Only the first call counts, and
     * none after the countdown was {@link TaskRun.Countdown#cancel cancelled};
     * a run without a countdown says how it went with {@link TaskRun#outcome}.
     */
    void finished(TaskOutcome outcome);
}
