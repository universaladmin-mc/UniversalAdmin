package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ValidationError;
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
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** One task: what it does, when, how the last run went - and everything that can be done with it. */
final class TaskPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("schedule.task");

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
    protected Component title(Player viewer) {
        return text("schedule.gui.task-title", gui.schedule().task(taskId).map(view -> view.task().name()).orElse("#" + taskId));
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiButton.of(
                GuiItem.of(Material.CLOCK, text("schedule.gui.all-tasks")), ctx -> gui.openHome(ctx.viewer())), viewer);
        Optional<TaskView> found = gui.schedule().task(taskId);
        if (found.isEmpty()) {
            context.view().place(GuiLayout.contentSlot(13), GuiItem.of(framework.icons().empty(), text("schedule.gui.gone")));
            return;
        }
        TaskView view = found.get();
        ScheduledTask task = view.task();
        GuiRows.place(context.view(), viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("schedule.gui.row-info"), List.of(
                GuiButton.display(GuiItem.of(view.kind() == null ? Material.BARRIER : view.kind().icon(), text("schedule.gui.info-what"), what(view))),
                GuiButton.display(GuiItem.of(Material.CLOCK, text("schedule.gui.info-when"), when(view))),
                GuiButton.display(GuiItem.of(Material.PAPER, text("schedule.gui.info-last"), runs(view))),
                GuiButton.display(GuiItem.of(Material.NAME_TAG, text("schedule.gui.info-about"), about(task, viewer)))));
        if (!gui.mayUseServer(viewer, task.server())) {
            return;
        }
        GuiRows.place(context.view(), viewer, 1, 0, GuiGlass.LIME, text("schedule.gui.row-do"), actions(view, viewer));
        if (view.kind() != null) {
            GuiRows.place(context.view(), viewer, 2, 0, GuiGlass.BLUE, text("schedule.gui.row-change"), List.of(
                    new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("schedule.gui.edit-what"), List.of(text("schedule.gui.edit-what-hint"))),
                            SchedulePermissions.MANAGE, ctx -> edit(ctx, task, forms -> forms.editTask(TaskDraft.of(task)))),
                    new GuiButton(GuiItem.of(Material.CLOCK, text("schedule.gui.edit-when"), List.of(text("schedule.gui.edit-when-hint"))),
                            SchedulePermissions.MANAGE, ctx -> edit(ctx, task, forms -> forms.editPlan(TaskDraft.of(task))))));
        }
        GuiRows.place(context.view(), viewer, 3, 0, GuiGlass.RED, text("schedule.gui.row-danger"), List.of(
                new GuiButton(GuiItem.of(Material.BARRIER, text("schedule.gui.delete")), SchedulePermissions.MANAGE,
                        ctx -> confirmDelete(ctx, task))));
    }

    // --- Information ------------------------------------------------------------------

    private List<Component> what(TaskView view) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("schedule.gui.what", gui.texts().summary(view.task())));
        if (view.kind() == null) {
            lines.add(text("schedule.gui.unknown-1"));
            lines.add(text("schedule.gui.unknown-2"));
        } else {
            lines.addAll(gui.texts().details(view.task()));
        }
        return lines;
    }

    private List<Component> when(TaskView view) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("schedule.gui.when", gui.texts().plan(view.task().plan())));
        lines.addAll(gui.state(view));
        lines.add(text("schedule.gui.header-zone", gui.texts().clock(gui.schedule().now(), gui.schedule().zone()), gui.schedule().zone().getId()));
        return lines;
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
        lines.addAll(gui.sharedHint(task.server()));
        if (gui.mayManage(viewer) && !gui.mayUseServer(viewer, task.server())) {
            lines.add(text("schedule.gui.about-not-yours-1"));
            lines.add(text("schedule.gui.about-not-yours-2", SchedulePermissions.NETWORK.value()));
        }
        return lines;
    }

    // --- What can be done ----------------------------------------------------------------

    private List<GuiButton> actions(TaskView view, Player viewer) {
        ScheduledTask task = view.task();
        List<GuiButton> buttons = new ArrayList<>();
        buttons.add(new GuiButton(task.enabled()
                ? GuiItem.glass(GuiGlass.LIME, text("schedule.gui.is-on"), List.of(text("schedule.gui.is-on-hint")))
                : GuiItem.glass(GuiGlass.RED, text("schedule.gui.is-off"), List.of(text("schedule.gui.is-off-hint"))),
                SchedulePermissions.MANAGE, ctx -> run(ctx, task.enabled() ? ScheduleActions.DISABLE : ScheduleActions.ENABLE,
                        ScheduleActions.TaskInput.of(task))));
        if (view.here() && view.kind() != null && !view.countingDown() && !view.running()) {
            buttons.add(new GuiButton(GuiItem.of(Material.LIME_DYE, text("schedule.gui.run"), here(task, runHint(view))),
                    SchedulePermissions.MANAGE, ctx -> runNow(ctx, view)));
        }
        if (view.countingDown() || view.next() != null) {
            buttons.add(new GuiButton(GuiItem.of(Material.FEATHER,
                    text(view.countingDown() ? "schedule.gui.call-off" : "schedule.gui.skip"), here(task, text("schedule.gui.skip-hint"))),
                    SchedulePermissions.MANAGE, ctx -> run(ctx, ScheduleActions.SKIP,
                            new ScheduleActions.SkipInput(task.id(), task.name(), view.nextRun()))));
            if (view.kind() != null && gui.rules().checkPermissions(view.kind(), task.options(), task.server(), node -> viewer.hasPermission(node.value())).isEmpty()) {
                buttons.add(postpone(view, Duration.ofMinutes(30)));
                buttons.add(postpone(view, Duration.ofHours(1)));
            }
        }
        return buttons;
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
        ConfirmationDialog.open(ctx.viewer(), framework, messages, text("schedule.gui.run-title", task.name()),
                Stream.concat(Stream.of(text("schedule.gui.what", gui.texts().summary(task))), here(task, runHint(view)).stream()).toList(),
                ConfirmationDialog.DangerLevel.WARNING,
                confirm -> {
                    // Not after the run: a backup takes minutes, and the question would stay open all the time.
                    this.open(confirm.viewer());
                    run(confirm, ScheduleActions.RUN, ScheduleActions.RunInput.byHand(task));
                }, GuiClickContext::back);
    }

    private void edit(GuiClickContext ctx, ScheduledTask task, Consumer<TaskForms> open) {
        Optional<ValidationError> refusal = gui.rules().checkUse(task.kind(), task.options(), task.server(), node -> ctx.viewer().hasPermission(node.value()));
        if (refusal.isPresent()) {
            ctx.viewer().sendMessage(gui.error(refusal.get()));
            return;
        }
        open.accept(new TaskForms(gui, ctx.viewer(), task.id()));
    }

    private void confirmDelete(GuiClickContext ctx, ScheduledTask task) {
        ConfirmationDialog.open(ctx.viewer(), framework, messages, text("schedule.gui.delete-title", task.name()),
                List.of(text("schedule.gui.when", gui.texts().plan(task.plan())), text("schedule.gui.delete-hint")),
                ConfirmationDialog.DangerLevel.DANGEROUS,
                confirm -> gui.run(confirm.viewer(), ScheduleActions.DELETE, ScheduleActions.TaskInput.of(task),
                        () -> gui.openHome(confirm.viewer())),
                GuiClickContext::back);
    }

    private <I> void run(GuiClickContext ctx, ActionId action, I input) {
        gui.run(ctx.viewer(), action, input, () -> this.open(ctx.viewer()));
    }
}
