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
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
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
    private static final MessageKey ALREADY_PENDING = MessageKey.of("server.action.already-pending");
    /** A countdown that could only begin at the last moment is still this long, unless it has no warnings at all. */
    private static final Duration SHORTEST_LATE = Duration.ofSeconds(10);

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
            form.message(text("server.task.restart.no-script", script.script(), script.configuredIn()));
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
                : List.of(text("server.task.restart.no-script-1"),
                        text("server.task.restart.no-script-2", script.script(), script.configuredIn()));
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

    /**
     * If another countdown is running already, a planned one waits for it:
     * it may be called off, and that says nothing about tonight's restart.
     * Whoever clicks on "Run now" gets the answer at once.
     */
    @Override
    public TaskRun start(TaskStart start) {
        Attempt attempt = new Attempt(start);
        if (attempt.begin(start.remaining(), false)) {
            return TaskRun.countdown(attempt.started(), attempt::cancel);
        }
        if (!start.planned() || start.remaining().isZero()) {
            return TaskRun.of(TaskOutcome.failed(ALREADY_PENDING));
        }
        attempt.stopWaiting = lifecycle.keepTrying(start.remaining(), attempt::beginLate,
                () -> start.finished(TaskOutcome.failed(ALREADY_PENDING)));
        return TaskRun.countdown(TaskOutcome.skipped(MessageKey.of("server.task.waiting")), attempt::cancel);
    }

    /** One run, from the moment its countdown should begin. */
    private final class Attempt implements ServerLifecycleService.CountdownListener {

        private final TaskStart start;
        /** Left when the countdown began. */
        private long seconds;
        private boolean begun;
        private Runnable stopWaiting;

        private Attempt(TaskStart start) {
            this.start = start;
        }

        /** @param late whether players read a moment ago that a restart was called off */
        private boolean begin(Duration left, boolean late) {
            // Rounded up: a countdown of a minute begins a moment after the mark, with 59.9 seconds left.
            seconds = Math.ceilDiv(left.toMillis(), 1000L);
            List<Integer> warnings = warnings(start.options());
            if (late) {
                // The next warning of its own may be minutes away; full minutes read better than 437 seconds.
                int now = (int) (seconds < 60 ? seconds : seconds / 60 * 60);
                warnings = Stream.concat(warnings.stream(), Stream.of(now)).distinct().sorted(Comparator.reverseOrder()).toList();
            }
            begun = lifecycle.schedule(
                    restart ? ServerLifecycleService.PendingAction.RESTART : ServerLifecycleService.PendingAction.SHUTDOWN,
                    start.taskName(), left, warnings, this);
            if (begun && seconds >= STAFF_MESSAGE_FROM) {
                start.tellStaff(left);
            }
            return begun;
        }

        private boolean beginLate(Duration left) {
            Duration shortest = start.remaining().compareTo(SHORTEST_LATE) < 0 ? start.remaining() : SHORTEST_LATE;
            if (!begin(left.compareTo(shortest) < 0 ? shortest : left, true)) {
                return false;
            }
            start.update(started());
            return true;
        }

        private TaskOutcome started() {
            return TaskOutcome.done(MessageKey.of(section + ".started"), start.at());
        }

        @Override
        public void warned(int remainingSeconds) {
            // The first warning usually is the start, and staff was told about that already.
            if (remainingSeconds >= STAFF_MESSAGE_FROM && remainingSeconds < seconds / 60 * 60) {
                start.tellStaff(Duration.ofSeconds(remainingSeconds));
            }
        }

        @Override
        public void cancelled() {
            start.finished(TaskOutcome.skipped(MessageKey.of("server.task.countdown-cancelled")));
        }

        private void cancel(LocalTime movedTo) {
            if (!begun) {
                // Nobody was told about it yet, and the countdown that is running belongs to somebody else.
                stopWaiting.run();
            } else if (movedTo == null) {
                lifecycle.cancel();
            } else {
                // Only its warnings were changed: nothing was moved.
                String notice = movedTo.equals(start.at()) ? ".still" : ".moved";
                lifecycle.cancel(() -> plain(section + notice, movedTo.toString()));
            }
        }
    }
}
