package dev.universaladmin.modules.schedule;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.schedule.TaskOptions;

/**
 * What staff enters about a task - the input of creating and editing one.
 * While the forms are being filled in, {@code plan} may still be missing.
 *
 * @param server the only server of a network it runs on, or {@code null} for every server
 */
public record TaskDraft(String name, String server, SchedulePlan plan, Key kind, TaskOptions options) {

    public static TaskDraft of(ScheduledTask task) {
        return new TaskDraft(task.name(), task.server(), task.plan(), task.kind(), task.options());
    }

    public TaskDraft withPlan(SchedulePlan newPlan) {
        return new TaskDraft(name, server, newPlan, kind, options);
    }
}
