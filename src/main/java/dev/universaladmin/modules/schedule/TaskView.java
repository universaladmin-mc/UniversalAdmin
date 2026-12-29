package dev.universaladmin.modules.schedule;

import dev.universaladmin.schedule.TaskKind;
import java.time.Duration;
import java.time.Instant;

/**
 * A task as this server sees it right now, for menus and commands.
 *
 * @param kind      what does it, or {@code null} while nobody offers that kind: its module or extension is off or gone
 * @param here      whether this server runs it
 * @param next      when it is due next, or {@code null}: switched off, on another server, over, or without a {@code kind}
 * @param postponed whether staff moved the next run to {@code next}
 * @param dueAt     while its countdown runs: when it will happen, otherwise {@code null}
 * @param running   whether a run without a countdown has not said yet how it went
 * @param lead      how long before the time its countdown begins
 */
public record TaskView(ScheduledTask task, TaskKind kind, TaskState state, boolean here, Instant next, boolean postponed, Instant dueAt,
        boolean running, Duration lead) {

    public boolean countingDown() {
        return dueAt != null;
    }

    /** A one-time task that has had its time. */
    public boolean over() {
        return kind != null && here && task.enabled() && next == null && dueAt == null && !running;
    }
}
