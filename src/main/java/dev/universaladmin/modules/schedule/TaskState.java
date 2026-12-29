package dev.universaladmin.modules.schedule;

import dev.universaladmin.schedule.TaskOutcome;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * What one server knows about a task: every server of a network runs a
 * network-wide task itself and keeps its own state, so each of them runs it
 * exactly once.
 *
 * @param serverKey     {@link dev.universaladmin.network.ScopeKeys#server}
 * @param plan          the plan {@code lastPlanned} belongs to ({@link SchedulePlan#encode}); after the plan
 *                      was changed the old run says nothing about the new times
 * @param lastPlanned   the planned time of the last run - stored before it begins, so a restart in the
 *                      middle of a countdown does not repeat it
 * @param skipUntil     the planned time of the last run staff skipped; that of a one-time task settles it for good
 * @param deferredUntil the time staff moved the next run to
 * @param lastRun       when the last run began
 * @param outcome       how it went, or {@code null} if it never ran
 * @param runs          the last runs and how they went, the newest first
 * @param memory        the number the kind of the task keeps from run to run, e.g. which text was shown; {@code -1} before the first
 */
public record TaskState(
        long taskId, String serverKey, String plan, Instant lastPlanned, Instant skipUntil, Instant deferredUntil,
        Instant lastRun, TaskOutcome outcome, List<PastRun> runs, int memory) {

    /** What the page of a task shows. */
    static final int MAX_RUNS = 10;

    public TaskState {
        runs = List.copyOf(runs);
    }

    public static TaskState fresh(long taskId, String serverKey) {
        return new TaskState(taskId, serverKey, null, null, null, null, null, null, List.of(), -1);
    }

    /** A run of {@code planned} begins. A run that was moved or skipped is settled with it. */
    TaskState begun(String currentPlan, Instant planned, Instant now) {
        return new TaskState(taskId, serverKey, currentPlan, planned, null, null, now, outcome, runs, memory);
    }

    /** The run planned for {@code planned} will not take place: missed, or another one took its place. */
    TaskState settled(String currentPlan, Instant planned) {
        return new TaskState(taskId, serverKey, currentPlan, planned, skipUntil, null, lastRun, outcome, runs, memory);
    }

    /** Which runs are done, skipped and moved as in {@code before}: the one that began since then is due again. */
    TaskState plannedAs(TaskState before) {
        return new TaskState(taskId, serverKey, before.plan, before.lastPlanned, before.skipUntil, before.deferredUntil,
                lastRun, outcome, runs, memory);
    }

    /** The same server under another name. */
    TaskState on(String newServerKey) {
        return new TaskState(taskId, newServerKey, plan, lastPlanned, skipUntil, deferredUntil, lastRun, outcome, runs, memory);
    }

    /** Whether this one knows of a later run than {@code other}. */
    boolean isNewerThan(TaskState other) {
        return lastRun != null && (other.lastRun == null || lastRun.isAfter(other.lastRun));
    }

    /** A run by hand begins; the planned ones stay as they are. */
    TaskState begunByHand(Instant now) {
        return new TaskState(taskId, serverKey, plan, lastPlanned, skipUntil, deferredUntil, now, outcome, runs, memory);
    }

    TaskState skipped(String currentPlan, Instant planned) {
        return new TaskState(taskId, serverKey, currentPlan, currentPlan.equals(plan) ? lastPlanned : null, planned, null,
                lastRun, outcome, runs, memory);
    }

    TaskState deferred(String currentPlan, Instant until) {
        boolean same = currentPlan.equals(plan);
        return new TaskState(taskId, serverKey, currentPlan, same ? lastPlanned : null, same ? skipUntil : null, until,
                lastRun, outcome, runs, memory);
    }

    /** How the run that began at {@link #lastRun} went; what was said about it before - "the countdown has begun" - is replaced. */
    TaskState withOutcome(TaskOutcome newOutcome) {
        return lastRun == null ? withOutcome(newOutcome, runs) : withOutcome(newOutcome, lastRun);
    }

    /** The same for one that was to begin at {@code at}. */
    TaskState withOutcome(TaskOutcome newOutcome, Instant at) {
        return withOutcome(newOutcome, and(runs, new PastRun(at, newOutcome)));
    }

    /** A run was left out at {@code at}. For the same reason as the one before - nobody online - both are one line. */
    TaskState leftOut(TaskOutcome why, Instant at) {
        boolean again = !runs.isEmpty() && runs.getFirst().outcome().equals(why);
        return withOutcome(why, and(again ? runs.subList(1, runs.size()) : runs, new PastRun(at, why)));
    }

    private TaskState withOutcome(TaskOutcome newOutcome, List<PastRun> newRuns) {
        return new TaskState(taskId, serverKey, plan, lastPlanned, skipUntil, deferredUntil, lastRun, newOutcome, newRuns, memory);
    }

    private static List<PastRun> and(List<PastRun> before, PastRun run) {
        return Stream.concat(Stream.of(run), before.stream().filter(other -> !other.at().equals(run.at())))
                .sorted(Comparator.comparing(PastRun::at).reversed()).limit(MAX_RUNS).toList();
    }

    TaskState remembering(int value) {
        return new TaskState(taskId, serverKey, plan, lastPlanned, skipUntil, deferredUntil, lastRun, outcome, runs, value);
    }

    /** What still counts under {@code currentPlan}: nothing about planned times if the plan was changed since. */
    TaskState under(String currentPlan) {
        return plan == null || plan.equals(currentPlan) ? this
                : new TaskState(taskId, serverKey, currentPlan, null, null, null, lastRun, outcome, runs, memory);
    }
}
