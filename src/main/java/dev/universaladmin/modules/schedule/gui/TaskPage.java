package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.action.ActionId;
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
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskAction;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.TaskKind;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** One task: what it does, when, how the last run went - and everything that can be done with it. */
final class TaskPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("schedule.task");
    private static final int SHOWN_LINES = 6;
    private static final int SHOWN_LENGTH = 60;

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
                GuiButton.display(GuiItem.of(task.action().kind().icon(), text("schedule.gui.info-what"), what(task))),
                GuiButton.display(GuiItem.of(Material.CLOCK, text("schedule.gui.info-when"), when(view))),
                GuiButton.display(GuiItem.of(Material.PAPER, text("schedule.gui.info-last"), List.of(gui.last(view)))),
                GuiButton.display(GuiItem.of(Material.NAME_TAG, text("schedule.gui.info-about"), about(task)))));
        GuiRows.place(context.view(), viewer, 1, 0, GuiGlass.LIME, text("schedule.gui.row-do"), actions(view));
        GuiRows.place(context.view(), viewer, 2, 0, GuiGlass.BLUE, text("schedule.gui.row-change"), List.of(
                new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("schedule.gui.edit-what"), List.of(text("schedule.gui.edit-what-hint"))),
                        SchedulePermissions.MANAGE, ctx -> edit(ctx, task, forms -> forms.editAction(TaskDraft.of(task)))),
                new GuiButton(GuiItem.of(Material.CLOCK, text("schedule.gui.edit-when"), List.of(text("schedule.gui.edit-when-hint"))),
                        SchedulePermissions.MANAGE, ctx -> edit(ctx, task, forms -> forms.editPlan(TaskDraft.of(task))))));
        GuiRows.place(context.view(), viewer, 3, 0, GuiGlass.RED, text("schedule.gui.row-danger"), List.of(
                new GuiButton(GuiItem.of(Material.BARRIER, text("schedule.gui.delete")), SchedulePermissions.MANAGE,
                        ctx -> confirmDelete(ctx, task))));
    }

    // --- Information ------------------------------------------------------------------

    private List<Component> what(ScheduledTask task) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("schedule.gui.what", gui.texts().action(task.action())));
        switch (task.action()) {
            case TaskAction.Announcement announcement -> {
                shown(announcement.texts()).forEach(line -> lines.add(ComponentMessages.render(line)));
                if (announcement.texts().size() > 1) {
                    lines.add(text(announcement.order() == TaskAction.Order.RANDOM ? "schedule.gui.order-random" : "schedule.gui.order-in-turn"));
                }
                if (announcement.minPlayers() > 1) {
                    lines.add(text("schedule.gui.min-players", String.valueOf(announcement.minPlayers())));
                }
            }
            case TaskAction.Commands commands -> shown(commands.commands()).forEach(line -> lines.add(text("schedule.gui.command", line)));
            case TaskAction.Shutdown shutdown -> {
                if (shutdown.restart() && !gui.restartScript().exists()) {
                    lines.add(text("schedule.gui.no-restart-script"));
                    lines.add(text("schedule.gui.no-restart-script-2", gui.restartScript().script()));
                }
            }
            case TaskAction.ClearEntities clear -> {
                if (clear.warnSeconds() > 0) {
                    lines.add(text("schedule.gui.clear-warning", gui.texts().duration(clear.lead())));
                }
            }
            default -> {
            }
        }
        return lines;
    }

    /** The first lines, shortened - a tooltip is not a page. */
    private static List<String> shown(List<String> all) {
        List<String> lines = new ArrayList<>();
        for (String line : all.subList(0, Math.min(SHOWN_LINES, all.size()))) {
            String single = line.replaceAll("(?i)<(newline|br)>", " / ");
            String plain = ScheduleGui.plain(single);
            lines.add(plain.length() <= SHOWN_LENGTH ? single : plain.substring(0, SHOWN_LENGTH) + "...");
        }
        if (all.size() > SHOWN_LINES) {
            lines.add("+ " + (all.size() - SHOWN_LINES));
        }
        return lines;
    }

    private List<Component> when(TaskView view) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("schedule.gui.when", gui.texts().plan(view.task().plan())));
        lines.add(gui.status(view).getFirst());
        lines.add(text("schedule.gui.header-zone", gui.texts().clock(gui.schedule().now(), gui.schedule().zone()), gui.schedule().zone().getId()));
        return lines;
    }

    private List<Component> about(ScheduledTask task) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("schedule.gui.about-id", String.valueOf(task.id())));
        lines.add(text("schedule.gui.about-created", task.createdBy() == null ? "-" : task.createdBy(),
                gui.texts().moment(task.createdAt(), gui.schedule().now(), gui.schedule().zone())));
        if (gui.network().enabled()) {
            lines.add(task.server() == null ? text("schedule.gui.about-all-servers") : text("schedule.gui.about-server", task.server()));
        }
        return lines;
    }

    // --- What can be done ----------------------------------------------------------------

    private List<GuiButton> actions(TaskView view) {
        ScheduledTask task = view.task();
        List<GuiButton> buttons = new ArrayList<>();
        buttons.add(new GuiButton(task.enabled()
                ? GuiItem.glass(GuiGlass.LIME, text("schedule.gui.is-on"), List.of(text("schedule.gui.is-on-hint")))
                : GuiItem.glass(GuiGlass.RED, text("schedule.gui.is-off"), List.of(text("schedule.gui.is-off-hint"))),
                SchedulePermissions.MANAGE, ctx -> run(ctx, task.enabled() ? ScheduleActions.DISABLE : ScheduleActions.ENABLE,
                        ScheduleActions.TaskInput.of(task))));
        if (view.here() && !view.countingDown()) {
            buttons.add(new GuiButton(GuiItem.of(Material.LIME_DYE, text("schedule.gui.run"), List.of(runHint(task))),
                    SchedulePermissions.MANAGE, ctx -> runNow(ctx, task)));
        }
        if (view.countingDown() || view.next() != null) {
            buttons.add(new GuiButton(GuiItem.of(Material.FEATHER,
                    text(view.countingDown() ? "schedule.gui.call-off" : "schedule.gui.skip"), List.of(text("schedule.gui.skip-hint"))),
                    SchedulePermissions.MANAGE, ctx -> run(ctx, ScheduleActions.SKIP, ScheduleActions.TaskInput.of(task))));
            buttons.add(postpone(task, Duration.ofMinutes(30)));
            buttons.add(postpone(task, Duration.ofHours(1)));
        }
        return buttons;
    }

    private GuiButton postpone(ScheduledTask task, Duration by) {
        return new GuiButton(GuiItem.of(Material.REPEATER, text("schedule.gui.postpone", gui.texts().duration(by)),
                List.of(text("schedule.gui.postpone-hint"))),
                SchedulePermissions.MANAGE,
                ctx -> run(ctx, ScheduleActions.POSTPONE, new ScheduleActions.PostponeInput(task.id(), task.name(), by)));
    }

    private Component runHint(ScheduledTask task) {
        Duration lead = task.action().lead();
        return lead.isZero() ? text("schedule.gui.run-hint") : text("schedule.gui.run-hint-countdown", gui.texts().duration(lead));
    }

    private void runNow(GuiClickContext ctx, ScheduledTask task) {
        TaskKind kind = task.action().kind();
        if (kind == TaskKind.ANNOUNCEMENT || kind == TaskKind.CLEAR_CHAT || kind == TaskKind.WORLD) {
            run(ctx, ScheduleActions.RUN, ScheduleActions.RunInput.byHand(task));
            return;
        }
        ConfirmationDialog.open(ctx.viewer(), framework, messages, text("schedule.gui.run-title", task.name()),
                List.of(text("schedule.gui.what", gui.texts().action(task.action())), runHint(task)),
                ConfirmationDialog.DangerLevel.WARNING,
                confirm -> run(confirm, ScheduleActions.RUN, ScheduleActions.RunInput.byHand(task)), GuiClickContext::back);
    }

    private void edit(GuiClickContext ctx, ScheduledTask task, Consumer<TaskForms> open) {
        if (!gui.rules().exists(task.action().kind()) || !gui.mayUse(ctx.viewer(), task.action().kind())) {
            ctx.viewer().sendMessage(text("schedule.gui.edit-not-allowed"));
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
