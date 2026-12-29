package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.UndoableClick;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.schedule.PastRun;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.ScheduleService;
import dev.universaladmin.modules.schedule.ScheduleTexts;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskRules;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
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

    /**
     * Switches a task on or off, with the way back in the chat: it takes a
     * single click, and nobody notices a nightly restart that does not come.
     */
    void toggle(Player viewer, ScheduledTask task, Runnable afterwards) {
        ScheduleActions.TaskInput input = ScheduleActions.TaskInput.of(task);
        boolean on = task.enabled();
        new UndoableClick(actions, scheduler, messages).<ScheduleActions.TaskInput, ScheduleActions.TaskInput, ScheduledTask>run(viewer,
                on ? ScheduleActions.DISABLE : ScheduleActions.ENABLE, input,
                on ? ScheduleActions.ENABLE : ScheduleActions.DISABLE, changed -> mayToggle(viewer, changed) ? input : null, afterwards);
    }

    /** Switching off takes less than switching on: that is as much as creating the task. */
    boolean mayToggle(Player viewer, ScheduledTask task) {
        return mayManage(viewer) && mayUseServer(viewer, task.server()) && (task.enabled() || refusal(viewer, task).isEmpty());
    }

    /** Why {@code viewer} cannot plan or start what this task does, if so. */
    Optional<ValidationError> refusal(Player viewer, ScheduledTask task) {
        return rules.checkUse(task.kind(), task.options(), task.server(), node -> viewer.hasPermission(node.value()));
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
    Optional<Component> sharedHint(String server) {
        return rules.runsEverywhereUnasked(server) ? Optional.of(text("schedule.gui.shared")) : Optional.empty();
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
        Optional<Component> asleep = asleep(view);
        if (asleep.isPresent()) {
            lines.add(asleep.get());
            if (view.task().enabled() && !view.here() && !network.serverNameKnown()) {
                // Perhaps it is this one.
                lines.add(text("schedule.gui.name-unknown"));
            }
            return lines;
        }
        if (view.running()) {
            lines.add(text("schedule.gui.running"));
        }
        if (!view.running() || view.next() != null) {
            lines.add(next(view));
        }
        return lines;
    }

    /** Why this server never starts it on its own, if so. */
    private Optional<Component> asleep(TaskView view) {
        if (!view.task().enabled()) {
            return Optional.of(text("schedule.gui.state-off"));
        }
        return notHere(view);
    }

    private Optional<Component> notHere(TaskView view) {
        if (!view.here()) {
            return Optional.of(text("schedule.gui.state-elsewhere", view.task().server()));
        }
        return view.kind() != null ? Optional.empty() : Optional.of(text("schedule.gui.state-unknown", view.task().kind().toString()));
    }

    /** Why it cannot be started by hand right now, if so. One that is switched off can. */
    Optional<Component> whyNotStart(TaskView view) {
        return notHere(view).or(() -> view.countingDown() ? Optional.of(next(view))
                : view.running() ? Optional.of(text("schedule.gui.running")) : Optional.empty());
    }

    /** Why there is no next run to skip or to move, if so. */
    Optional<Component> whyNoNextRun(TaskView view) {
        if (view.countingDown() || view.next() != null) {
            return Optional.empty();
        }
        return asleep(view).or(() -> Optional.of(text(view.running() ? "schedule.gui.running" : "schedule.gui.over")));
    }

    /** What an item says: "When: every day at 04:00" - or only "When", with the rest below, if that is too long for one line. */
    GuiItem fact(Material icon, String label, String valueKey, String value, List<Component> more) {
        Component name = text(label);
        Component content = text(valueKey, value);
        List<Component> lore = new ArrayList<>(more);
        if (PlainTextComponentSerializer.plainText().serialize(name).length() + 2 + value.length() <= GuiLore.WIDTH) {
            name = Component.textOfChildren(name, Component.text(": "), content);
        } else {
            lore.add(0, content);
        }
        return GuiItem.of(icon, name, lore);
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
