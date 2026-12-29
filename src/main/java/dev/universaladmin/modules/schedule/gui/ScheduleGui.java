package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.schedule.PastRun;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.ScheduleService;
import dev.universaladmin.modules.schedule.ScheduleTexts;
import dev.universaladmin.modules.schedule.TaskRules;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** What the pages of the Schedule module share: their dependencies, and a task in words. */
public record ScheduleGui(
        GuiFramework framework, MessageService messages, ScheduleService schedule, TaskRules rules, ScheduleTexts texts,
        SettingsService settings, NetworkService network, ActionExecutor actions, TaskScheduler scheduler) {

    public void openHome(Player viewer) {
        new ScheduleHomePage(this).open(viewer);
    }

    public void openTask(Player viewer, long taskId) {
        new TaskPage(this, taskId).open(viewer);
    }

    Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }

    Component error(ValidationError error) {
        return text(error.messageKey().value(), error.messageArgs().toArray());
    }

    /** Runs an action as {@code viewer}, tells them how it went and opens a page again. */
    <I> void run(Player viewer, ActionId action, I input, Runnable afterwards) {
        GuiActions.runAndReport(actions, scheduler, messages, viewer, action, input, MessageKey.of("command.done"), afterwards);
    }

    boolean mayManage(Player viewer) {
        return viewer.hasPermission(SchedulePermissions.MANAGE.value());
    }

    boolean mayUse(Player viewer, TaskKind kind) {
        return mayManage(viewer) && rules.mayUse(kind, node -> viewer.hasPermission(node.value()));
    }

    /** Whether they may plan for other servers of the network, and change what runs there. Without a network there are none. */
    boolean mayUseServer(Player viewer, String server) {
        return rules.checkServer(server, node -> viewer.hasPermission(node.value())).isEmpty();
    }

    /** Where a new task of theirs runs, unless they choose something else: everywhere, or here if that is all they may. */
    String usualServer(Player viewer) {
        return mayUseServer(viewer, null) ? null : network.serverName();
    }

    /** That every server on the database runs the task, if it does and nobody could choose. */
    List<Component> sharedHint(String server) {
        return rules.runsEverywhereUnasked(server) ? List.of(text("schedule.gui.shared-1"), text("schedule.gui.shared-2")) : List.of();
    }

    // --- A task in words --------------------------------------------------------------

    /** Next and last - the lines under a task in the list. */
    List<Component> status(TaskView view) {
        List<Component> lines = state(view);
        lines.add(last(view));
        return lines;
    }

    /** When it runs next, or why it does not. */
    List<Component> state(TaskView view) {
        List<Component> lines = new ArrayList<>();
        if (!view.task().enabled()) {
            lines.add(text("schedule.gui.state-off"));
        } else if (!view.here()) {
            lines.add(text("schedule.gui.state-elsewhere", view.task().server()));
            if (!network.serverNameKnown()) {
                // Perhaps it is this one.
                lines.add(text("schedule.gui.name-unknown-1"));
                lines.add(text("schedule.gui.name-unknown-2"));
            }
        } else if (view.kind() == null) {
            lines.add(text("schedule.gui.state-unknown", view.task().kind().toString()));
        } else {
            if (view.running()) {
                lines.add(text("schedule.gui.running"));
            }
            if (!view.running() || view.next() != null) {
                lines.add(next(view));
            }
        }
        return lines;
    }

    Component next(TaskView view) {
        Instant now = schedule.now();
        if (view.countingDown()) {
            return text("schedule.gui.counting-down", texts.duration(left(now, view.dueAt())));
        }
        if (view.next() == null) {
            return text("schedule.gui.over");
        }
        return text(view.postponed() ? "schedule.gui.next-postponed" : "schedule.gui.next",
                texts.duration(left(now, view.next())), texts.moment(view.next(), now, schedule.zone()));
    }

    Component last(TaskView view) {
        TaskOutcome outcome = view.state().outcome();
        if (outcome == null) {
            return text("schedule.gui.never-ran");
        }
        String key = "schedule.gui.last-" + outcome.status().id();
        String result = texts.result(outcome);
        return view.state().lastRun() == null ? text(key + "-only", result)
                : text(key, texts.moment(view.state().lastRun(), schedule.now(), schedule.zone()), result);
    }

    /** The last runs on this server, the newest first. */
    List<Component> runs(TaskView view) {
        List<Component> lines = new ArrayList<>();
        for (PastRun run : view.state().runs()) {
            String key = "schedule.gui.past-" + run.outcome().status().id();
            lines.add(text(key, texts.moment(run.at(), schedule.now(), schedule.zone()), texts.result(run.outcome())));
        }
        return lines.isEmpty() ? List.of(last(view)) : lines;
    }

    private static Duration left(Instant now, Instant until) {
        Duration left = Duration.between(now, until);
        return left.isNegative() ? Duration.ZERO : left;
    }
}
