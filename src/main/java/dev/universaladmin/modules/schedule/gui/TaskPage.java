package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.Question;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** One task: what it does, when, how the last run went - and everything that can be done with it. */
final class TaskPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("schedule.task");

    private static final List<Duration> POSTPONE_BY = List.of(Duration.ofMinutes(30), Duration.ofHours(1));

    private final ScheduleGui gui;
    private final long taskId;

    TaskPage(ScheduleGui gui, long taskId) {
        super(ID, gui.framework(), gui.messages());
        this.gui = gui;
        this.taskId = taskId;
    }

    @Override
    public boolean live() {
        return true;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, SchedulePermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("schedule.gui.task-title", gui.schedule().task(taskId).map(view -> view.task().name()).orElse("#" + taskId));
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiButton.of(
                GuiItem.of(Material.DAYLIGHT_DETECTOR, text("schedule.gui.all-tasks")), ctx -> gui.openHome(ctx.viewer())), viewer);
        Optional<TaskView> found = gui.schedule().task(taskId);
        if (found.isEmpty()) {
            context.view().place(GuiLayout.CENTER_SLOT, nothingHere(text("schedule.gui.gone"), text("schedule.gui.gone-hint")));
            return;
        }
        TaskView view = found.get();
        ScheduledTask task = view.task();
        GuiRows.place(context.view(), viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("schedule.gui.row-info"), List.of(
                GuiButton.display(gui.fact(view.kind() == null ? Material.BARRIER : view.kind().icon(), "schedule.gui.info-what",
                        "schedule.gui.what", gui.texts().summary(task), what(view))),
                GuiButton.display(gui.fact(Material.CLOCK, "schedule.gui.info-when", "schedule.gui.when", gui.texts().plan(task.plan()), when(view))),
                GuiButton.display(GuiItem.of(Material.PAPER, text(lastFailed(view) ? "schedule.gui.info-last-failed" : "schedule.gui.info-last"),
                        runs(view))),
                GuiButton.display(GuiItem.of(Material.NAME_TAG, text("schedule.gui.info-about"), about(task, viewer)))));
        if (!gui.mayUseServer(viewer, task.server())) {
            return;
        }
        GuiRows.place(context.view(), viewer, 1, 0, GuiGlass.LIME, text("schedule.gui.row-do"), actions(view, viewer));
        GuiRows.place(context.view(), viewer, 2, 0, GuiGlass.BLUE, text("schedule.gui.row-change"), changes(task, viewer));
        GuiRows.place(context.view(), viewer, 3, 0, GuiGlass.RED, text("schedule.gui.row-danger"), List.of(
                new GuiButton(GuiItem.of(Material.BARRIER, text("schedule.gui.delete")), SchedulePermissions.MANAGE,
                        ctx -> confirmDelete(ctx, task))));
    }

    // --- Information ------------------------------------------------------------------

    private List<Component> what(TaskView view) {
        return view.kind() == null ? List.of(text("schedule.gui.unknown")) : gui.texts().details(view.task());
    }

    private List<Component> when(TaskView view) {
        List<Component> lines = new ArrayList<>(gui.state(view));
        lines.add(text("schedule.gui.header-zone", gui.texts().clock(gui.schedule().now(), gui.schedule().zone()), gui.schedule().zone().getId()));
        return lines;
    }

    private static boolean lastFailed(TaskView view) {
        return view.state().outcome() != null && view.state().outcome().status() == TaskOutcome.Status.FAILED;
    }

    private List<Component> runs(TaskView view) {
        List<Component> lines = new ArrayList<>(gui.runs(view));
        if (gui.network().enabled() && view.task().server() == null) {
            lines.add(text("schedule.gui.only-here", gui.network().serverName()));
        }
        return lines;
    }

    private List<Component> about(ScheduledTask task, Player viewer) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("schedule.gui.about-id", String.valueOf(task.id())));
        lines.add(text("schedule.gui.about-created", task.createdBy() == null ? "-" : task.createdBy(),
                gui.texts().moment(task.createdAt(), gui.schedule().now(), gui.schedule().zone())));
        if (gui.network().enabled()) {
            lines.add(task.server() == null ? text("schedule.gui.about-all-servers") : text("schedule.gui.about-server", task.server()));
        }
        gui.sharedHint(task.server()).ifPresent(lines::add);
        if (gui.mayManage(viewer) && !gui.mayUseServer(viewer, task.server())) {
            lines.add(text("schedule.gui.about-not-yours-1"));
            lines.add(text("schedule.gui.about-not-yours-2", SchedulePermissions.NETWORK.value()));
        }
        return lines;
    }

    // --- What can be done ----------------------------------------------------------------

    /** Each keeps its place. What does not work right now says why. */
    private List<GuiButton> actions(TaskView view, Player viewer) {
        ScheduledTask task = view.task();
        List<GuiButton> buttons = new ArrayList<>();
        buttons.add(onOff(task, viewer));
        if (mayDoIt(task, viewer)) {
            GuiButton run = new GuiButton(GuiItem.of(Material.LIME_DYE, text("schedule.gui.run"), here(task, runHint(view))),
                    SchedulePermissions.MANAGE, ctx -> runNow(ctx, view));
            buttons.add(gui.whyNotStart(view).or(() -> gui.refusal(viewer, task).map(gui::error)).map(run::unavailable).orElse(run));
        }
        Optional<Component> noNextRun = gui.whyNoNextRun(view);
        GuiButton skip = new GuiButton(GuiItem.of(Material.FEATHER,
                text(view.countingDown() ? "schedule.gui.call-off" : "schedule.gui.skip"), here(task, text("schedule.gui.skip-hint"))),
                SchedulePermissions.MANAGE, ctx -> skip(ctx, view));
        buttons.add(noNextRun.map(skip::unavailable).orElse(skip));
        if (mayDoIt(task, viewer)) {
            for (Duration by : POSTPONE_BY) {
                GuiButton postpone = postpone(view, by);
                buttons.add(noNextRun.map(postpone::unavailable).orElse(postpone));
            }
        }
        return buttons;
    }

    /** Whether they hold the permission for what the task does; it may still be impossible at the moment. */
    private boolean mayDoIt(ScheduledTask task, Player viewer) {
        return gui.refusal(viewer, task).filter(refusal -> refusal.reason() == ActionResult.FailureReason.NOT_PERMITTED).isEmpty();
    }

    private GuiButton onOff(ScheduledTask task, Player viewer) {
        boolean on = task.enabled();
        if (gui.mayManage(viewer) && !gui.mayToggle(viewer, task)) {
            return GuiButton.display(GuiSwitch.item(messages, on, text("schedule.gui.switch"),
                    gui.refusal(viewer, task).map(gui::error).map(List::of).orElse(List.of())));
        }
        return new GuiButton(GuiSwitch.item(messages, on, text("schedule.gui.switch"), List.of(text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"))),
                SchedulePermissions.MANAGE, ctx -> gui.toggle(ctx.viewer(), task, () -> this.open(ctx.viewer())));
    }

    private List<GuiButton> changes(ScheduledTask task, Player viewer) {
        if (!mayDoIt(task, viewer)) {
            return List.of();
        }
        GuiButton what = new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("schedule.gui.edit-what"), List.of(text("schedule.gui.edit-what-hint"))),
                SchedulePermissions.MANAGE, ctx -> forms(ctx, task).editTask());
        GuiButton when = new GuiButton(GuiItem.of(Material.CLOCK, text("schedule.gui.edit-when"), List.of(text("schedule.gui.edit-when-hint"))),
                SchedulePermissions.MANAGE, ctx -> forms(ctx, task).editPlan());
        Optional<Component> impossible = gui.refusal(viewer, task).map(gui::error);
        return List.of(impossible.map(what::unavailable).orElse(what), impossible.map(when::unavailable).orElse(when));
    }

    /** With what the task is by now, not what it was when this page was drawn. */
    private TaskForms forms(GuiClickContext click, ScheduledTask drawn) {
        return new TaskForms(gui, click.viewer(), gui.schedule().task(drawn.id()).map(TaskView::task).orElse(drawn));
    }

    /** Runs are the business of each server: one of a task for all of them is started, skipped or moved here only. */
    private List<Component> here(ScheduledTask task, Component hint) {
        return gui.network().enabled() && task.server() == null
                ? List.of(hint, text("schedule.gui.only-here", gui.network().serverName())) : List.of(hint);
    }

    private GuiButton postpone(TaskView view, Duration by) {
        ScheduledTask task = view.task();
        return new GuiButton(GuiItem.of(Material.REPEATER, text("schedule.gui.postpone", gui.texts().duration(by)),
                here(task, text("schedule.gui.postpone-hint"))),
                SchedulePermissions.MANAGE,
                ctx -> run(ctx, ScheduleActions.POSTPONE, new ScheduleActions.PostponeInput(
                        task.id(), task.name(), by, view.nextRun())));
    }

    private Component runHint(TaskView view) {
        return view.lead().isZero() ? text("schedule.gui.run-hint")
                : text("schedule.gui.run-hint-countdown", gui.texts().duration(view.lead()));
    }

    private void runNow(GuiClickContext ctx, TaskView view) {
        ScheduledTask task = view.task();
        if (view.kind().routine()) {
            run(ctx, ScheduleActions.RUN, ScheduleActions.RunInput.byHand(task));
            return;
        }
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("schedule.gui.run-title", task.name()))
                .icon(view.kind().icon()).confirmLabel(text("schedule.gui.run"))
                .line(text("schedule.gui.what", gui.texts().summary(task)));
        here(task, runHint(view)).forEach(question::line);
        Question.ask(ctx.viewer(), framework, messages, gui.settings(), question, () -> {
            // Not after the run: a backup takes minutes, and the question would stay open all the time.
            this.open(ctx.viewer());
            run(ctx, ScheduleActions.RUN, ScheduleActions.RunInput.byHand(task));
        });
    }

    /** Stopping a countdown is urgent and harmless. A run that is left out does not come back, so that is asked first. */
    private void skip(GuiClickContext ctx, TaskView view) {
        ScheduledTask task = view.task();
        Runnable skip = () -> run(ctx, ScheduleActions.SKIP, new ScheduleActions.SkipInput(task.id(), task.name(), view.nextRun()));
        if (view.countingDown()) {
            skip.run();
            return;
        }
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("schedule.gui.skip-title", task.name()))
                .icon(Material.FEATHER).confirmLabel(text("schedule.gui.skip"));
        here(task, text("schedule.gui.skip-line", gui.texts().moment(view.next(), gui.schedule().now(), gui.schedule().zone())))
                .forEach(question::line);
        Question.ask(ctx.viewer(), framework, messages, gui.settings(), question, skip);
    }

    private void confirmDelete(GuiClickContext ctx, ScheduledTask task) {
        ConfirmationDialog.ask(text("schedule.gui.delete-title", task.name()))
                .line(text("schedule.gui.when", gui.texts().plan(task.plan()))).line(text("schedule.gui.delete-hint"))
                .danger(ConfirmationDialog.DangerLevel.DANGEROUS).confirmLabel(text("schedule.gui.delete"))
                .open(ctx.viewer(), framework, messages, confirm -> gui.run(confirm.viewer(), ScheduleActions.DELETE,
                        ScheduleActions.TaskInput.of(task), () -> gui.openHome(confirm.viewer())));
    }

    private <I> void run(GuiClickContext ctx, ActionId action, I input) {
        gui.run(ctx.viewer(), action, input, () -> this.open(ctx.viewer()));
    }
}
