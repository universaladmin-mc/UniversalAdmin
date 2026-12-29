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
     * and wait for the answer. One that throws is a line, too. Look only, do
     * not change anything.
     *
     * <p><b>After five seconds the thread is interrupted</b> and the line says
     * that there was no answer. An interrupt closes the file a thread is
     * reading or writing through a {@link java.nio.channels.FileChannel} - for
     * everybody. An embedded database that keeps its file open like that (H2,
     * for example) cannot be used any more afterwards: do not ask it on this
     * thread, hand the question to one of your own and wait for the answer.
     *
     * @return what was found; {@code null} if this does not concern the server - a feature that is switched off, for
     *         example - and there should be no line
     */
    HealthResult run() throws Exception;
}
