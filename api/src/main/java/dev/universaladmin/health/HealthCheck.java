package dev.universaladmin.health;

/**
 * One thing {@code /admin doctor} looks at - registered with
 * {@link dev.universaladmin.module.ModuleContext#registerHealthCheck}.
 *
 * <pre>{@code
 * context.registerHealthCheck("bot", BOT_NAME, () -> bot.connected()
 *         ? HealthResult.ok("mybot.doctor.connected")
 *         : HealthResult.fail("mybot.doctor.not-connected"));
 * }</pre>
 *
 * @since 2.5
 */
@FunctionalInterface
public interface HealthCheck {

    /**
     * Looks and answers. Runs on a thread of its own, so it may wait for a
     * database or a file - but not on the main thread: ask Bukkit through
     * {@link dev.universaladmin.scheduler.TaskScheduler#supplyOnMainThread}
     * and wait for the answer. After a few seconds the thread is interrupted
     * and the line says that there was no answer; one that throws is a line,
     * too. Look only, do not change anything.
     */
    HealthResult run() throws Exception;
}
