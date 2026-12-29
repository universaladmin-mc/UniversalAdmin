package dev.universaladmin.modules.schedule;

import java.time.Instant;

/**
 * A task as this server sees it right now, for menus and commands.
 *
 * @param here      whether this server runs it
 * @param next      when it is due next, or {@code null}: switched off, on another server, or over
 * @param postponed whether staff moved the next run to {@code next}
 * @param dueAt     while its countdown runs: when it will happen, otherwise {@code null}
 */
public record TaskView(ScheduledTask task, TaskState state, boolean here, Instant next, boolean postponed, Instant dueAt) {

    public boolean countingDown() {
        return dueAt != null;
    }

    /** A one-time task that has had its time. */
    public boolean over() {
        return here && task.enabled() && next == null && dueAt == null;
    }
}
