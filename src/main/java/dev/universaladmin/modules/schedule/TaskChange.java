package dev.universaladmin.modules.schedule;

/** What came of changing a task that others can change as well, here and on every server that shares the database. */
public sealed interface TaskChange {

    /** @param before the task as it was right before, whoever changed it last */
    record Saved(ScheduledTask before, ScheduledTask task) implements TaskChange {
    }

    /** Somebody else was faster, so nothing was saved: {@code now} is what they made of it. */
    record ChangedMeanwhile(ScheduledTask now) implements TaskChange {
    }

    /** Somebody else deleted it. */
    record Gone() implements TaskChange {
    }
}
