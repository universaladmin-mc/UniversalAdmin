package dev.universaladmin.modules.alerts.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Pagination;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.alerts.action.ChooseAlertAction;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin} → Alerts: everything the viewer is told without having asked,
 * each with a switch below it - green while on, red while off.
 */
public final class AlertsPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("alerts.home");

    private static final int PER_ROW = 7;
    /** Two pairs of a row of icons and the row of their switches. */
    private static final int PER_PAGE = 2 * PER_ROW;
    private static final String PAGE = ID + ".page";

    private final StaffAlerts alerts;
    private final ActionExecutor actions;
    private final TaskScheduler scheduler;

    public AlertsPage(GuiFramework framework, MessageService messages, StaffAlerts alerts, ActionExecutor actions, TaskScheduler scheduler) {
        super(ID, framework, messages);
        this.alerts = alerts;
        this.actions = actions;
        this.scheduler = scheduler;
    }

    @Override
    protected Component title(Player viewer) {
        return text("alerts.gui.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        view.place(GuiLayout.TOOL_LEFT_1, GuiItem.of(Material.BOOK, text("alerts.gui.about"),
                List.of(text("alerts.gui.about-1"), text("alerts.gui.about-2"), text("alerts.gui.about-3"))));
        List<AlertKind> kinds = alerts.kinds().stream().filter(kind -> viewer.hasPermission(kind.permission().value())).toList();
        if (kinds.isEmpty()) {
            view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().empty(), text("alerts.none")));
            return;
        }
        Pagination<AlertKind> page = new Pagination<>(kinds, PER_PAGE, context.session().intAttribute(PAGE, 0)).clamped();
        List<AlertKind> shown = page.currentPageItems();
        for (int i = 0; i < shown.size(); i++) {
            // One column in from the left, every second row.
            place(view, viewer, GuiLayout.contentSlot(i / PER_ROW * 2 * GuiLayout.COLUMNS + 1 + i % PER_ROW), shown.get(i));
        }
        if (page.hasPrevious()) {
            view.place(GuiLayout.PREVIOUS_PAGE_SLOT, GuiButton.of(
                    GuiItem.of(framework.icons().previousPage(), text("gui.previous-page")), click -> turn(click, page.currentPage() - 1)), viewer);
        }
        if (page.hasNext()) {
            view.place(GuiLayout.NEXT_PAGE_SLOT, GuiButton.of(
                    GuiItem.of(framework.icons().nextPage(), text("gui.next-page")), click -> turn(click, page.currentPage() + 1)), viewer);
        }
    }

    private void turn(GuiClickContext click, int page) {
        click.session().setAttribute(PAGE, page);
        open(click.viewer());
    }

    /** The icon says what it is and works as the switch, too. */
    private void place(GuiView view, Player viewer, int slot, AlertKind kind) {
        boolean wanted = alerts.wants(viewer, kind);
        Object name = MessageService.markup(messages.get(kind.name()));
        GuiButton.ClickHandler change = click -> choose(click.viewer(), kind, !wanted);
        view.place(slot, GuiButton.of(GuiItem.of(kind.icon(), text("alerts.gui.kind", name),
                List.of(text("alerts.gui.what", MessageService.markup(messages.get(kind.description()))))), change), viewer);
        view.place(slot + GuiLayout.COLUMNS, GuiButton.of(GuiItem.glass(wanted ? GuiGlass.LIME : GuiGlass.RED,
                text(wanted ? "alerts.gui.wanted" : "alerts.gui.unwanted", name),
                List.of(text(wanted ? "alerts.gui.click-off" : "alerts.gui.click-on"))), change), viewer);
    }

    private void choose(Player viewer, AlertKind kind, boolean wanted) {
        Runnable again = GuiActions.ifStillThere(viewer, () -> open(viewer));
        GuiActions.run(actions, scheduler, messages, viewer, ChooseAlertAction.ID, new ChooseAlertAction.Input(kind.id().toString(), wanted),
                done -> again.run());
    }
}
