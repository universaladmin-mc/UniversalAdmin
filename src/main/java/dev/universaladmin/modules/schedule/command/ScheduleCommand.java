package dev.universaladmin.modules.schedule.command;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.ScheduleService;
import dev.universaladmin.modules.schedule.ScheduleTexts;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.modules.schedule.gui.ScheduleGui;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * {@code /admin schedule [list|info|run|enable|disable|skip|postpone|delete]}.
 * A task is named by its one-word name ({@code nightly-restart}) or its
 * number ({@code #3}). Creating and changing tasks is the menu's job.
 */
public final class ScheduleCommand extends BaseAdminCommand {

    private static final List<String> SUBCOMMANDS =
            List.of("list", "info", "run", "enable", "disable", "skip", "postpone", "delete");
    private static final Pattern SEEN_RUN = Pattern.compile("@\\d{1,11}");
    private static final Duration LONGEST_POSTPONEMENT = Duration.ofDays(1);

    private final ScheduleService schedule;
    private final ScheduleTexts texts;
    private final ScheduleGui gui;

    public ScheduleCommand(ScheduleService schedule, ScheduleTexts texts, ScheduleGui gui) {
        super("schedule", SchedulePermissions.VIEW, MessageKey.of("commands.schedule.usage"), MessageKey.of("commands.schedule.description"));
        this.schedule = schedule;
        this.texts = texts;
        this.gui = gui;
    }

    @Override
    public void execute(CommandInvocation invocation) {
        String sub = invocation.arg(0).map(arg -> arg.toLowerCase(Locale.ROOT)).orElse("");
        switch (sub) {
            case "" -> {
                if (invocation.player().isPresent()) {
                    gui.openHome(invocation.player().get());
                } else {
                    list(invocation);
                }
            }
            case "list" -> list(invocation);
            case "info" -> withTask(invocation, task -> info(invocation, task));
            case "run" -> withTask(invocation, task -> invocation.run(ScheduleActions.RUN, ScheduleActions.RunInput.byHand(task.task())));
            case "enable" -> withTask(invocation, task -> invocation.run(ScheduleActions.ENABLE, ScheduleActions.TaskInput.of(task.task())));
            case "disable" -> withTask(invocation, task -> invocation.run(ScheduleActions.DISABLE, ScheduleActions.TaskInput.of(task.task())));
            case "skip" -> withTask(invocation, task -> invocation.run(ScheduleActions.SKIP,
                    new ScheduleActions.SkipInput(task.task().id(), task.task().name(), seen(invocation, 2))));
            case "postpone" -> withTask(invocation, task -> postpone(invocation, task.task()));
            case "delete" -> withTask(invocation, task -> delete(invocation, task.task()));
            default -> invocation.usage(this);
        }
    }

    private void list(CommandInvocation invocation) {
        List<TaskView> tasks = schedule.tasks();
        if (tasks.isEmpty()) {
            invocation.reply(schedule.loaded() ? "commands.schedule.none" : "schedule.gui.loading");
            return;
        }
        invocation.line("commands.schedule.header", String.valueOf(tasks.size()),
                texts.clock(schedule.now(), schedule.zone()), schedule.zone().getId());
        for (TaskView task : tasks) {
            invocation.line(task.task().enabled() ? "commands.schedule.entry" : "commands.schedule.entry-off",
                    String.valueOf(task.task().id()), task.task().name(), texts.plan(task.task().plan()), next(task));
        }
    }

    private String next(TaskView task) {
        Instant due = task.countingDown() ? task.dueAt() : task.next();
        if (due == null) {
            return invocationText(!task.task().enabled() ? "commands.schedule.off"
                    : !task.here() ? (gui.network().serverNameKnown() ? "commands.schedule.elsewhere" : "commands.schedule.name-unknown")
                    : task.kind() == null ? "commands.schedule.unknown-kind"
                    : task.running() ? "commands.schedule.running" : "commands.schedule.over", task.task().server());
        }
        Duration left = Duration.between(schedule.now(), due);
        return invocationText("commands.schedule.next", texts.duration(left.isNegative() ? Duration.ZERO : left));
    }

    private String invocationText(String key, Object... args) {
        return gui.messages().get(MessageKey.of(key), args);
    }

    private void info(CommandInvocation invocation, TaskView view) {
        ScheduledTask task = view.task();
        invocation.line("commands.schedule.info-name", String.valueOf(task.id()), task.name(), task.slug());
        invocation.line("commands.schedule.info-what", texts.summary(task));
        invocation.line("commands.schedule.info-when", texts.plan(task.plan()), next(view));
        if (task.server() != null) {
            invocation.line("commands.schedule.info-server", task.server());
        }
        TaskOutcome outcome = view.state().outcome();
        if (outcome == null) {
            invocation.line("commands.schedule.info-never");
        } else {
            invocation.line("commands.schedule.info-last", view.state().lastRun() == null ? "-"
                            : texts.moment(view.state().lastRun(), schedule.now(), schedule.zone()),
                    texts.result(outcome));
        }
    }

    private void postpone(CommandInvocation invocation, ScheduledTask task) {
        Optional<Duration> by = invocation.arg(2).flatMap(Arguments::duration)
                .filter(duration -> duration.compareTo(LONGEST_POSTPONEMENT) <= 0 && duration.toMinutes() >= 1);
        if (by.isEmpty()) {
            invocation.reply("commands.schedule.postpone-usage", task.slug());
            return;
        }
        invocation.run(ScheduleActions.POSTPONE, new ScheduleActions.PostponeInput(
                task.id(), task.name(), by.get(), seen(invocation, 3)));
    }

    /** The run a button in the chat belongs to, {@code @} and the seconds since 1970; nobody types that. */
    private static Instant seen(CommandInvocation invocation, int index) {
        return invocation.arg(index).filter(arg -> SEEN_RUN.matcher(arg).matches())
                .map(arg -> Instant.ofEpochSecond(Long.parseLong(arg.substring(1)))).orElse(null);
    }

    private void delete(CommandInvocation invocation, ScheduledTask task) {
        if (invocation.confirmed()) {
            invocation.run(ScheduleActions.DELETE, ScheduleActions.TaskInput.of(task));
        }
    }

    private void withTask(CommandInvocation invocation, Consumer<TaskView> then) {
        if (invocation.argCount() < 2) {
            invocation.usage(this);
            return;
        }
        if (!schedule.loaded()) {
            // Right after the start. "There is no such task" would be wrong.
            invocation.reply("schedule.gui.loading");
            return;
        }
        String reference = invocation.arg(1).orElseThrow();
        schedule.find(reference).ifPresentOrElse(then, () -> invocation.reply("schedule.error.unknown", reference));
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        if (invocation.argCount() <= 1) {
            return SUBCOMMANDS;
        }
        String sub = invocation.args().getFirst().toLowerCase(Locale.ROOT);
        if (invocation.argCount() == 2) {
            return switch (sub) {
                case "list" -> List.of();
                case "enable" -> slugs(task -> !task.enabled());
                case "disable" -> slugs(ScheduledTask::enabled);
                default -> SUBCOMMANDS.contains(sub) ? slugs(task -> true) : List.of();
            };
        }
        if (invocation.argCount() == 3) {
            return switch (sub) {
                case "postpone" -> List.of("15m", "30m", "1h", "2h");
                case "delete" -> List.of("confirm");
                default -> List.of();
            };
        }
        return List.of();
    }

    private List<String> slugs(Predicate<ScheduledTask> filter) {
        return schedule.tasks().stream().map(TaskView::task).filter(filter).map(ScheduledTask::slug).toList();
    }
}
