package dev.universaladmin.modules.server.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.AndMore;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.Meanwhile;
import dev.universaladmin.gui.Question;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.server.MaintenanceScope;
import dev.universaladmin.modules.server.MaintenanceState;
import dev.universaladmin.modules.server.ServerPermissions;
import dev.universaladmin.modules.server.action.AllowedPlayersInput;
import dev.universaladmin.modules.server.action.EnableMaintenanceInput;
import dev.universaladmin.modules.server.action.ServerActionIds;
import dev.universaladmin.modules.server.action.SetMaintenanceAllowedPlayersAction;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Maintenance mode's own management page: the switch with what it means now,
 * and who may join all the same - reached from {@link ServerHomePage}'s
 * "Maintenance" button, gated on {@link ServerPermissions#MAINTENANCE}. The
 * first row is this server's maintenance; in network mode a second row is
 * the whole network's ({@link ServerPermissions#MAINTENANCE_NETWORK}).
 */
public final class ServerMaintenancePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("server.maintenance");

    private final ServerGuiContext ctx;

    public ServerMaintenancePage(ServerGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ServerPermissions.MAINTENANCE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("server.gui.maintenance.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        GuiRows.place(context.view(), viewer, 0, 0, GuiGlass.ORANGE, text("server.gui.maintenance.row-server"), buttons(viewer, MaintenanceScope.SERVER));
        if (ctx.maintenanceService().networkAvailable()) {
            GuiRows.place(context.view(), viewer, 1, 0, GuiGlass.PURPLE, text("server.gui.maintenance.row-network"),
                    buttons(viewer, MaintenanceScope.NETWORK));
        }
    }

    /** The switch - who can still join, why, and what the others read - and the players who may join all the same. */
    private List<GuiButton> buttons(Player viewer, MaintenanceScope scope) {
        MaintenanceState state = ctx.maintenanceService().current(scope);
        boolean on = state.enabled();
        List<Component> lore = new ArrayList<>(wrapped(key(scope, on ? "on-effect" : "off-effect")));
        if (on) {
            if (state.reason() != null && !state.reason().isBlank()) {
                lore.add(text("server.gui.maintenance.status-reason", state.reason()));
            }
            lore.add(text("server.gui.maintenance.others-read"));
            lore.addAll(GuiLore.wrap(ComponentMessages.render(ctx.maintenanceService().kickMessage(scope))));
        }
        Component label = text("server.gui.maintenance.switch");
        if (scope == MaintenanceScope.NETWORK && !viewer.hasPermission(ServerPermissions.MAINTENANCE_NETWORK.value())) {
            return List.of(GuiButton.display(GuiSwitch.item(messages, on, label, lore)));
        }
        lore.add(text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"));
        List<Component> allowed = new ArrayList<>(wrapped("server.gui.maintenance.allowed-players-lore"));
        if (!state.allowedPlayers().isEmpty()) {
            allowed.addAll(GuiLore.wrap(Component.text(AndMore.names(messages, state.allowedPlayers()), NamedTextColor.WHITE)));
        }
        allowed.add(text("gui.hint.change"));
        return List.of(
                GuiButton.of(GuiSwitch.item(messages, on, label, lore), clickCtx -> {
                    MaintenanceState now = ctx.maintenanceService().current(scope);
                    if (!now.isStillAsIn(state)) {
                        Meanwhile.changed(clickCtx.viewer(), messages, MessageKey.of(key(scope, "switch")), Meanwhile.state(now.enabled()));
                        this.open(clickCtx.viewer());
                    } else if (on) {
                        askSwitchOff(clickCtx.viewer(), scope, state);
                    } else {
                        askSwitchOn(clickCtx.viewer(), scope, state);
                    }
                }),
                GuiButton.of(GuiItem.of(Material.NAME_TAG, text("server.gui.maintenance.allowed-count", state.allowedPlayers().size()), allowed),
                        clickCtx -> promptAllowedPlayers(clickCtx.viewer(), scope, state)));
    }

    private static String names(MaintenanceState state) {
        return state.allowedPlayers().stream().sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "));
    }

    /** {@code server.gui.maintenance.<name>}, or {@code network-<name>} for the network's row. */
    private static String key(MaintenanceScope scope, String name) {
        return "server.gui.maintenance." + (scope == MaintenanceScope.NETWORK ? "network-" : "") + name;
    }

    private void askSwitchOff(Player viewer, MaintenanceScope scope, MaintenanceState shown) {
        ActionId action = scope == MaintenanceScope.NETWORK ? ServerActionIds.NETWORK_MAINTENANCE_DISABLE : ServerActionIds.MAINTENANCE_DISABLE;
        Question.ask(viewer, framework, messages, ctx.settings(),
                ConfirmationDialog.ask(text(key(scope, "disable")))
                        .icon(Material.IRON_DOOR)
                        .danger(ConfirmationDialog.DangerLevel.WARNING)
                        .line(text(key(scope, "confirm-disable")))
                        .confirmLabel(text("server.gui.maintenance.switch-off")),
                () -> ServerGuiActions.runAction(ctx, viewer, action, shown, () -> this.open(viewer)));
    }

    /**
     * What it means, the reason and the message players see (both as they were
     * the last time) and whether to kick right away - one form (ADR 0023), and
     * the question at the same time (ADR 0037).
     */
    private void askSwitchOn(Player viewer, MaintenanceScope scope, MaintenanceState last) {
        ActionId action = scope == MaintenanceScope.NETWORK ? ServerActionIds.NETWORK_MAINTENANCE_ENABLE : ServerActionIds.MAINTENANCE_ENABLE;
        GuiForm.builder(text(key(scope, "enable")))
                .message(text(key(scope, "confirm-enable")))
                .text("reason", text("server.gui.prompt.reason-optional"), last.reason() == null ? "" : last.reason(), 255)
                .multilineText("message", text("server.gui.prompt.maintenance-message"), last.message() == null ? "" : last.message(), 255, 3)
                .toggle("kick", text("server.gui.maintenance.kick-prompt"), false)
                .open(viewer, text("server.gui.maintenance.switch-on"), text("gui.cancel"),
                        response -> ServerGuiActions.runAction(ctx, viewer, action,
                                new EnableMaintenanceInput(response.text("reason"), response.text("message"), response.toggle("kick"), last),
                                () -> this.open(viewer)),
                        () -> this.open(viewer));
    }

    private void promptAllowedPlayers(Player viewer, MaintenanceScope scope, MaintenanceState state) {
        ActionId action = scope == MaintenanceScope.NETWORK
                ? ServerActionIds.NETWORK_MAINTENANCE_SET_ALLOWED_PLAYERS : ServerActionIds.MAINTENANCE_SET_ALLOWED_PLAYERS;
        String initial = names(state);
        GuiTextInput.request(viewer, text(key(scope, "allowed-players")), text("server.gui.prompt.allowed-players"), initial,
                text("gui.save"), text("gui.cancel"),
                submitted -> ServerGuiActions.runAction(ctx, viewer, action,
                        AllowedPlayersInput.typed(state.allowedPlayers(), submitted, SetMaintenanceAllowedPlayersAction::account),
                        () -> this.open(viewer)),
                () -> this.open(viewer));
    }
}
