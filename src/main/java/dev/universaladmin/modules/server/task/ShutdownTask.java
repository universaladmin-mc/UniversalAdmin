package dev.universaladmin.modules.server.task;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.modules.server.ServerPermissions;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;

/**
 * A restart or a stop at the planned moment, with the countdown of
 * {@link ServerLifecycleService} and the task's own warning marks.
 */
public final class ShutdownTask extends CoreTaskKind {

    static final String WARNINGS = "warnings";
    private static final String USUAL_WARNINGS = "15m, 5m, 1m, 10s";
    /** A server that restarts more often than this has another problem. */
    private static final Duration SHORTEST_INTERVAL = Duration.ofHours(1);
    /** Staff can still do something about a restart this many seconds away. */
    private static final int STAFF_MESSAGE_FROM = 60;

    private final boolean restart;
    /** {@code server.task.restart} or {@code server.task.stop}. */
    private final String section;
    private final ServerLifecycleService lifecycle;
    private final RestartScript script;

    private ShutdownTask(boolean restart, MessageService messages, ServerLifecycleService lifecycle, RestartScript script) {
        super(restart ? "restart" : "stop", restart ? Material.RECOVERY_COMPASS : Material.REDSTONE_BLOCK,
                restart ? "server.task.restart" : "server.task.stop", messages);
        this.restart = restart;
        this.section = restart ? "server.task.restart" : "server.task.stop";
        this.lifecycle = lifecycle;
        this.script = script;
    }

    public static ShutdownTask restart(MessageService messages, ServerLifecycleService lifecycle, RestartScript script) {
        return new ShutdownTask(true, messages, lifecycle, script);
    }

    public static ShutdownTask stop(MessageService messages, ServerLifecycleService lifecycle, RestartScript script) {
        return new ShutdownTask(false, messages, lifecycle, script);
    }

    // --- What is entered ------------------------------------------------------------

    @Override
    public TaskOptions usual() {
        return TaskOptions.NONE.with(WARNINGS, USUAL_WARNINGS);
    }

    @Override
    public void form(GuiForm.Builder form, TaskOptions values) {
        form.message(text(section + ".hint"));
        if (restart && !script.exists()) {
            form.message(text("server.task.restart.no-script", script.script()));
        }
        form.text(WARNINGS, text("server.task.warnings"), values.text(WARNINGS), 128);
    }

    @Override
    public TaskOptions read(GuiForm.Response response) {
        return TaskOptions.NONE.with(WARNINGS, response.text(WARNINGS).trim());
    }

    @Override
    public Optional<ValidationError> check(TaskOptions options) {
        return Warnings.parse(options.text(WARNINGS)).isPresent() ? Optional.empty() : invalid("server.task.warnings-unreadable");
    }

    private static List<Integer> warnings(TaskOptions options) {
        return Warnings.parse(options.text(WARNINGS)).orElse(List.of());
    }

    // --- What people read ---------------------------------------------------------------

    @Override
    public String summary(TaskOptions options) {
        List<Integer> warnings = warnings(options);
        return warnings.isEmpty() ? plain(section + ".what-now") : plain(section + ".what",
                words.list(warnings.stream().map(seconds -> words.duration(Duration.ofSeconds(seconds))).toList()));
    }

    @Override
    public List<Component> details(TaskOptions options) {
        return !restart || script.exists() ? List.of()
                : List.of(text("server.task.restart.no-script-1"), text("server.task.restart.no-script-2", script.script()));
    }

    // --- Rules ----------------------------------------------------------------------------

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        return List.of(restart ? ServerPermissions.RESTART : ServerPermissions.SHUTDOWN);
    }

    @Override
    public Duration shortestInterval() {
        return SHORTEST_INTERVAL;
    }

    @Override
    public boolean stopsServer() {
        return true;
    }

    // --- Running ----------------------------------------------------------------------------

    /** The countdown begins with the first warning, so that the restart itself is on time. */
    @Override
    public Duration lead(TaskOptions options) {
        List<Integer> warnings = warnings(options);
        return warnings.isEmpty() ? Duration.ZERO : Duration.ofSeconds(warnings.getFirst());
    }

    @Override
    public TaskRun start(TaskStart start) {
        // Rounded up: a countdown of a minute begins a moment after the mark, with 59.9 seconds left.
        long seconds = Math.ceilDiv(start.remaining().toMillis(), 1000L);
        boolean started = lifecycle.schedule(
                restart ? ServerLifecycleService.PendingAction.RESTART : ServerLifecycleService.PendingAction.SHUTDOWN,
                start.taskName(), start.remaining(), warnings(start.options()), new ServerLifecycleService.CountdownListener() {
                    @Override
                    public void warned(int remainingSeconds) {
                        // The first warning usually is the start, and staff was told about that already.
                        if (remainingSeconds >= STAFF_MESSAGE_FROM && remainingSeconds < seconds) {
                            start.tellStaff(Duration.ofSeconds(remainingSeconds));
                        }
                    }

                    @Override
                    public void cancelled() {
                        start.finished(TaskOutcome.skipped(MessageKey.of("server.task.countdown-cancelled")));
                    }
                });
        if (!started) {
            return TaskRun.of(TaskOutcome.failed(MessageKey.of("server.action.already-pending")));
        }
        if (seconds >= STAFF_MESSAGE_FROM) {
            start.tellStaff(start.remaining());
        }
        return TaskRun.countdown(TaskOutcome.done(MessageKey.of(section + ".started"), start.at()), movedTo -> {
            if (movedTo == null) {
                lifecycle.cancel();
            } else {
                // Only its warnings were changed: nothing was moved.
                String notice = movedTo.equals(start.at()) ? ".still" : ".moved";
                lifecycle.cancel(() -> plain(section + notice, movedTo.toString()));
            }
        });
    }
}
