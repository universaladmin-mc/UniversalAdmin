package dev.universaladmin.modules.server;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Schedules and runs the shutdown/restart confirmation countdown - see
 * {@code ServerSettings.COUNTDOWN_*}. {@link dev.universaladmin.scheduler.TaskScheduler}
 * has no delayed/periodic scheduling (only next-tick/async-and-back), so
 * actual ticking goes through Bukkit's own scheduler directly, the same way
 * {@code ModerationModule.scheduleExpirySweep} runs its periodic cleanup -
 * see docs/architecture/threading.md. The resulting {@link BukkitTask} is
 * registered with {@link ModuleResources} so it's cancelled if the module is
 * ever disabled mid-countdown.
 *
 * <p>Only one shutdown/restart countdown may be active at a time; {@link
 * #cancel()} aborts it. "Restart" calls {@link org.bukkit.Server#restart()} -
 * Paper/Spigot's own built-in restart mechanism, not a shell command - which
 * performs a clean shutdown; whether the OS process actually relaunches
 * depends entirely on how the server was started (a looping start script or
 * a process manager that restarts on exit). See docs/user/modules/server.md.
 */
public final class ServerLifecycleService {

    public enum PendingAction {
        NONE,
        SHUTDOWN,
        RESTART
    }

    public record PendingSnapshot(PendingAction action, int remainingSeconds, String reason) {
    }

    /** Follows a countdown someone else started here - called on the main thread. */
    public interface CountdownListener {

        /** Players were just warned, {@code remainingSeconds} before it happens. */
        default void warned(int remainingSeconds) {
        }

        /** The countdown was called off, by whoever. */
        default void cancelled() {
        }
    }

    private static final CountdownListener NO_LISTENER = new CountdownListener() {
    };
    /** Four looks a second, so a warning is at most a quarter of a second late. */
    private static final long TICK_PERIOD = 5L;
    private static final long SECOND = 20L;

    private final Plugin plugin;
    private final ModuleResources resources;
    private final NotificationService notifications;
    private final MessageService messages;
    private final SettingsService settings;
    private final LongSupplier nanoTime;

    private volatile PendingAction pending = PendingAction.NONE;
    private volatile int remainingSeconds;
    private volatile String pendingReason;
    private volatile BukkitTask activeTask;
    private volatile long deadlineNanos;
    private volatile NavigableSet<Integer> openWarnings = new TreeSet<>();
    private volatile CountdownListener listener = NO_LISTENER;

    public ServerLifecycleService(
            Plugin plugin, ModuleResources resources, NotificationService notifications, MessageService messages, SettingsService settings) {
        this(plugin, resources, notifications, messages, settings, System::nanoTime);
    }

    ServerLifecycleService(Plugin plugin, ModuleResources resources, NotificationService notifications, MessageService messages,
            SettingsService settings, LongSupplier nanoTime) {
        this.plugin = plugin;
        this.resources = resources;
        this.notifications = notifications;
        this.messages = messages;
        this.settings = settings;
        this.nanoTime = nanoTime;
    }

    public synchronized boolean scheduleShutdown(String reason) {
        return schedule(PendingAction.SHUTDOWN, reason);
    }

    public synchronized boolean scheduleRestart(String reason) {
        return schedule(PendingAction.RESTART, reason);
    }

    /**
     * Starts a countdown with its own length and warnings instead of the
     * configured ones - a scheduled restart. Main thread only.
     *
     * @param remaining how long until it happens
     * @param warnings  seconds before it at which players are warned; those beyond {@code remaining} are left out
     * @return {@code false} if another countdown is already running
     */
    public synchronized boolean schedule(PendingAction action, String reason, Duration remaining, Collection<Integer> warnings,
            CountdownListener watcher) {
        return start(action, reason, remaining, warnings, watcher);
    }

    /**
     * For a countdown that met another one: asks every second whether it can
     * begin now, because the other one may be called off. Main thread only.
     *
     * @param longest how long it is worth waiting
     * @param again   gets the time left; whether it began
     * @param tooLate when that time is over
     * @return stops waiting
     */
    public Runnable keepTrying(Duration longest, Predicate<Duration> again, Runnable tooLate) {
        long end = nanoTime.getAsLong() + longest.toNanos();
        BukkitTask[] timer = new BukkitTask[1];
        timer[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            Duration left = Duration.ofNanos(Math.max(0, end - nanoTime.getAsLong()));
            if (again.test(left)) {
                timer[0].cancel();
            } else if (left.isZero()) {
                timer[0].cancel();
                tooLate.run();
            }
        }, SECOND, SECOND);
        resources.task(timer[0]);
        return () -> timer[0].cancel();
    }

    /** Cancels whichever countdown is active. Returns {@code false} if none was pending. */
    public synchronized boolean cancel() {
        PendingAction cancelled = pending;
        return cancel(() -> text("server.action.countdown-cancelled", cancelled));
    }

    /**
     * Like {@link #cancel()}, but tells players {@code notice} instead - e.g.
     * the new time of a postponed restart. Built once per player, in their language.
     */
    public synchronized boolean cancel(Supplier<String> notice) {
        if (pending == PendingAction.NONE) {
            return false;
        }
        BukkitTask task = activeTask;
        if (task != null) {
            task.cancel();
        }
        CountdownListener watcher = listener;
        broadcast(notice);
        reset();
        watcher.cancelled();
        return true;
    }

    public PendingSnapshot pending() {
        return new PendingSnapshot(pending, remainingSeconds, pendingReason);
    }

    private boolean schedule(PendingAction action, String reason) {
        List<Integer> steps = settings.get(ServerSettings.COUNTDOWN_BROADCAST_STEPS).stream()
                .map(String::trim).map(Integer::parseInt).sorted(Comparator.reverseOrder()).toList();
        boolean countdownEnabled = settings.get(ServerSettings.COUNTDOWN_ENABLED);
        int start = countdownEnabled && !steps.isEmpty() ? steps.get(0) : 0;
        return start(action, reason, Duration.ofSeconds(start), steps, NO_LISTENER);
    }

    private boolean start(PendingAction action, String reason, Duration remaining, Collection<Integer> warnings, CountdownListener watcher) {
        if (pending != PendingAction.NONE) {
            return false;
        }
        pending = action;
        pendingReason = reason;
        listener = watcher;
        deadlineNanos = nanoTime.getAsLong() + remaining.toNanos();
        remainingSeconds = secondsLeft();
        openWarnings = new TreeSet<>(warnings).headSet(remainingSeconds, true);
        activeTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tick(action), 0L, TICK_PERIOD);
        resources.task(activeTask);
        return true;
    }

    /** By the clock instead of by ticks: on a server that runs slowly, a minute is still a minute. */
    private int secondsLeft() {
        return (int) Math.max(0, Math.ceilDiv(deadlineNanos - nanoTime.getAsLong(), 1_000_000_000L));
    }

    private void tick(PendingAction action) {
        remainingSeconds = secondsLeft();
        if (remainingSeconds <= 0) {
            BukkitTask task = activeTask;
            if (task != null) {
                task.cancel();
            }
            execute(action);
            return;
        }
        // After a freeze several are due at once - only the shortest of them is still true.
        Integer due = openWarnings.ceiling(remainingSeconds);
        if (due != null) {
            openWarnings = openWarnings.headSet(due, false);
            broadcast(() -> due >= 60 && due % 60 == 0
                    ? text("server.action.countdown-warning-minutes", action, Integer.toString(due / 60))
                    : text("server.action.countdown-warning", action, Integer.toString(due)));
            listener.warned(due);
        }
    }

    private void execute(PendingAction action) {
        broadcast(() -> text("server.action.executing-now", action));
        reset();
        switch (action) {
            case SHUTDOWN -> Bukkit.shutdown();
            case RESTART -> Bukkit.getServer().restart();
            case NONE -> {
            }
        }
    }

    private void reset() {
        pending = PendingAction.NONE;
        pendingReason = null;
        remainingSeconds = 0;
        activeTask = null;
        listener = NO_LISTENER;
    }

    /** {@code {0}} is the action's name, {@code {1}} the time left where the text has it. */
    private String text(String key, PendingAction action, String... timeLeft) {
        MessageKey label = MessageKey.of(action == PendingAction.RESTART ? "server.action.label-restart" : "server.action.label-shutdown");
        List<Object> args = new ArrayList<>(List.of(messages.get(label)));
        args.addAll(List.of(timeLeft));
        return messages.get(MessageKey.of(key), args.toArray());
    }

    /** To every player in their own language - not in the one of whoever started or cancelled the countdown. */
    private void broadcast(Supplier<String> text) {
        Notification notification = Notification.localized(text);
        for (Player player : Bukkit.getOnlinePlayers()) {
            notifications.notifyPlayer(player.getUniqueId(), notification);
        }
    }
}
