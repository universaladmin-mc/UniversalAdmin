package dev.universaladmin.modules.server.action;

import java.time.Duration;

/**
 * A restart or stop at a time of its own instead of after the configured countdown.
 *
 * @param in          how long from now; zero for at once
 * @param reason      may be {@code null}
 * @param tellPlayers whether they read the reason, too. Otherwise only the audit log has it
 */
public record StopRequest(Duration in, String reason, boolean tellPlayers) {

    /** What lies further ahead is a task for the schedule, which survives a restart. */
    public static final Duration LONGEST = Duration.ofDays(1);

    public StopRequest(Duration in, String reason) {
        this(in, reason, false);
    }

    public boolean possible() {
        return !in.isNegative() && in.compareTo(LONGEST) <= 0;
    }
}
