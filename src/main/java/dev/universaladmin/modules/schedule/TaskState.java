package dev.universaladmin.modules.schedule;

import java.time.Instant;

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
 * @param skipUntil     the planned time of a run staff skipped
 * @param deferredUntil the time staff moved the next run to
 * @param lastRun       when the last run began
 * @param outcome       how it went, or {@code null} if it never ran
 * @param rotation      index of the last text of an announcement with several, {@code -1} before the first
 */
public record TaskState(
        long taskId, String serverKey, String plan, Instant lastPlanned, Instant skipUntil, Instant deferredUntil,
        Instant lastRun, RunOutcome outcome, int rotation) {

    public static TaskState fresh(long taskId, String serverKey) {
        return new TaskState(taskId, serverKey, null, null, null, null, null, null, -1);
    }

    /** A run of {@code planned} begins. A run that was moved or skipped is settled with it. */
    TaskState begun(String currentPlan, Instant planned, Instant now) {
        return new TaskState(taskId, serverKey, currentPlan, planned, null, null, now, outcome, rotation);
    }

    /** A run by hand begins; the planned ones stay as they are. */
    TaskState begunByHand(Instant now) {
        return new TaskState(taskId, serverKey, plan, lastPlanned, skipUntil, deferredUntil, now, outcome, rotation);
    }

    TaskState skipped(String currentPlan, Instant planned) {
        return new TaskState(taskId, serverKey, currentPlan, currentPlan.equals(plan) ? lastPlanned : null, planned, null,
                lastRun, outcome, rotation);
    }

    TaskState deferred(String currentPlan, Instant until) {
        return new TaskState(taskId, serverKey, currentPlan, currentPlan.equals(plan) ? lastPlanned : null, null, until,
                lastRun, outcome, rotation);
    }

    TaskState withOutcome(RunOutcome newOutcome) {
        return new TaskState(taskId, serverKey, plan, lastPlanned, skipUntil, deferredUntil, lastRun, newOutcome, rotation);
    }

    TaskState withRotation(int newRotation) {
        return new TaskState(taskId, serverKey, plan, lastPlanned, skipUntil, deferredUntil, lastRun, outcome, newRotation);
    }

    /** What still counts under {@code currentPlan}: nothing about planned times if the plan was changed since. */
    TaskState under(String currentPlan) {
        return plan == null || plan.equals(currentPlan) ? this
                : new TaskState(taskId, serverKey, currentPlan, null, null, null, lastRun, outcome, rotation);
    }
}
