package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Pagination;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.TaskView;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The tasks, the next one due first. Left-click opens one, right-click
 * switches it on or off; without any, ready-made suggestions take their place.
 */
public final class ScheduleHomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("schedule.home");

    private static final String PAGE = "schedule.page";

    private final ScheduleGui gui;

    public ScheduleHomePage(ScheduleGui gui) {
        super(ID, gui.framework(), gui.messages());
        this.gui = gui;
    }

    /** The time left counts down while you look. */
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
        return text("schedule.gui.title");
    }

    @Override
    protected GuiItem header(Player viewer) {
        return GuiItem.of(Material.DAYLIGHT_DETECTOR, title(viewer), List.of(
                text("schedule.gui.header-hint"),
                text("schedule.gui.header-zone", gui.texts().clock(gui.schedule().now(), gui.schedule().zone()),
                        gui.schedule().zone().getId())));
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        if (!gui.schedule().loaded()) {
            view.place(GuiLayout.CENTER_SLOT, GuiItem.of(framework.icons().loading(), text("schedule.gui.loading")));
            return;
        }
        view.place(GuiLayout.TOOL_LEFT_1, new GuiButton(
                GuiItem.of(Material.LIME_DYE, text("schedule.gui.new"), List.of(text("schedule.gui.new-hint"))),
                SchedulePermissions.MANAGE, ctx -> ctx.open(new NewTaskPage(gui))), viewer);
        List<TaskView> tasks = gui.schedule().tasks();
        if (tasks.isEmpty()) {
            renderEmpty(view, viewer);
            return;
        }
        Pagination<TaskView> pagination = new Pagination<>(tasks, GuiLayout.contentSize(), context.session().intAttribute(PAGE, 0)).clamped();
        List<TaskView> shown = pagination.currentPageItems();
        for (int i = 0; i < shown.size(); i++) {
            view.place(GuiLayout.contentSlot(i), entry(shown.get(i), viewer), viewer);
        }
        if (pagination.maxPage() > 0) {
            renderPages(view, viewer, pagination);
        }
    }

    private void renderEmpty(GuiView view, Player viewer) {
        List<GuiButton> suggestions = Suggestion.buttons(gui, viewer);
        if (suggestions.isEmpty()) {
            view.place(GuiLayout.CENTER_SLOT, nothingHere(text("schedule.gui.empty"), text("schedule.gui.empty-hint-view")));
            return;
        }
        view.place(GuiLayout.contentSlot(4), nothingHere(text("schedule.gui.empty"), text("schedule.gui.empty-hint")));
        int first = 22 - (suggestions.size() - 1);
        for (int i = 0; i < suggestions.size(); i++) {
            view.place(GuiLayout.contentSlot(first + 2 * i), suggestions.get(i), viewer);
        }
    }

    private GuiButton entry(TaskView task, Player viewer) {
        boolean toggle = gui.mayToggle(viewer, task.task());
        List<Component> lore = new ArrayList<>();
        lore.add(text("schedule.gui.when", gui.texts().plan(task.task().plan())));
        lore.addAll(gui.status(task));
        lore.add(Component.empty());
        lore.add(text("gui.hint.open"));
        if (toggle) {
            lore.add(text(task.task().enabled() ? "schedule.gui.click-off" : "schedule.gui.click-on"));
        }
        Component name = text(task.task().enabled() ? "schedule.gui.entry-on" : "schedule.gui.entry-off", task.task().name());
        Material icon = task.kind() == null ? Material.BARRIER : task.task().enabled() ? task.kind().icon() : Material.GRAY_DYE;
        return new GuiButton(GuiItem.of(icon, name, lore), SchedulePermissions.VIEW, ctx -> click(ctx, task, toggle));
    }

    /** The right click is a shortcut: the page of the task has the same switch. */
    private void click(GuiClickContext ctx, TaskView task, boolean toggle) {
        if (toggle && (ctx.clickType() == GuiClickType.RIGHT || ctx.clickType() == GuiClickType.SHIFT_RIGHT)) {
            gui.toggle(ctx.viewer(), task.task(), () -> this.open(ctx.viewer()));
            return;
        }
        ctx.open(new TaskPage(gui, task.task().id()));
    }

    private void renderPages(GuiView view, Player viewer, Pagination<TaskView> pagination) {
        if (pagination.hasPrevious()) {
            view.place(GuiLayout.PREVIOUS_PAGE_SLOT, GuiButton.of(
                    GuiItem.of(framework.icons().previousPage(), text("gui.previous-page")), ctx -> turn(ctx, pagination.currentPage() - 1)), viewer);
        }
        view.place(GuiLayout.PAGE_INDICATOR_SLOT, GuiItem.of(framework.icons().pageIndicator(),
                text("gui.page-indicator", pagination.displayPage(), pagination.displayMaxPage())));
        if (pagination.hasNext()) {
            view.place(GuiLayout.NEXT_PAGE_SLOT, GuiButton.of(
                    GuiItem.of(framework.icons().nextPage(), text("gui.next-page")), ctx -> turn(ctx, pagination.currentPage() + 1)), viewer);
        }
    }

    private void turn(GuiClickContext ctx, int page) {
        ctx.session().setAttribute(PAGE, page);
        this.open(ctx.viewer());
    }
}
