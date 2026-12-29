package dev.universaladmin.modules.schedule;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * One thing the server does on its own. What a server did with it - the last
 * run, a skipped or postponed one - is in {@link TaskState}, once per server.
 *
 * @param id        {@code 0} until it is stored
 * @param kind      what it does ({@link TaskKind#id}) - possibly of an extension that is not there (any more)
 * @param options   how it does it, in the terms of {@code kind}
 * @param server    the only server of a network it runs on, or {@code null} for every server
 * @param createdBy the name of whoever created it
 */
public record ScheduledTask(
        long id, String name, String server, boolean enabled, SchedulePlan plan, Key kind, TaskOptions options,
        String createdBy, Instant createdAt, Instant updatedAt) {

    public static final int MAX_NAME_LENGTH = 48;

    public ScheduledTask {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /** The name as one word for commands: {@code nightly-restart}. */
    public String slug() {
        return slug(name);
    }

    public static String slug(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "");
    }

    /** Whether the server called {@code serverName} runs this task. */
    public boolean runsOn(String serverName) {
        return server == null || server.equalsIgnoreCase(serverName);
    }

    public ScheduledTask withId(long newId) {
        return new ScheduledTask(newId, name, server, enabled, plan, kind, options, createdBy, createdAt, updatedAt);
    }

    public ScheduledTask withEnabled(boolean on, Instant now) {
        return new ScheduledTask(id, name, server, on, plan, kind, options, createdBy, createdAt, now);
    }

    public ScheduledTask with(TaskDraft draft, Instant now) {
        return new ScheduledTask(id, draft.name(), draft.server(), enabled, draft.plan(), draft.kind(), draft.options(), createdBy, createdAt, now);
    }
}
