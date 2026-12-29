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

    /** The time of the run that skipping or postponing is about, or {@code null}. */
    public Instant nextRun() {
        return countingDown() ? dueAt : next;
    }

    /**
     * Whether that is still the run somebody saw in a message or a menu.
     * Half a minute apart at most is the same one: a countdown that begins
     * late ends late, and no two runs are closer than a minute.
     */
    public boolean isNextRun(Instant run) {
        return nextRun() != null && ScheduleService.sameRun(nextRun(), run);
    }

    /** A one-time task that has had its time. */
    public boolean over() {
        return kind != null && here && task.enabled() && next == null && dueAt == null && !running;
    }
}
