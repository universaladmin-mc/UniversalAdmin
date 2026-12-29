package dev.universaladmin.modules.alerts.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.alerts.action.ChooseAlertAction;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin} → Alerts: everything the viewer is told without having asked,
 * each one a switch that glints while it is on.
 */
public final class AlertsPage extends AbstractListGuiPage<AlertKind> {

    public static final GuiPageId ID = GuiPageId.core("alerts.home");

    private final StaffAlerts alerts;
    private final ActionExecutor actions;
    private final TaskScheduler scheduler;

    public AlertsPage(GuiFramework framework, MessageService messages, StaffAlerts alerts, ActionExecutor actions, TaskScheduler scheduler) {
        super(ID, framework, messages, scheduler);
        this.alerts = alerts;
        this.actions = actions;
        this.scheduler = scheduler;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, CorePermissions.MENU);
    }

    @Override
    protected Component title(Player viewer) {
        return text("alerts.gui.title");
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiItem.of(Material.BOOK, text("alerts.gui.about"),
                List.of(text("alerts.gui.about-1"), text("alerts.gui.about-2"), text("alerts.gui.about-3"))));
    }

    @Override
    protected CompletableFuture<List<AlertKind>> loadItems(Player viewer) {
        return CompletableFuture.completedFuture(
                alerts.kinds().stream().filter(kind -> viewer.hasPermission(kind.permission().value())).toList());
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("alerts.gui.empty"), text("alerts.gui.empty-hint"));
    }

    /** Nobody's in particular; the page always asks for the viewer's own. */
    @Override
    protected GuiItem render(AlertKind kind) {
        return item(kind, true);
    }

    @Override
    protected GuiItem render(AlertKind kind, Player viewer) {
        return item(kind, alerts.wants(viewer, kind));
    }

    private GuiItem item(AlertKind kind, boolean wanted) {
        List<Component> lore = new ArrayList<>(wrapped("alerts.gui.what", MessageService.markup(messages.get(kind.description()))));
        lore.add(text(wanted ? "gui.hint.switch-off" : "gui.hint.switch-on"));
        return GuiSwitch.item(messages, kind.icon(), wanted, text("alerts.gui.kind", MessageService.markup(messages.get(kind.name()))), lore);
    }

    @Override
    protected void onSelect(GuiClickContext click, AlertKind kind) {
        Player viewer = click.viewer();
        Runnable again = GuiActions.ifStillThere(viewer, () -> open(viewer));
        GuiActions.run(actions, scheduler, messages, viewer, ChooseAlertAction.ID,
                new ChooseAlertAction.Input(kind.id().toString(), !alerts.wants(viewer, kind)), done -> again.run());
    }
}
